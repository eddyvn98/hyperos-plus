package com.hyperosplus.app.ai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Preview-only camera, bound to lifecycle and released when leaving the gallery tile. */
@Composable internal fun MimiCameraTile(enabled:Boolean,liveCamera:Boolean,onCamera:()->Unit){
  val context=LocalContext.current
  val prefs=remember(context){context.getSharedPreferences("agent_web_prefs",Context.MODE_PRIVATE)}
  val hardware=remember(context){context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)}
  var granted by remember{mutableStateOf(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)}
  var failed by remember{mutableStateOf(false)}
  val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok->granted=ok;failed=false}
  LaunchedEffect(enabled,liveCamera,hardware){
    if(enabled&&liveCamera&&hardware&&!granted&&!prefs.getBoolean("preview_camera_permission_asked",false)){
      prefs.edit().putBoolean("preview_camera_permission_asked",true).apply()
      permission.launch(Manifest.permission.CAMERA)
    }
  }
  Box(Modifier.aspectRatio(1f).testTag("attachment-camera-tile").background(MaterialTheme.colorScheme.surfaceVariant)){
    if(enabled&&liveCamera&&hardware&&granted&&!failed)MimiLiveCameraPreview(Modifier.fillMaxSize(),onFailure={failed=true})
    val preview=enabled&&liveCamera&&hardware&&granted&&!failed
    Box(Modifier.fillMaxSize().clickable(enabled=enabled&&hardware){
      if(!granted&&liveCamera)permission.launch(Manifest.permission.CAMERA)else onCamera()
    },contentAlignment=if(preview)Alignment.BottomCenter else Alignment.Center){
      Column(Modifier.then(if(preview)Modifier.fillMaxWidth().background(Color.Black.copy(alpha=.34f)).padding(6.dp)else Modifier.padding(4.dp)),horizontalAlignment=Alignment.CenterHorizontally){
        Icon(Icons.Default.CameraAlt,"Chụp ảnh",Modifier.size(if(preview)25.dp else 36.dp),tint=if(preview)Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(if(!hardware)"Không có camera" else if(!granted&&liveCamera)"Bật camera" else "Camera",color=if(preview)Color.White else MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.labelMedium)
      }
    }
  }
}
@Composable private fun MimiLiveCameraPreview(modifier:Modifier,onFailure:()->Unit){
  val context=LocalContext.current
  val owner=LocalLifecycleOwner.current
  val failure by rememberUpdatedState(onFailure)
  val view=remember(context){PreviewView(context).apply{
    implementationMode=PreviewView.ImplementationMode.COMPATIBLE
    scaleType=PreviewView.ScaleType.FILL_CENTER
  }}
  DisposableEffect(view,owner){
    var disposed=false
    var provider:ProcessCameraProvider?=null
    var preview:Preview?=null
    val future=ProcessCameraProvider.getInstance(context.applicationContext)
    future.addListener({
      if(!disposed){
        try{
          val current=future.get();provider=current
          val selector=if(current.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
          val useCase=Preview.Builder().build();preview=useCase
          useCase.setSurfaceProvider(view.surfaceProvider)
          current.bindToLifecycle(owner,selector,useCase)
        }catch(_:Exception){failure()}
      }
    },ContextCompat.getMainExecutor(context))
    onDispose{disposed=true;preview?.let{runCatching{provider?.unbind(it)}}}
  }
  AndroidView(factory={view},modifier=modifier)
}
