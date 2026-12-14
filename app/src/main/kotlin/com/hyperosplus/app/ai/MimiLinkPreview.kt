package com.hyperosplus.app.ai

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.util.concurrent.TimeUnit

internal data class MimiLinkPreviewData(
  val url:String,
  val host:String,
  val siteName:String,
  val title:String,
  val description:String
)

internal object MimiLinkPreviewParser{
  private val urlRegex=Regex("https://[^\\s<>)\"']+")
  fun firstSafeUrl(text:String):String?{
    for(match in urlRegex.findAll(text)){
      val clean=match.value.trimEnd('.',',',';',':','!','?',')',']')
      if(RichResponse.linksafe(clean)&&PublicPageBrowser.validated(clean)!=null)return clean
    }
    return null
  }
  fun parse(url:String,html:String):MimiLinkPreviewData?{
    val safe=PublicPageBrowser.validated(url)?:return null
    val doc=Jsoup.parse(html,safe.toString())
    fun meta(attr:String,value:String)=doc.select("meta[$attr=$value]").firstOrNull()?.attr("content")?.trim().orEmpty()
    val title=meta("property","og:title")
      .ifBlank{meta("name","twitter:title")}
      .ifBlank{doc.title().trim()}
      .take(140)
    val description=meta("property","og:description")
      .ifBlank{meta("name","description")}
      .ifBlank{meta("name","twitter:description")}
      .take(220)
    val site=meta("property","og:site_name")
      .ifBlank{safe.host.removePrefix("www.")}
      .take(60)
    if(title.isBlank()&&description.isBlank())return null
    return MimiLinkPreviewData(safe.toString(),safe.host,site,title.ifBlank{site},description)
  }
}

internal object MimiLinkPreviewStore{
  internal const val FAIL_TTL_MS=5*60_000L
  private const val MAX_ENTRIES=64
  private val cache=object:LinkedHashMap<String,MimiLinkPreviewData>(MAX_ENTRIES,0.75f,true){
    override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,MimiLinkPreviewData>?)=size>MAX_ENTRIES
  }
  private val failed=object:LinkedHashMap<String,Long>(MAX_ENTRIES,0.75f,true){
    override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Long>?)=size>MAX_ENTRIES
  }
  private val client=OkHttpClient.Builder()
    .connectTimeout(5,TimeUnit.SECONDS)
    .readTimeout(5,TimeUnit.SECONDS)
    .followRedirects(false)
    .build()

  internal fun shouldSkipFailed(url:String,nowMs:Long=System.currentTimeMillis()):Boolean=synchronized(failed){
    val at=failed[url]?:return@synchronized false
    if(nowMs-at<FAIL_TTL_MS)return@synchronized true
    failed.remove(url)
    false
  }
  internal fun markFailed(url:String,nowMs:Long=System.currentTimeMillis()){synchronized(failed){failed[url]=nowMs}}
  internal fun clearForTest(){synchronized(cache){cache.clear()};synchronized(failed){failed.clear()}}

  suspend fun fetch(url:String):MimiLinkPreviewData?{
    val safe=PublicPageBrowser.validated(url)?.toString()?:return null
    synchronized(cache){cache[safe]}?.let{return it}
    if(shouldSkipFailed(safe))return null
    return withContext(Dispatchers.IO){
      try{
        val req=Request.Builder().url(safe)
          .header("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Mobile")
          .header("Accept","text/html,application/xhtml+xml")
          .build()
        client.newCall(req).execute().use{resp->
          if(!resp.isSuccessful){markFailed(safe);return@withContext null}
          val type=resp.header("Content-Type").orEmpty().lowercase()
          if(!type.contains("text/html")&&!type.contains("xhtml")){markFailed(safe);return@withContext null}
          val body=resp.body?.byteStream()?.use{DashScopeClient.readBounded(it,180_000)}?.toString(Charsets.UTF_8).orEmpty()
          val parsed=MimiLinkPreviewParser.parse(safe,body)
          if(parsed!=null)synchronized(cache){cache[safe]=parsed} else markFailed(safe)
          parsed
        }
      }catch(e:CancellationException){throw e}
      catch(_:Exception){markFailed(safe);null}
    }
  }
}

@Composable internal fun MimiLinkPreviewCard(url:String,fetchMetadata:Boolean=false){
  val uriHandler=LocalUriHandler.current
  val preview by produceState<MimiLinkPreviewData?>(null,url,fetchMetadata){
    value=if(!fetchMetadata)null else try{MimiLinkPreviewStore.fetch(url)}catch(e:CancellationException){throw e}catch(_:Exception){null}
  }
  val host=remember(url){runCatching{Uri.parse(url).host.orEmpty().removePrefix("www.")}.getOrDefault("")}
  val data=preview
  Surface(
    shape=RoundedCornerShape(12.dp),
    color=MaterialTheme.colorScheme.surface.copy(alpha=.72f),
    modifier=Modifier.fillMaxWidth().clickable{try{uriHandler.openUri(url)}catch(_:Exception){}}
  ){
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)){
      Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(topStart=12.dp,bottomStart=12.dp)).background(MaterialTheme.colorScheme.primary))
      Column(Modifier.weight(1f).padding(horizontal=10.dp,vertical=7.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
        Text(data?.siteName?:host.ifBlank{"Liên kết"},style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
        Text(data?.title?:url,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.Medium,maxLines=2,overflow=TextOverflow.Ellipsis)
        val desc=data?.description.orEmpty()
        if(desc.isNotBlank()){
          Text(desc,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
        }
      }
    }
  }
}
