package com.hyperosplus.app.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal object MimiProfile{
  fun normalizeName(value:String)=value.filter{it.isLetterOrDigit()||it in " ._-'’-"}.trim().take(40).ifBlank{"Mimi"}
  fun name(context:Context)=normalizeName(context.getSharedPreferences("agent_web_prefs",Context.MODE_PRIVATE).getString("profile_name","Mimi").orEmpty())
  fun identity(context:Context)="Tên hiển thị của trợ lý là "+name(context)+". "
  private fun file(context:Context)=AtomicFile(File(context.filesDir,"mimi_avatar.jpg"))
  fun avatar(context:Context):ByteArray?=runCatching{file(context).readFully().takeIf{it.size<=1_000_000}}.getOrNull()
  suspend fun prepareAvatar(context:Context,uri:Uri):ByteArray=withContext(Dispatchers.IO){
    require(uri.scheme=="content")
    val image=ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver,uri)){decoder,info,_->
      val scale=minOf(1.0,768.0/maxOf(info.size.width,info.size.height))
      decoder.setTargetSize(maxOf(1,(info.size.width*scale).toInt()),maxOf(1,(info.size.height*scale).toInt()))
      decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
    }
    try{
      val side=minOf(image.width,image.height)
      val square=Bitmap.createBitmap(image,(image.width-side)/2,(image.height-side)/2,side,side)
      val bytes=try{java.io.ByteArrayOutputStream().use{out->check(square.compress(Bitmap.CompressFormat.JPEG,88,out));out.toByteArray()}}finally{if(square!==image)square.recycle()}
      require(bytes.size<=1_000_000)
      bytes
    }finally{image.recycle()}
  }
  suspend fun save(context:Context,name:String,avatar:ByteArray?)=withContext(Dispatchers.IO){
    require(avatar==null||avatar.size in 1..1_000_000)
    val target=file(context)
    if(avatar==null){target.delete()}else{
      val stream=target.startWrite()
      try{stream.write(avatar);target.finishWrite(stream)}catch(e:Exception){target.failWrite(stream);throw e}
    }
    check(context.getSharedPreferences("agent_web_prefs",Context.MODE_PRIVATE).edit().putString("profile_name",normalizeName(name)).commit())
  }
  private val linkRegex=Regex("https?://[^\\s<>\\[\\]{}\"']+",RegexOption.IGNORE_CASE)
  fun links(message:TimelineMessage):List<String>{
    val body=if(message.assistant)message.row.answer else message.row.user
    return linkRegex.findAll(body).map{it.value.trimEnd('.',',',')',';',':')}.filter{it.length<=2048}.distinct().take(50).toList()
  }
}
@Composable internal fun MimiAvatar(avatar:ByteArray?,name:String,modifier:Modifier=Modifier){
  val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,avatar){value=withContext(Dispatchers.IO){avatar?.let{BitmapFactory.decodeByteArray(it,0,it.size)?.asImageBitmap()}}}
  Surface(modifier.clip(CircleShape),shape=CircleShape,color=MaterialTheme.colorScheme.primaryContainer){
    Box(contentAlignment=Alignment.Center){
      val img=image
      if(img!=null)Image(img,name,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
      else Icon(Icons.Default.Person,name,Modifier.fillMaxSize().padding(8.dp),tint=MaterialTheme.colorScheme.onPrimaryContainer)
    }
  }
}
private class ProfileTabCache{
  var media by mutableStateOf(emptyList<MimiMediaInfo>())
  var links by mutableStateOf(emptyList<Pair<String,MimiMessageRef>>())
  var calls by mutableStateOf(emptyList<TimelineRow>())
  var callCursor:TimelineRow?=null
  var callMore by mutableStateOf(true)
  var cursor:TimelineMessage?=null
  var loading by mutableStateOf(false)
  var more by mutableStateOf(true)
  var mediaMore by mutableStateOf(true)
  var requested by mutableStateOf(0)
  var failure by mutableStateOf(false)
  var loadedRequest=-1
}
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun MimiProfileDialog(name:String,avatar:ByteArray?,store:AgentWebHistoryStore,revision:Long,
 onClose:()->Unit,onCall:()->Unit,onSettings:()->Unit,onArtifacts:()->Unit,onBeginEdit:()->Unit,onCancelEdit:()->Unit,onSaveEdit:(String)->Unit,onAvatar:()->Unit,onCamera:()->Unit,onResetAvatar:()->Unit,
 onOpen:(MimiMediaInfo)->Unit,onJump:(MimiMessageRef)->Unit,onLink:(String)->Unit,editing:Boolean=false,editAvatar:ByteArray?=null,editBusy:Boolean=false,editError:String="",callRunning:Boolean=false){
  val context=LocalContext.current
  var artifactPreview by remember{mutableStateOf<LocalArtifact?>(null)}
  var loadedRevision by remember{mutableStateOf(revision)}
  var artifactLimit by remember(loadedRevision){mutableStateOf(60)}
  val artifacts by produceState(emptyList<LocalArtifact>(),loadedRevision,artifactLimit){value=try{withContext(Dispatchers.IO){ArtifactLibrary.list(context,artifactLimit)}}catch(e:CancellationException){throw e}catch(_:Exception){emptyList()}}
  var draft by remember(name,editing){mutableStateOf(name)}
  var tab by remember{mutableStateOf(0)}
  val caches=remember(loadedRevision){List(4){ProfileTabCache()}}
  val cache=caches[tab]
  val states=remember{List(4){LazyListState()}}
  val list=states[tab]
  val media=cache.media
  val links=cache.links
  val calls=cache.calls
  val loading=cache.loading
  val more=cache.more
  val failure=cache.failure
  val collapsed by remember(list){derivedStateOf{list.firstVisibleItemIndex>0}}
  val collapseFraction by remember(list){derivedStateOf{
    if(list.firstVisibleItemIndex>0)1f else{
      val height=list.layoutInfo.visibleItemsInfo.firstOrNull{it.key=="profile"}?.size?:1
      (list.firstVisibleItemScrollOffset.toFloat()/height.coerceAtLeast(1)).coerceIn(0f,1f)
    }
  }}
  val scope=rememberCoroutineScope()
  val callDateFormat=remember{java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT)}
  fun selectTab(index:Int){
    if(index==tab)return
    val wasCollapsed=collapsed
    tab=index
    if(wasCollapsed&&states[index].firstVisibleItemIndex==0)scope.launch{states[index].scrollToItem(1)}
  }
  LaunchedEffect(cache,cache.requested){
    if(!cache.more||cache.loadedRequest==cache.requested)return@LaunchedEffect
    cache.loading=true;cache.failure=false
    try{
      if(tab==2){
        val page=withContext(Dispatchers.IO){store.timelineMessagesPage(before=cache.cursor,query="http",limit=20)}.asReversed()
        val extracted=withContext(Dispatchers.Default){page.flatMap{m->MimiProfile.links(m).map{it to m.ref}}}
        cache.links=(cache.links+extracted).distinctBy{it.first}
        cache.cursor=page.lastOrNull()?:cache.cursor
        cache.more=page.size==20
      }else if(tab==3){
        val callPage=if(cache.callMore)withContext(Dispatchers.IO){store.callHistoryPage(cache.callCursor,40)}else emptyList()
        cache.calls=(cache.calls+callPage).distinctBy{it.key}
        cache.callCursor=callPage.lastOrNull()?:cache.callCursor
        cache.callMore=callPage.size==40
        if(cache.mediaMore){
          val page=withContext(Dispatchers.IO){store.profileMediaPage(tab,cache.media.lastOrNull())}
          cache.media=(cache.media+page).distinctBy{it.owner+":"+it.position+":"+it.kind}
          cache.mediaMore=page.size==60
        }
        cache.more=cache.callMore||cache.mediaMore
      }else{
        val page=withContext(Dispatchers.IO){store.profileMediaPage(tab,cache.media.lastOrNull())}
        cache.media=(cache.media+page).distinctBy{it.owner+":"+it.position+":"+it.kind};cache.more=page.size==60
      }
      cache.loadedRequest=cache.requested
    }catch(e:CancellationException){throw e}catch(_:Exception){cache.failure=true}
    finally{cache.loading=false}
  }
  val nearEnd by remember(list){derivedStateOf{val info=list.layoutInfo;val end=info.visibleItemsInfo.lastOrNull()?.index?:0;end>=info.totalItemsCount-3}}
  LaunchedEffect(nearEnd,loading,more,failure,media.size,links.size,calls.size){if(nearEnd&&!loading&&more&&!failure&&(media.isNotEmpty()||links.isNotEmpty()||calls.isNotEmpty()))cache.requested++}
  val swipeThreshold=with(LocalDensity.current){72.dp.toPx()}
  Dialog(onDismissRequest={if(editing){if(!editBusy)onCancelEdit()}else onClose()},properties=DialogProperties(usePlatformDefaultWidth=false)){
    if(editing){
      MimiProfileEditor(draft,editAvatar,editBusy,editError,onName={draft=it.take(40)},onCancel=onCancelEdit,onSave={onSaveEdit(draft)},onAvatar=onAvatar,onCamera=onCamera,onReset=onResetAvatar)
    }else{
    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
      Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()){
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
          IconButton(onClick=onClose){Icon(Icons.Default.ArrowBack,"Quay lại chat")}
          Column(Modifier.weight(1f)){
            Column(Modifier.graphicsLayer{alpha=collapseFraction}){Text(name,style=MaterialTheme.typography.titleLarge);Text(listOf("Ảnh và video","Tệp","Liên kết","Tin nhắn thoại")[tab],style=MaterialTheme.typography.labelSmall)}
          }
          IconButton(onClick={draft=name;onBeginEdit()}){Icon(Icons.Default.Edit,"Sửa hồ sơ")}
        }
        if(revision!=loadedRevision)TextButton(onClick={loadedRevision=revision}){Text("Có nội dung mới · Làm mới")}
        LazyColumn(state=list,modifier=Modifier.weight(1f).fillMaxWidth().pointerInput(tab,swipeThreshold){
          var drag=0f
          detectHorizontalDragGestures(onDragStart={drag=0f},onDragEnd={
            if(drag< -swipeThreshold&&tab<3)selectTab(tab+1)
            else if(drag>swipeThreshold&&tab>0)selectTab(tab-1)
          }){change,amount->change.consume();drag+=amount}
        }){
          item(key="profile"){
            Column(Modifier.fillMaxWidth().padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
              MimiAvatar(avatar,name,Modifier.size(112.dp).clickable{draft=name;onBeginEdit()})
              Text(name,style=MaterialTheme.typography.headlineMedium)
              Text("Trợ lý AI cá nhân",color=MaterialTheme.colorScheme.onSurfaceVariant)
              Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                MimiProfileAction("Chat",Icons.Default.Chat,onClose,Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                MimiProfileAction("Gọi",Icons.Default.Call,onCall,Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                MimiProfileAction("Cài đặt",Icons.Default.Settings,onSettings,Modifier.weight(1f))
              }
              OutlinedButton(onClick=onArtifacts,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.FolderOpen,null,Modifier.size(20.dp));Spacer(Modifier.width(8.dp));Text("Tệp do trợ lý tạo")}
            }
          }
          stickyHeader(key="tabs"){
            Surface(color=MaterialTheme.colorScheme.surface){
              Row(Modifier.fillMaxWidth().padding(6.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                val tabs=listOf("Media" to Icons.Default.Image,"Files" to Icons.Default.Description,"Links" to Icons.Default.Link,"Thoại" to Icons.Default.Mic)
                tabs.forEachIndexed{index,(label,icon)->
                  Surface(onClick={selectTab(index)},modifier=Modifier.weight(1f).heightIn(min=52.dp),shape=MaterialTheme.shapes.large,color=if(tab==index)MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.45f)){
                    Column(Modifier.fillMaxWidth().padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){
                      Icon(icon,contentDescription=label,modifier=Modifier.size(21.dp))
                      Text(label,maxLines=1,style=MaterialTheme.typography.labelMedium)
                    }
                  }
                }
              }
            }
          }
          if(tab==0){
            val generated=artifacts.filter{!it.kind.document}
            if(generated.isNotEmpty())item(key="created-media"){Text("Media do trợ lý tạo",Modifier.padding(12.dp),style=MaterialTheme.typography.titleSmall)}
            items(generated.chunked(3),key={row->"artifact:"+row.first().id}){row->
              Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(2.dp)){
                row.forEach{item->MimiGeneratedMediaCell(item,Modifier.weight(1f)){artifactPreview=item}}
                repeat(3-row.size){Spacer(Modifier.weight(1f))}
              };Spacer(Modifier.height(2.dp))
            }
            if(artifacts.size>=artifactLimit)item(key="more-generated-media"){TextButton(onClick={artifactLimit+=60}){Text("Tải thêm sản phẩm")}}
            if(media.isNotEmpty()&&generated.isNotEmpty())item(key="received-media"){Text("Media trong chat",Modifier.padding(12.dp),style=MaterialTheme.typography.titleSmall)}
            items(media.chunked(3),key={row->row.first().owner+":"+row.first().position+":"+row.first().kind} ){row->
              Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(2.dp)){
                row.forEach{info->MimiProfileMediaCell(info,store,Modifier.weight(1f),onOpen={onOpen(info)},onJump={onJump(MimiMessageRef(info.owner,info.position,false))})}
                repeat(3-row.size){Spacer(Modifier.weight(1f))}
              }
              Spacer(Modifier.height(2.dp))
            }
          }else if(tab==2){
            items(links,key={it.first}){(url,ref)->
              ListItem(headlineContent={Text(url,maxLines=2,overflow=TextOverflow.Ellipsis)},supportingContent={Text(Uri.parse(url).host.orEmpty())},leadingContent={Icon(Icons.Default.Link,null)},trailingContent={IconButton(onClick={onJump(ref)}){Icon(Icons.Default.ArrowForward,"Mở tin nhắn")}},modifier=Modifier.clickable{onLink(url)})
              HorizontalDivider()
            }
          }else{
            if(tab==3){
              if(calls.isNotEmpty())item(key="call-history-header"){Text("Lịch sử cuộc gọi",Modifier.padding(12.dp),style=MaterialTheme.typography.titleSmall)}
              items(calls,key={"call:"+it.key}){row->
                val stamp=callDateFormat.format(java.util.Date(maxOf(row.at,row.answeredAt)))
                Surface(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp),shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.55f)){
                  Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text(stamp,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(row.user.isNotBlank())Text("Bạn: "+row.user,style=MaterialTheme.typography.bodyMedium)
                    if(row.answer.isNotBlank())Text(name+": "+row.answer,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.primary)
                  }
                }
              }
              if(calls.isNotEmpty()&&media.isNotEmpty())item(key="voice-clips-header"){Text("Bản ghi âm",Modifier.padding(12.dp),style=MaterialTheme.typography.titleSmall)}
            }
            if(tab==1){
              val generated=artifacts.filter{it.kind.document}
              if(generated.isNotEmpty())item(key="created-files"){Text("Tệp do trợ lý tạo",Modifier.padding(12.dp),style=MaterialTheme.typography.titleSmall)}
              items(generated,key={"artifact:"+it.id}){item->ListItem(headlineContent={Text(item.kind.label+" · "+item.id.take(8)+"."+item.kind.extension)},supportingContent={Text("Tệp đã tạo")},leadingContent={Icon(Icons.Default.Description,null)},modifier=Modifier.clickable{artifactPreview=item});HorizontalDivider()}
              if(artifacts.size>=artifactLimit)item(key="more-generated-files"){TextButton(onClick={artifactLimit+=60}){Text("Tải thêm sản phẩm")}}
              if(generated.isNotEmpty()&&media.isNotEmpty())item(key="received-files"){Text("Tệp đã gửi",Modifier.padding(12.dp),style=MaterialTheme.typography.titleSmall)}
            }
            items(media,key={it.owner+":"+it.position+":"+it.kind}){info->
              ListItem(headlineContent={Text(info.name,maxLines=2,overflow=TextOverflow.Ellipsis)},supportingContent={Text((info.size/1024).coerceAtLeast(1).toString()+" KB"+(if(info.at>0) " · "+java.text.DateFormat.getDateInstance().format(java.util.Date(info.at)) else ""))},leadingContent={Icon(if(tab==3)Icons.Default.PlayCircle else Icons.Default.Description,null)},trailingContent={IconButton(onClick={onJump(MimiMessageRef(info.owner,info.position,false))}){Icon(Icons.Default.ArrowForward,"Mở tin nhắn")}},modifier=Modifier.clickable{onOpen(info)})
              HorizontalDivider()
            }
          }
          item(key="footer"){
            if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
            else if(failure)TextButton(onClick={cache.requested++}){Text("Thử tải lại")}
            else if(!more&&media.isEmpty()&&links.isEmpty()&&calls.isEmpty()&&!(tab==0&&artifacts.any{!it.kind.document})&&!(tab==1&&artifacts.any{it.kind.document}))Text("Chưa có nội dung",Modifier.padding(24.dp))
            else if(more)TextButton(onClick={cache.requested++}){Text("Tải thêm")}
          }
        }
      }
    }
    artifactPreview?.let{item->AlertDialog(onDismissRequest={artifactPreview=null},title={Text(item.kind.label+" · "+item.id.take(8))},text={Column(Modifier.heightIn(max=460.dp).verticalScroll(rememberScrollState())){if(callRunning&&item.kind==CreativeKind.VIDEO)Text("Kết thúc cuộc gọi trước khi phát video.")else ArtifactPreview(item)}},confirmButton={TextButton(onClick={artifactPreview=null}){Text("Đóng")}})}
    }

  }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun MimiProfileMediaCell(info:MimiMediaInfo,store:AgentWebHistoryStore,modifier:Modifier,onOpen:()->Unit,onJump:()->Unit){
  val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,info){
    value=try{MimiThumbnailCache.load("chat:"+info.owner+":"+info.position+":"+info.kind+":"+info.size){val bytes=store.mediaBytes(info);BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=4})?.asImageBitmap()}}catch(e:CancellationException){throw e}catch(_:Exception){null}
  }
  Box(modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant).combinedClickable(onClick=onOpen,onLongClick=onJump),contentAlignment=Alignment.Center){
    val bitmap=thumb
    if(bitmap!=null)Image(bitmap,info.name,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)else Icon(Icons.Default.Image,info.name)
  }
}

@Composable private fun MimiGeneratedMediaCell(artifact:LocalArtifact,modifier:Modifier,onOpen:()->Unit){
  val context=LocalContext.current
  val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,artifact){
    value=try{MimiThumbnailCache.load("artifact:"+artifact.id){
      val file=CreativeArtifacts.file(context,artifact)
      if(artifact.kind==CreativeKind.IMAGE){
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeFile(file.path,bounds)
        var sample=1
        while(maxOf(bounds.outWidth,bounds.outHeight)/sample>512)sample*=2
        BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply{inSampleSize=sample})?.asImageBitmap()
      }else{
        val retriever=android.media.MediaMetadataRetriever()
        try{retriever.setDataSource(file.path);retriever.getScaledFrameAtTime(0,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,256,256)?.asImageBitmap()}finally{retriever.release()}
      }
    }}catch(e:CancellationException){throw e}catch(_:Exception){null}
  }
  Box(modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick=onOpen),contentAlignment=Alignment.Center){
    val bitmap=thumb
    if(bitmap!=null)Image(bitmap,artifact.kind.label,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
    else Icon(Icons.Default.Image,artifact.kind.label)
    if(artifact.kind==CreativeKind.VIDEO)Icon(Icons.Default.PlayArrow,"Video",Modifier.align(Alignment.BottomStart).padding(4.dp),tint=androidx.compose.ui.graphics.Color.White)
  }
}

@Composable private fun MimiProfileAction(label:String,icon:androidx.compose.ui.graphics.vector.ImageVector,onClick:()->Unit,modifier:Modifier=Modifier){
  Surface(onClick=onClick,modifier=modifier.heightIn(min=68.dp),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceVariant){
    Column(Modifier.fillMaxWidth().padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(5.dp)){
      Icon(icon,label,Modifier.size(25.dp));Text(label,style=MaterialTheme.typography.labelMedium,maxLines=1)
    }
  }
}

@Composable internal fun MimiProfileEditor(name:String,avatar:ByteArray?,busy:Boolean,error:String,onName:(String)->Unit,onCancel:()->Unit,onSave:()->Unit,onAvatar:()->Unit,onCamera:()->Unit,onReset:()->Unit){
  Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()){
      Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
        IconButton(enabled=!busy,onClick=onCancel){Icon(Icons.Default.ArrowBack,"Quay lại hồ sơ")}
        Text("Sửa hồ sơ",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
        TextButton(enabled=!busy,onClick=onSave){Text("Lưu")}
      }
      HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
      Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(16.dp)){
        Box(contentAlignment=Alignment.BottomEnd){
          MimiAvatar(avatar,name,Modifier.size(112.dp).clickable(enabled=!busy,onClick=onAvatar))
          FilledTonalIconButton(enabled=!busy,onClick=onAvatar){Icon(Icons.Default.Edit,"Đổi ảnh đại diện")}
        }
        OutlinedTextField(name,onName,label={Text("Tên trợ lý")},singleLine=true,enabled=!busy,modifier=Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large)
        Surface(shape=MaterialTheme.shapes.extraLarge,color=MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.4f)){
          Column{
            MimiProfileEditRow("Chọn ảnh đại diện",Icons.Default.Image,!busy,onAvatar)
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
            MimiProfileEditRow("Chụp ảnh đại diện",Icons.Default.CameraAlt,!busy,onCamera)
            if(avatar!=null){
              HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
              MimiProfileEditRow("Đặt lại ảnh mặc định",Icons.Default.Refresh,!busy,onReset)
            }
          }
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        Text("Thay đổi chỉ được áp dụng khi bấm Lưu.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}
@Composable private fun MimiProfileEditRow(label:String,icon:androidx.compose.ui.graphics.vector.ImageVector,enabled:Boolean,onClick:()->Unit){
  ListItem(headlineContent={Text(label)},leadingContent={Icon(icon,null)},trailingContent={Icon(Icons.Default.ChevronRight,null)},modifier=Modifier.clickable(enabled=enabled,onClick=onClick),colors=ListItemDefaults.colors(containerColor=androidx.compose.ui.graphics.Color.Transparent))
}
