package com.hyperosplus.app.ai

import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.media.MediaDataSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay

@Composable internal fun MimiMediaTile(info:MimiMediaInfo,store:AgentWebHistoryStore,onOpen:()->Unit){
  val base=MimiMessagePolicy.imageKindBase(info.kind)
  val thumb by produceState<android.graphics.Bitmap?>(null,info){
    if(base=="image")value=try{withContext(Dispatchers.IO){val bytes=store.mediaBytes(info);BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=4})}}catch(e:CancellationException){throw e}catch(_:Exception){null}
  }
  val sizeLabel=(info.size/1024).coerceAtLeast(1).toString()+" KB"
  Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.fillMaxWidth().clickable(onClick=onOpen)){
    Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
      thumb?.let{
        Image(it.asImageBitmap(),info.name,Modifier.fillMaxWidth().heightIn(min=84.dp,max=200.dp).clip(RoundedCornerShape(10.dp)),contentScale=ContentScale.Crop)
      }
      Row(Modifier.fillMaxWidth().padding(horizontal=2.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        if(base=="voice"||base=="video")Icon(Icons.Default.PlayCircle,contentDescription="Phát clip",tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(22.dp))
        else if(base!="image")Icon(Icons.Default.Description,contentDescription="Tệp",tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(20.dp))
        Column(Modifier.weight(1f)){
          Text(info.name,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelLarge)
          val sub=when(base){"voice"->"Clip âm thanh · "+sizeLabel;"video"->"Clip video · "+sizeLabel;else->sizeLabel}
          Text(sub,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
  }
}

@Composable internal fun MimiMediaDialog(info:MimiMediaInfo,store:AgentWebHistoryStore,onClose:()->Unit,onSave:()->Unit,onReuse:()->Unit,playbackAllowed:Boolean=true,onAnnotated:((ByteArray)->Unit)?=null){
  val context=LocalContext.current
  val bytes by produceState<ByteArray?>(null,info){value=try{withContext(Dispatchers.IO){store.mediaBytes(info)}}catch(e:CancellationException){throw e}catch(_:Exception){null}}
  var fullScreen by remember(info){mutableStateOf(false)}
  var annotating by remember(info){mutableStateOf(false)}
  if(annotating&&bytes!=null&&MimiMessagePolicy.isImageKind(info.kind)){
    MimiImageAnnotatorDialog(bytes!!,onDismiss={annotating=false},onConfirm={edited->
      annotating=false
      onAnnotated?.invoke(edited)
      onClose()
    })
  }else if(fullScreen&&bytes!=null&&MimiMessagePolicy.isImageKind(info.kind))MimiFullImage(bytes!!,info.name,{fullScreen=false},onAnnotate=if(onAnnotated!=null){{fullScreen=false;annotating=true}}else null)
  else AlertDialog(onDismissRequest=onClose,title={Text(info.name)},text={
    Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())){
      val data=bytes
      if(data==null)Text("Đang tải hoặc tệp không còn khả dụng.")
      else when(MimiMessagePolicy.imageKindBase(info.kind)){
        "image"->{
          val image=remember(data){BitmapFactory.decodeByteArray(data,0,data.size)?.asImageBitmap()}
          image?.let{Image(it,info.name,Modifier.fillMaxWidth(),contentScale=ContentScale.Fit)}
          Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            TextButton(onClick={fullScreen=true}){Text("Toàn màn hình")}
            if(onAnnotated!=null)TextButton(onClick={annotating=true}){Text("Vẽ chú thích")}
          }
        }
        "voice"->if(playbackAllowed)MimiVoicePlayer(data)else Text("Kết thúc cuộc gọi hoặc ghi âm trước khi phát bản ghi.")
        "video"->if(playbackAllowed){
          val videoFile by produceState<java.io.File?>(null,data){
            value=withContext(Dispatchers.IO){
              try{java.io.File.createTempFile("mimi_clip_",".mp4",context.cacheDir).apply{writeBytes(data)}}
              catch(_:Exception){null}
            }
          }
          DisposableEffect(videoFile){onDispose{try{videoFile?.delete()}catch(_:Exception){}}}
          val ready=videoFile
          if(ready!=null)LocalVideoPreview(ready)
          else Box(Modifier.fillMaxWidth().height(120.dp),contentAlignment=Alignment.Center){CircularProgressIndicator()}
        }else Text("Kết thúc cuộc gọi hoặc ghi âm trước khi phát video.")
        "file"->Text("Tệp gốc · "+info.mime+" · "+(info.size/1024)+" KB. Lưu tệp để mở bằng ứng dụng phù hợp.")
        else->Text(data.toString(Charsets.UTF_8))
      }
    }
  },confirmButton={TextButton(enabled=bytes!=null,onClick=onSave){Text("Lưu tệp")}},dismissButton={Row{TextButton(enabled=bytes!=null,onClick=onReuse){Text("Dùng lại")};TextButton(onClick=onClose){Text("Đóng")}}})
}

@Composable internal fun MimiVoicePlayer(bytes:ByteArray){
  val context=LocalContext.current
  var player by remember(bytes){mutableStateOf<MediaPlayer?>(null)}
  var playing by remember(bytes){mutableStateOf(false)}
  var length by remember(bytes){mutableStateOf(0)}
  var position by remember(bytes){mutableStateOf(0)}
  var speed by remember(bytes){mutableStateOf(1f)}
  var error by remember(bytes){mutableStateOf(false)}
  DisposableEffect(bytes){
    var local:MediaPlayer?=null
    try{
      val mp=MediaPlayer();local=mp
      mp.setDataSource(object:MediaDataSource(){
        override fun getSize():Long=bytes.size.toLong()
        override fun readAt(position:Long,buffer:ByteArray,offset:Int,size:Int):Int{
          if(position<0||position>=bytes.size)return -1
          val count=minOf(size,bytes.size-position.toInt())
          bytes.copyInto(buffer,offset,position.toInt(),position.toInt()+count);return count
        }
        override fun close(){}
      })
      mp.setOnPreparedListener{length=it.duration;player=it}
      mp.setOnCompletionListener{playing=false;position=0;it.seekTo(0)}
      mp.setOnErrorListener{_,_,_->error=true;playing=false;true}
      mp.prepareAsync()
    }catch(_:Exception){error=true}
    onDispose{runCatching{local?.release()}}
  }
  LaunchedEffect(player,playing){while(playing){position=runCatching{player?.currentPosition?:0}.getOrDefault(0);delay(100)}}
  val peaks=remember(bytes){List(48){i->
    val count=((bytes.size-44)/2).coerceAtLeast(0)
    var peak=0
    for(s in (i*count/48 until (i+1)*count/48).step(8)){val j=44+s*2;if(j+1<bytes.size){val value=((bytes[j].toInt() and 255) or (bytes[j+1].toInt() shl 8)).toShort().toInt();peak=maxOf(peak,kotlin.math.abs(value))}}
    (peak/32768f).coerceIn(.04f,1f)
  }}
  val color=MaterialTheme.colorScheme.primary
  Canvas(Modifier.fillMaxWidth().height(42.dp)){peaks.forEachIndexed{i,p->val x=(i+.5f)*size.width/peaks.size;val h=p*size.height*.46f;drawLine(color,Offset(x,size.height/2-h),Offset(x,size.height/2+h),strokeWidth=3.dp.toPx())}}
  Slider(value=position.toFloat().coerceIn(0f,length.coerceAtLeast(1).toFloat()),onValueChange={position=it.toInt();runCatching{player?.seekTo(position)}},valueRange=0f..length.coerceAtLeast(1).toFloat(),enabled=player!=null)
  Row(verticalAlignment=Alignment.CenterVertically){
    val playLabel=if(playing)
      "Tạm dừng"
    else
      "Phát"
    TextButton(enabled=player!=null&&!error,onClick={runCatching{val p=player?:return@runCatching;if(playing)p.pause()else{p.playbackParams=p.playbackParams.setSpeed(speed);p.start()};playing=!playing}.onFailure{error=true}}){Text(playLabel)}
    Text((position/1000).toString()+" / "+(length/1000)+" giây",Modifier.weight(1f))
    TextButton(onClick={speed=when(speed){1f->1.5f;1.5f->2f;else->1f};if(playing)runCatching{player?.let{it.playbackParams=it.playbackParams.setSpeed(speed)}}}){Text(speed.toString()+"×")}
  }
  if(error)Text("Không phát được bản ghi.",color=MaterialTheme.colorScheme.error)
}

@Composable internal fun MimiLibraryDialog(store:AgentWebHistoryStore,revision:Long,onClose:()->Unit,onOpen:(MimiMediaInfo)->Unit,onJump:(MimiMediaInfo)->Unit){
  val media by produceState(emptyList<MimiMediaInfo>(),revision){value=try{withContext(Dispatchers.IO){store.mediaInfo(limit=500)}}catch(e:CancellationException){throw e}catch(_:Exception){emptyList()}}
  var filter by remember{mutableStateOf("")}
  AlertDialog(onDismissRequest=onClose,title={Text("Ảnh, tệp và âm thanh")},text={Column{
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("" to "Tất cả","image" to "Ảnh","text" to "Tệp","voice" to "Thoại").forEach{(id,label)->FilterChip(selected=filter==id,onClick={filter=id},label={Text(label)})}}
    LazyColumn(Modifier.heightIn(max=420.dp)){items(media.filter{filter.isEmpty()||MimiMessagePolicy.imageKindBase(it.kind)==filter||filter=="text"&&it.kind=="file"},key={it.owner+":"+it.position+":"+it.kind}){info->MimiMediaTile(info,store,onOpen={onOpen(info)});TextButton(onClick={onJump(info)}){Text("Mở tin nhắn")}}}
    if(media.isEmpty())Text("Chưa có tệp đã lưu.")
  }},confirmButton={TextButton(onClick=onClose){Text("Đóng")}})
}

@Composable private fun MimiFullImage(bytes:ByteArray,name:String,onClose:()->Unit,onAnnotate:(()->Unit)?=null){
  val bitmap=remember(bytes){BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.asImageBitmap()}
  var scale by remember(bytes){mutableStateOf(1f)}
  var pan by remember(bytes){mutableStateOf(Offset.Zero)}
  val transform=rememberTransformableState{zoom,move,_->scale=(scale*zoom).coerceIn(1f,5f);pan=if(scale==1f)Offset.Zero else pan+move}
  Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false)){
    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
      Box(Modifier.fillMaxSize()){
        bitmap?.let{Image(it,name,Modifier.fillMaxSize().graphicsLayer{scaleX=scale;scaleY=scale;translationX=pan.x;translationY=pan.y}.transformable(transform),contentScale=ContentScale.Fit)}
        Row(Modifier.align(Alignment.TopEnd).padding(12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
          if(onAnnotate!=null)TextButton(onClick=onAnnotate){Text("Vẽ chú thích")}
          TextButton(onClick=onClose){Text("Đóng")}
        }
        TextButton(onClick={scale=1f;pan=Offset.Zero},modifier=Modifier.align(Alignment.BottomEnd).padding(12.dp)){Text("Đặt lại")}
      }
    }
  }
}
