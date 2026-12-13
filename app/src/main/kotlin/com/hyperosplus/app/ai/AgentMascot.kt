package com.hyperosplus.app.ai

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hyperosplus.app.R

/** Original CSS-animated SVGs, bundled locally. No JS, network, browser session or bridge. */
internal class MascotView(context:Context):FrameLayout(context) {
  private var renderer:WebView?=null
  private var current:MascotState?=null
  private val fallback=ImageView(context).apply{
    setImageResource(R.drawable.mascot_idle)
    scaleType=ImageView.ScaleType.FIT_CENTER
    importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
  }
  init{
    importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    addView(fallback,LayoutParams(-1,-1))
  }
  fun show(state:MascotState){
    if(current==state&&renderer!=null)return
    current=state
    if(!ValueAnimator.areAnimatorsEnabled()){release();return}
    try{
      val svg=context.assets.open("mascot/"+state.asset+".svg").bufferedReader(Charsets.UTF_8).use{it.readText()}
      val view=renderer?:WebView(context).apply{
        setBackgroundColor(Color.TRANSPARENT)
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable=false;isClickable=false;isLongClickable=false
        isVerticalScrollBarEnabled=false;isHorizontalScrollBarEnabled=false
        settings.apply{
          javaScriptEnabled=false;domStorageEnabled=false;allowFileAccess=false;allowContentAccess=false
          blockNetworkLoads=true;setSupportZoom(false);builtInZoomControls=false;displayZoomControls=false
        }
        webViewClient=object:WebViewClient(){
          override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest)=true
          override fun onPageFinished(view:WebView,url:String?){if(renderer===view)fallback.visibility=View.INVISIBLE}
        }
        renderer=this
        this@MascotView.addView(this,LayoutParams(-1,-1))
      }
      view.stopLoading()
      fallback.visibility=View.VISIBLE
      val html="<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"+
        "<meta http-equiv='Content-Security-Policy' content=\"default-src 'none'; style-src 'unsafe-inline'\">"+
        "<style>html,body{margin:0;padding:0;width:100%;height:100%;overflow:hidden;background:transparent}svg{display:block;width:100%;height:100%}</style></head><body>"+svg+"</body></html>"
      view.loadDataWithBaseURL(null,html,"text/html","UTF-8",null)
      if(windowVisibility==View.VISIBLE)view.onResume()else view.onPause()
    }catch(_:Exception){release()}
  }
  override fun onWindowVisibilityChanged(visibility:Int){
    super.onWindowVisibilityChanged(visibility)
    if(visibility==View.VISIBLE)renderer?.onResume()else renderer?.onPause()
  }
  fun release(){
    val view=renderer
    renderer=null;current=null
    if(view!=null){removeView(view);view.stopLoading();view.onPause();view.destroy()}
    fallback.visibility=View.VISIBLE
  }
}

@Composable
internal fun AgentMascot(state:MascotState= MascotState.IDLE,size:Dp=40.dp,animated:Boolean=true){
  val owner=LocalLifecycleOwner.current
  var resumed by remember(owner){mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))}
  DisposableEffect(owner){
    val observer=LifecycleEventObserver{_,_->resumed=owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)}
    owner.lifecycle.addObserver(observer)
    onDispose{owner.lifecycle.removeObserver(observer)}
  }
  if(animated&&resumed&&ValueAnimator.areAnimatorsEnabled()){
    AndroidView(factory={MascotView(it)},modifier=Modifier.size(size),update={it.show(state)},onRelease={it.release()})
  }else Image(painterResource(R.drawable.mascot_idle),contentDescription=null,modifier=Modifier.size(size))
}
