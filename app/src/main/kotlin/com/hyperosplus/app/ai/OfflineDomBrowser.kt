package com.hyperosplus.app.ai

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Offline Chromium rendering of fetched HTML. No network subresources or native bridge. */
internal object OfflineDomBrowser {
  internal fun isolatedHtml(html:String):String{
    val doc=Jsoup.parse(html)
    doc.select("base,iframe,frame,object,embed,link,meta[http-equiv],script[src],form").remove()
    doc.head().prependElement("meta").attr("http-equiv","Content-Security-Policy")
      .attr("content","default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; connect-src 'none'; frame-src 'none'; form-action 'none'; base-uri 'none'")
    return doc.outerHtml()
  }
  suspend fun read(ctx:Context,query:BrowserQuery):BrowserPage{
    val doc=PublicPageBrowser.fetch(query)
    if(doc.type=="text/plain")return BrowserPage(doc.url,"",doc.content.take(15000),emptyList(),doc.content.length>15000)
    val html=withContext(Dispatchers.Default){isolatedHtml(doc.content)}
    return withContext(Dispatchers.Main){
      if(WebViewCompat.getCurrentWebViewPackage(ctx)==null)throw AiFailure("Android System WebView chưa sẵn sàng.")
      withTimeout(12000){render(ctx,doc.url,html)}
    }
  }
  @android.annotation.SuppressLint("SetJavaScriptEnabled")
  private suspend fun render(ctx:Context,source:String,html:String):BrowserPage=suspendCancellableCoroutine{continuation->
    val web=WebView(ctx.applicationContext)
    val handler=Handler(Looper.getMainLooper())
    var closed=false
    var loaded=false
    fun close(){
      if(closed)return
      closed=true
      handler.removeCallbacksAndMessages(null)
      runCatching{web.stopLoading()}
      runCatching{web.destroy()}
    }
    fun fail(message:String){
      if(!closed&&continuation.isActive)continuation.resumeWithException(AiFailure(message))
      close()
    }
    continuation.invokeOnCancellation{handler.post{close()}}
    try{
      web.settings.apply{
        javaScriptEnabled=true
        blockNetworkLoads=true
        allowFileAccess=false
        allowContentAccess=false
        domStorageEnabled=false
        javaScriptCanOpenWindowsAutomatically=false
        setSupportMultipleWindows(false)
        cacheMode=android.webkit.WebSettings.LOAD_NO_CACHE
      }
      web.webChromeClient=object:WebChromeClient(){
        override fun onPermissionRequest(request:android.webkit.PermissionRequest){request.deny()}
      }
      web.webViewClient=object:WebViewClient(){
        override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest)=true
        override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest):WebResourceResponse=
          WebResourceResponse("text/plain","UTF-8",ByteArrayInputStream(ByteArray(0)))
        override fun onRenderProcessGone(view:WebView,detail:RenderProcessGoneDetail):Boolean{
          fail("WebView renderer bị dừng.");return true
        }
        override fun onPageFinished(view:WebView,url:String){
          if(loaded||closed)return
          loaded=true
          handler.postDelayed({
            if(closed||!continuation.isActive)return@postDelayed
            view.evaluateJavascript("(function(){var t=document.body?document.body.innerText:'';return JSON.stringify({title:document.title,text:t.slice(0,15000),truncated:t.length>15000});})()"){raw->
              if(closed||!continuation.isActive)return@evaluateJavascript
              try{
                val json=JSONObject(JSONTokener(raw).nextValue() as String)
                val text=json.getString("text").trim()
                if(text.isBlank()){fail("DOM không có văn bản; trang có thể cần tài nguyên mạng.");return@evaluateJavascript}
                continuation.resume(BrowserPage(source,json.optString("title").take(300),text.take(15000),emptyList(),json.optBoolean("truncated")))
                close()
              }catch(_:Exception){fail("Không thể đọc DOM đã render.")}
            }
          },900)
        }
      }
      // Opaque data origin; never load remote URL into WebView.
      web.loadDataWithBaseURL(null,html,"text/html","UTF-8",null)
    }catch(_:Exception){fail("Không thể khởi tạo WebView.")}
  }
}
