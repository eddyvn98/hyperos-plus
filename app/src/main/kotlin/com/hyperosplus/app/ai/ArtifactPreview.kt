package com.hyperosplus.app.ai

import android.graphics.BitmapFactory
import android.widget.VideoView
import android.widget.MediaController
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import java.io.File

/** Local verified artifact only. Playback is opt-in; never autoplays remote URLs. */
@Composable internal fun LocalVideoPreview(file:File){
  var play by remember(file){mutableStateOf(false)}
  var playbackError by remember(file){mutableStateOf(false)}
  val owner=LocalLifecycleOwner.current
  DisposableEffect(owner,file){
    val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_PAUSE||event==Lifecycle.Event.ON_STOP)play=false}
    owner.lifecycle.addObserver(observer)
    onDispose{owner.lifecycle.removeObserver(observer)}
  }
  if(playbackError)Text("Không phát được video này.",color=MaterialTheme.colorScheme.error)
  if(!play)OutlinedButton(onClick={playbackError=false;play=true},modifier=Modifier.fillMaxWidth()){Text("Phát video")}
  else AndroidView(factory={ctx->VideoView(ctx).apply{
    setVideoPath(file.absolutePath)
    setMediaController(MediaController(ctx).also{it.setAnchorView(this)})
    setOnPreparedListener{start()}
    setOnCompletionListener{play=false}
    setOnErrorListener{_,_,_->playbackError=true;play=false;true}
  }},modifier=Modifier.fillMaxWidth().height(220.dp),onRelease={it.stopPlayback()})
}
@Composable internal fun ArtifactPreview(artifact:LocalArtifact){
  val ctx=LocalContext.current
  val file=remember(artifact){CreativeArtifacts.file(ctx,artifact)}
  var notice by remember(artifact){mutableStateOf("")}
  val scope=rememberCoroutineScope()
  val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(artifact.kind.mime)){uri->
    if(uri!=null)scope.launch{notice=try{withContext(Dispatchers.IO){ctx.contentResolver.openOutputStream(uri)?.use{out->file.inputStream().use{it.copyTo(out)}}?:error("output")};"Đã lưu tệp."}catch(e:CancellationException){throw e}catch(_:Exception){"Không lưu được tệp."}}
  }
  if(!file.isFile){Text("Tệp không còn trên thiết bị.",color=MaterialTheme.colorScheme.onSurfaceVariant);return}
  if(artifact.kind==CreativeKind.IMAGE){
    val bitmap by produceState<android.graphics.Bitmap?>(null,file){
      value=withContext(Dispatchers.IO){
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeFile(file.absolutePath,bounds)
        var sample=1
        while(maxOf(bounds.outWidth,bounds.outHeight)/sample>1600)sample*=2
        BitmapFactory.decodeFile(file.absolutePath,BitmapFactory.Options().apply{inSampleSize=sample})
      }
    }
    bitmap?.let{Image(it.asImageBitmap(),contentDescription="Ảnh đã tạo",modifier=Modifier.fillMaxWidth().heightIn(max=380.dp),contentScale=ContentScale.Fit)}
  }else if(artifact.kind==CreativeKind.VIDEO)LocalVideoPreview(file)
  else if(artifact.kind==CreativeKind.PDF)LocalPdfPreview(file)
  else Surface(color=MaterialTheme.colorScheme.surfaceVariant,shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp)){
    Column(Modifier.fillMaxWidth().padding(14.dp)){Text(artifact.kind.label+" · "+artifact.kind.extension.uppercase(),style=MaterialTheme.typography.titleMedium);Text("Tệp đã tạo trên thiết bị · "+(file.length()/1024).coerceAtLeast(1)+" KB",style=MaterialTheme.typography.bodySmall)}
  }
  TextButton(onClick={save.launch("agent-"+artifact.id.take(8)+"."+artifact.kind.extension)}){Text("Lưu "+artifact.kind.label.lowercase())}
  if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
}
