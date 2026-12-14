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
  val image=remember(avatar){avatar?.let{BitmapFactory.decodeByteArray(it,0,it.size)?.asImageBitmap()}}
  Surface(modifier.clip(CircleShape),shape=CircleShape,color=MaterialTheme.colorScheme.primaryContainer){
    Box(contentAlignment=Alignment.Center){
      if(image!=null)Image(image,name,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
      else Icon(Icons.Default.Person,name,Modifier.fillMaxSize().padding(8.dp),tint=MaterialTheme.colorScheme.onPrimaryContainer)
    }
  }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun MimiProfileDialog(name:String,avatar:ByteArray?,store:AgentWebHistoryStore,revision:Long,
 onClose:()->Unit,onCall:()->Unit,onSettings:()->Unit,onArtifacts:()->Unit,onBeginEdit:()->Unit,onCancelEdit:()->Unit,onSaveEdit:(String)->Unit,onAvatar:()->Unit,onCamera:()->Unit,onResetAvatar:()->Unit,
 onOpen:(MimiMediaInfo)->Unit,onJump:(MimiMessageRef)->Unit,onLink:(String)->Unit,editing:Boolean=false,editAvatar:ByteArray?=null,editBusy:Boolean=false,editError:String="",callRunning:Boolean=false){
  val context=LocalContext.current
  var artifactPreview by remember{mutableStateOf<LocalArtifact?>(null)}
  val artifacts by produceState(emptyList<LocalArtifact>(),revision){value=try{withContext(Dispatchers.IO){ArtifactLibrary.list(context,Int.MAX_VALUE)}}catch(e:CancellationException){throw e}catch(_:Exception){emptyList()}}}
  var draft by remember(name,editing){mutableStateOf(name)}
  var tab by remember{mutableStateOf(0)}
  var media by remember(tab,revision){mutableStateOf(emptyList<MimiMediaInfo>())}
  var messages by remember(tab,revision){mutableStateOf(emptyList<TimelineMessage>())}
  var loading by remember(tab,revision){mutableStateOf(false)}
  var more by remember(tab,revision){mutableStateOf(true)}
  var requested by remember(tab,revision){mutableStateOf(0)}
  var failure by remember(tab,revision){mutableStateOf(false)}
  val list=rememberLazyListState()
  val collapsed by remember{derivedStateOf{list.firstVisibleItemIndex>0}}
  val links=remember(messages){messages.flatMap{m->MimiProfile.links(m).map{it to m.ref}}.distinctBy{it.first}}
  val scope=rememberCoroutineScope()
  LaunchedEffect(tab,revision,requested){
    if(!more)return@LaunchedEffect
    loading=true;failure=false
    try{
      if(tab==2){
        val page=withContext(Dispatchers.IO){store.timelineMessagesPage(before=messages.lastOrNull(),query="http",limit=100)}.asReversed()
        messages=(messages+page).distinctBy{it.key};more=page.size==100
      }else{
        val page=withContext(Dispatchers.IO){store.profileMediaPage(tab,media.lastOrNull())}
        media=(media+page).distinctBy{it.owner+":"+it.position+":"+it.kind};more=page.size==60
      }
    }catch(e:CancellationException){throw e}catch(_:Exception){failure=true}
    finally{loading=false}
  }
  val nearEnd by remember{derivedStateOf{val info=list.layoutInfo;val end=info.visibleItemsInfo.lastOrNull()?.index?:0;end>=info.totalItemsCount-3}}
  LaunchedEffect(nearEnd,loading,more,failure,media.size,messages.size){if(nearEnd&&!loading&&more&&!failure&&(media.isNotEmpty()||messages.isNotEmpty()))requested++}
  Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false)){
    Surface(Modifier.fillMaxSize()){
      Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()){
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
          IconButton(onClick=onClose){Icon(Icons.Default.ArrowBack,"Quay lại chat")}
          Column(Modifier.weight(1f)){
            if(collapsed){Text(name,style=MaterialTheme.typography.titleLarge);Text(listOf("Ảnh và video","Tệp","Liên kết","Tin nhắn thoại")[tab],style=MaterialTheme.typography.labelSmall)}
          }
          IconButton(onClick={draft=name;onBeginEdit()}){Icon(Icons.Default.Edit,"Sửa hồ sơ")}
        }
        LazyColumn(state=list,modifier=Modifier.weight(1f).fillMaxWidth()){
          item(key="profile"){
            Column(Modifier.fillMaxWidth().padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
              MimiAvatar(avatar,name,Modifier.size(112.dp).clickable{draft=name;onBeginEdit()})
              Text(name,style=MaterialTheme.typography.headlineMedium)
              Text("Trợ lý AI cá nhân",color=MaterialTheme.colorScheme.onSurfaceVariant)
              Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                TextButton(onClick=onClose){Column(horizontalAlignment=Alignment.CenterHorizontally){Icon(Icons.Default.Chat,null);Text("Chat")}}
                TextButton(onClick=onCall){Column(horizontalAlignment=Alignment.CenterHorizontally){Icon(Icons.Default.Call,null);Text("Gọi")}}
                TextButton(onClick=onSettings){Column(horizontalAlignment=Alignment.CenterHorizontally){Icon(Icons.Default.Settings,null);Text("Cài đặt")}}
              }
              OutlinedButton(onClick=onArtifacts,modifier=Modifier.fillMaxWidth()){Text("Tệp do trợ lý tạo")}
            }
          }
          stickyHeader(key="tabs"){
            Surface(color=MaterialTheme.colorScheme.surface){
              Row(Modifier.fillMaxWidth().padding(6.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                listOf("Media","Files","Links","Thoại").forEachIndexed{index,label->
                  FilterChip(selected=tab==index,onClick={val wasCollapsed=collapsed;tab=index;if(wasCollapsed)scope.launch{list.scrollToItem(1)}},label={Text(label,maxLines=1)},modifier=Modifier.weight(1f))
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
            if(tab==1){
              val generated=artifacts.filter{it.kind.document}
              if(generated.isNotEmpty())item(key="created-files"){Text("Tệp do trợ lý tạo",Modifier.padding(12.dp),style=MaterialTheme.typography.titleSmall)}
              items(generated,key={"artifact:"+it.id}){item->ListItem(headlineContent={Text(item.kind.label+" · "+item.id.take(8)+"."+item.kind.extension)},supportingContent={Text("Tệp đã tạo")},leadingContent={Icon(Icons.Default.Description,null)},modifier=Modifier.clickable{artifactPreview=item});HorizontalDivider()}
              if(generated.isNotEmpty()&&media.isNotEmpty())item(key="received-files"){Text("Tệp đã gửi",Modifier.padding(12.dp),style=MaterialTheme.typography.titleSmall)}
            }
            items(media,key={it.owner+":"+it.position+":"+it.kind}){info->
              ListItem(headlineContent={Text(info.name,maxLines=2,overflow=TextOverflow.Ellipsis)},supportingContent={Text((info.size/1024).coerceAtLeast(1).toString()+" KB"+if(info.at>0) " · "+java.text.DateFormat.getDateInstance().format(java.util.Date(info.at)) else "")},leadingContent={Icon(if(tab==3)Icons.Default.PlayCircle else Icons.Default.Description,null)},trailingContent={IconButton(onClick={onJump(MimiMessageRef(info.owner,info.position,false))}){Icon(Icons.Default.ArrowForward,"Mở tin nhắn")}},modifier=Modifier.clickable{onOpen(info)})
              HorizontalDivider()
            }
          }
          item(key="footer"){
            if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
            else if(failure)TextButton(onClick={requested++}){Text("Thử tải lại")}
            else if(!more&&media.isEmpty()&&links.isEmpty()&&!(tab==0&&artifacts.any{!it.kind.document})&&!(tab==1&&artifacts.any{it.kind.document}))Text("Chưa có nội dung",Modifier.padding(24.dp))
            else if(more)TextButton(onClick={requested++}){Text("Tải thêm")}
          }
        }
      }
    }
    artifactPreview?.let{item->AlertDialog(onDismissRequest={artifactPreview=null},title={Text(item.kind.label+" · "+item.id.take(8))},text={Column(Modifier.heightIn(max=460.dp).verticalScroll(rememberScrollState())){if(callRunning&&item.kind==CreativeKind.VIDEO)Text("Kết thúc cuộc gọi trước khi phát video.")else ArtifactPreview(item)}},confirmButton={TextButton(onClick={artifactPreview=null}){Text("Đóng")}})}
    if(editing)AlertDialog(onDismissRequest={if(!editBusy)onCancelEdit()},title={Text("Sửa hồ sơ")},text={
      Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        MimiAvatar(editAvatar,name,Modifier.size(72.dp).align(Alignment.CenterHorizontally))
        OutlinedTextField(draft,{draft=it.take(40)},label={Text("Tên trợ lý")},singleLine=true,enabled=!editBusy)
        TextButton(onClick=onAvatar,enabled=!editBusy){Text("Chọn ảnh đại diện")}
        TextButton(onClick=onCamera,enabled=!editBusy){Text("Chụp ảnh đại diện")}
        if(editAvatar!=null)TextButton(onClick=onResetAvatar,enabled=!editBusy){Text("Đặt lại ảnh mặc định")}
        if(editBusy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(editError.isNotBlank())Text(editError,color=MaterialTheme.colorScheme.error)
      }
    },confirmButton={TextButton(enabled=!editBusy,onClick={onSaveEdit(draft)}){Text("Lưu")}},dismissButton={TextButton(enabled=!editBusy,onClick=onCancelEdit){Text("Hủy")}})
  }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun MimiProfileMediaCell(info:MimiMediaInfo,store:AgentWebHistoryStore,modifier:Modifier,onOpen:()->Unit,onJump:()->Unit){
  val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,info){
    value=try{withContext(Dispatchers.IO){val bytes=store.mediaBytes(info);BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=4})?.asImageBitmap()}}catch(e:CancellationException){throw e}catch(_:Exception){null}
  }
  Box(modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant).combinedClickable(onClick=onOpen,onLongClick=onJump),contentAlignment=Alignment.Center){
    val bitmap=thumb
    if(bitmap!=null)Image(bitmap,info.name,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)else Icon(Icons.Default.Image,info.name)
  }
}

@Composable private fun MimiGeneratedMediaCell(artifact:LocalArtifact,modifier:Modifier,onOpen:()->Unit){
  val context=LocalContext.current
  val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,artifact){
    value=try{withContext(Dispatchers.IO){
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
