package com.hyperosplus.app.ai

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.content.ContentResolver
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

internal data class MimiRecentItem(val uri:Uri,val name:String,val mime:String,val size:Long,val date:Long,val video:Boolean=false,val bucket:String="")
internal object MimiRecents{
  suspend fun albums(context:Context):List<String> = withContext(Dispatchers.IO){
    val collection=MediaStore.Files.getContentUri("external")
    val columns=arrayOf("bucket_display_name","media_type")
    val args=Bundle().apply{
      putString(ContentResolver.QUERY_ARG_SQL_SELECTION,"media_type IN (1,3)")
      putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER,"date_modified DESC")
      putInt(ContentResolver.QUERY_ARG_LIMIT,1500)
    }
    try{
      context.contentResolver.query(collection,columns,args,null)?.use{cursor->
        val buckets=linkedSetOf<String>()
        var hasVideo=false
        while(cursor.moveToNext()&&buckets.size<60){
          val b=runCatching{cursor.getString(0)}.getOrNull().orEmpty()
          if(b.isNotBlank())buckets.add(b)
          if(cursor.getInt(1)==3)hasVideo=true
        }
        buildList{add("Tất cả");if(hasVideo)add("Tất cả video");addAll(buckets.sorted())}
      }?:listOf("Tất cả")
    }catch(e:CancellationException){throw e}catch(_:Exception){listOf("Tất cả")}
  }

  suspend fun page(context:Context,files:Boolean,offset:Int,album:String?=null):List<MimiRecentItem> = withContext(Dispatchers.IO){
    val collection=if(files)MediaStore.Downloads.EXTERNAL_CONTENT_URI else MediaStore.Files.getContentUri("external")
    val selection=when{
      files->"mime_type LIKE 'text/%' OR mime_type LIKE 'image/%' OR mime_type IN ('application/pdf','video/mp4','application/vnd.openxmlformats-officedocument.wordprocessingml.document','application/vnd.openxmlformats-officedocument.spreadsheetml.sheet')"
      album=="Tất cả video"->"media_type = 3"
      !album.isNullOrBlank()&&album!="Tất cả"->"media_type IN (1,3) AND bucket_display_name = ?"
      else->"media_type IN (1,3)"
    }
    val selectionArgs=if(!files&&!album.isNullOrBlank()&&album!="Tất cả"&&album!="Tất cả video")arrayOf(album) else null
    val columns=arrayOf("_id","_display_name","mime_type","_size","date_modified","bucket_display_name")
    val args=Bundle().apply{
      putString(ContentResolver.QUERY_ARG_SQL_SELECTION,selection)
      if(selectionArgs!=null)putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,selectionArgs)
      putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER,"date_modified DESC, _id DESC")
      putInt(ContentResolver.QUERY_ARG_LIMIT,90);putInt(ContentResolver.QUERY_ARG_OFFSET,offset)
    }
    try{
      context.contentResolver.query(collection,columns,args,null)?.use{cursor->
        buildList{while(cursor.moveToNext()&&size<90){
          val mime=cursor.getString(2).orEmpty()
          val id=cursor.getLong(0)
          val video=mime.startsWith("video/")
          val uri=if(files)ContentUris.withAppendedId(collection,id)else ContentUris.withAppendedId(if(video)MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI,id)
          val bucket=runCatching{cursor.getString(5)}.getOrNull().orEmpty()
          add(MimiRecentItem(uri,cursor.getString(1).orEmpty().ifBlank{"Tệp"},mime,cursor.getLong(3),cursor.getLong(4),video,bucket))
        }}
      }?:emptyList()
    }catch(e:CancellationException){throw e}catch(_:Exception){emptyList()}
  }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun MimiAttachmentSheet(canMedia:Boolean,canFiles:Boolean,canDocuments:Boolean,permissionRevision:Int,onPermission:()->Unit,onCamera:()->Unit,
  onSystemGallery:()->Unit,onSystemFiles:()->Unit,onSelect:(List<MimiRecentItem>)->Unit,onDismiss:()->Unit,liveCamera:Boolean=true,onCaption:((String)->Unit)?=null){
  val context=LocalContext.current
  var files by remember{mutableStateOf(!canMedia&&canFiles)}
  var selected by remember{mutableStateOf(emptyList<MimiRecentItem>())}
  var album by remember(files,permissionRevision){mutableStateOf("Tất cả")}
  var albumMenu by remember{mutableStateOf(false)}
  var caption by remember{mutableStateOf("")}
  var allAlbums by remember(files,permissionRevision){mutableStateOf(listOf("Tất cả"))}
  var data by remember(files,permissionRevision,album){mutableStateOf(emptyList<MimiRecentItem>())}
  var offset by remember(files,permissionRevision,album){mutableStateOf(0)}
  var more by remember(files,permissionRevision,album){mutableStateOf(true)}
  var loading by remember(files,permissionRevision,album){mutableStateOf(false)}
  // All vertical gestures resize the same panel. A full panel scrolls its list first on downward drag.
  var heightFraction by remember{mutableFloatStateOf(.53f)}
  val expanded=heightFraction>=.9f
  val density=LocalDensity.current
  val availableHeight=androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
  val heightPx=with(density){availableHeight.toPx()}.coerceAtLeast(1f)
  fun resize(delta:Float):Float{
    val old=heightFraction
    heightFraction=(old-delta/heightPx).coerceIn(.53f,.96f)
    return (old-heightFraction)*heightPx
  }
  fun settle(velocity:Float){
    heightFraction=when{
      velocity< -650f->.96f
      velocity>650f->.53f
      heightFraction>.745f->.96f
      else->.53f
    }
  }
  val drag=rememberDraggableState{delta->resize(delta)}
  val nested=remember(heightPx){object:NestedScrollConnection{
    override fun onPreScroll(available:Offset,source:NestedScrollSource):Offset{
      if(source==NestedScrollSource.UserInput&&available.y<0&&heightFraction<.96f)return Offset(0f,resize(available.y))
      return Offset.Zero
    }
    override fun onPostScroll(consumed:Offset,available:Offset,source:NestedScrollSource):Offset{
      if(source==NestedScrollSource.UserInput&&available.y>0)return Offset(0f,resize(available.y))
      return Offset.Zero
    }
    override suspend fun onPreFling(available:Velocity):Velocity{
      if(heightFraction!=.53f&&heightFraction!=.96f){settle(available.y);return Velocity(0f,available.y)}
      return Velocity.Zero
    }
    override suspend fun onPostFling(consumed:Velocity,available:Velocity):Velocity{
      if(heightFraction!=.53f&&heightFraction!=.96f){settle(available.y);return Velocity(0f,available.y)}
      return Velocity.Zero
    }
  }}
  LaunchedEffect(files,permissionRevision){
    if(!files)allAlbums=MimiRecents.albums(context)
  }
  LaunchedEffect(files,permissionRevision,album,offset){
    if(!more)return@LaunchedEffect
    loading=true
    try{val page=MimiRecents.page(context,files,offset,if(files)null else album);data=(data+page).distinctBy{it.uri};more=page.size==90}
    finally{loading=false}
  }
  val grid=rememberLazyGridState()
  val list=rememberLazyListState()
  val nearEnd by remember(files){derivedStateOf{
    if(files){val info=list.layoutInfo;(info.visibleItemsInfo.lastOrNull()?.index?:0)>=info.totalItemsCount-4}
    else{val info=grid.layoutInfo;(info.visibleItemsInfo.lastOrNull()?.index?:0)>=info.totalItemsCount-9}
  }}
  LaunchedEffect(nearEnd,loading,more,data.size){if(nearEnd&&!loading&&more&&data.isNotEmpty())offset+=90}
  fun toggle(item:MimiRecentItem){
    if((item.mime.startsWith("image/")||item.video||item.mime=="application/pdf")&&!canMedia)return
    if(!item.mime.startsWith("image/")&&!item.video&&item.mime!="application/pdf"&&!canDocuments)return
    selected=if(selected.any{it.uri==item.uri})selected.filterNot{it.uri==item.uri}
      else if(selected.size>=8)selected
      else if(item.video||item.mime=="application/pdf")listOf(item)
      else selected.filter{!it.video&&it.mime!="application/pdf"&&it.mime.startsWith("image/")==item.mime.startsWith("image/")}+item
  }
  Dialog(onDismissRequest={if(expanded)heightFraction=.53f else onDismiss()},properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha=.32f)).statusBarsPadding().navigationBarsPadding()){
      Box(Modifier.fillMaxSize().clickable(onClick=onDismiss))
      Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(heightFraction).testTag("attachment-sheet").nestedScroll(nested).draggable(drag,Orientation.Vertical,onDragStopped={velocity->settle(velocity)}),shape=androidx.compose.foundation.shape.RoundedCornerShape(topStart=24.dp,topEnd=24.dp)){
        Column(Modifier.fillMaxSize().padding(bottom=8.dp)){
          Box(Modifier.fillMaxWidth().height(28.dp),contentAlignment=Alignment.Center){Box(Modifier.width(36.dp).height(4.dp).background(MaterialTheme.colorScheme.outlineVariant,androidx.compose.foundation.shape.CircleShape))}
      val albums=remember(allAlbums,data){
        if(allAlbums.size>1)allAlbums
        else{
          val buckets=data.mapNotNull{it.bucket.takeIf{b->b.isNotBlank()}}.distinct().sorted()
          buildList{add("Tất cả");if(data.any{it.video})add("Tất cả video");addAll(buckets)}
        }
      }
      val visibleGallery=data
      Row(Modifier.fillMaxWidth().padding(horizontal=12.dp).testTag("attachment-header"),verticalAlignment=Alignment.CenterVertically){
        if(files)Text("Chọn file",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
        else Box(Modifier.weight(1f)){
          TextButton(onClick={albumMenu=true},contentPadding=PaddingValues(horizontal=4.dp)){
            Text(if(album=="Tất cả")"Bộ sưu tập" else album,style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
            Icon(Icons.Default.ArrowDropDown,contentDescription="Chọn album")
          }
          DropdownMenu(expanded=albumMenu,onDismissRequest={albumMenu=false}){
            albums.forEach{name->
              DropdownMenuItem(text={Text(name)},onClick={album=name;albumMenu=false})
            }
          }
        }
        if(!files)IconButton(enabled=canMedia,onClick=onSystemGallery){Icon(Icons.Default.PhotoLibrary,"Mở bộ sưu tập hệ thống")}
        IconButton(onClick={heightFraction=if(expanded).53f else .96f}){Icon(if(expanded)Icons.Default.ExpandMore else Icons.Default.ExpandLess,if(expanded)"Thu gọn" else "Mở toàn màn hình")}
      }
      if(files){
        LazyColumn(Modifier.weight(1f).testTag("attachment-file-list"),state=list){
          item{ListItem(headlineContent={Text("Bộ nhớ trong")},supportingContent={Text("Chọn một hoặc nhiều tệp")},leadingContent={Icon(Icons.Default.FolderOpen,null)},modifier=Modifier.clickable(enabled=canFiles,onClick=onSystemFiles))}
          item{Text("File gần đây",Modifier.padding(12.dp),style=MaterialTheme.typography.titleSmall)}
          items(data,key={it.uri.toString()}){item->
            ListItem(headlineContent={Text(item.name,maxLines=1,overflow=TextOverflow.Ellipsis)},supportingContent={Text((item.size/1024).coerceAtLeast(1).toString()+" KB")},leadingContent={Icon(Icons.Default.InsertDriveFile,null)},trailingContent={Checkbox(checked=selected.any{it.uri==item.uri},onCheckedChange={toggle(item)})},modifier=Modifier.clickable{toggle(item)})
          }
          if(data.isEmpty()&&!loading)item{Text("Android chỉ hiển thị file ứng dụng có quyền đọc. Dùng Bộ nhớ trong để xem các file khác.",Modifier.padding(16.dp))}
          if(loading)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
        }
      }else{
        LazyVerticalGrid(columns=GridCells.Fixed(3),state=grid,modifier=Modifier.weight(1f).testTag("attachment-gallery-grid"),horizontalArrangement=Arrangement.spacedBy(2.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
          item{MimiCameraTile(canMedia,liveCamera,onCamera)}
          items(visibleGallery,key={it.uri.toString()}){item->MimiRecentPhoto(item,selected.indexOfFirst{it.uri==item.uri}+1){toggle(item)}}
          if(data.isEmpty()&&!loading)item(span={GridItemSpan(maxLineSpan)}){Column(Modifier.padding(12.dp)){Text("Cho phép xem ảnh gần đây hoặc chọn trực tiếp từ bộ sưu tập.");TextButton(onClick=onPermission,enabled=canMedia){Text("Cho phép xem ảnh")}}}
          if(loading)item(span={GridItemSpan(maxLineSpan)}){LinearProgressIndicator(Modifier.fillMaxWidth())}
        }
      }
      if(selected.isNotEmpty()){
        if(onCaption!=null)OutlinedTextField(
          value=caption,onValueChange={caption=it.take(500)},singleLine=true,
          placeholder={Text("Thêm chú thích…")},
          modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp)
        )
        Button(onClick={if(caption.isNotBlank())onCaption?.invoke(caption.trim());onSelect(selected)},enabled=canMedia||canDocuments,modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp)){Text("Thêm "+selected.size+" mục")}
      }
      Row(Modifier.fillMaxWidth().padding(horizontal=12.dp).testTag("attachment-tabs"),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
        FilterChip(selected=!files,onClick={files=false},enabled=canMedia,label={Text("Bộ sưu tập")},leadingIcon={Icon(Icons.Default.Image,null,Modifier.size(18.dp))})
        FilterChip(selected=files,onClick={files=true},enabled=canFiles,label={Text("Files")},leadingIcon={Icon(Icons.Default.Folder,null,Modifier.size(18.dp))})

      }
        }
      }
    }
  }
}
@Composable private fun MimiRecentPhoto(item:MimiRecentItem,number:Int,onClick:()->Unit){
  val context=LocalContext.current
  val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,item.uri){value=try{MimiThumbnailCache.load("recent:"+item.uri+":"+item.date+":"+item.size){context.contentResolver.loadThumbnail(item.uri,Size(256,256),null).asImageBitmap()}}catch(e:CancellationException){throw e}catch(_:Exception){null}}
  Box(Modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick=onClick)){
    val bitmap=thumb
    if(bitmap!=null)Image(bitmap,item.name,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)else Icon(Icons.Default.Image,item.name,Modifier.align(Alignment.Center))
    Surface(Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp),shape=androidx.compose.foundation.shape.CircleShape,color=if(number>0)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha=.7f)){
      Box(contentAlignment=Alignment.Center){if(number>0)Text(number.toString(),color=MaterialTheme.colorScheme.onPrimary)else Icon(Icons.Default.RadioButtonUnchecked,null,Modifier.size(20.dp))}
    }
    if(item.video)Icon(Icons.Default.PlayArrow,"Video",Modifier.align(Alignment.BottomStart).padding(4.dp),tint=androidx.compose.ui.graphics.Color.White)
  }
}
