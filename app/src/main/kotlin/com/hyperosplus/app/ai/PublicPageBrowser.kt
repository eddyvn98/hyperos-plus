package com.hyperosplus.app.ai

import java.net.Inet4Address
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup

internal data class BrowserQuery(val url:String,val question:String,val renderJs:Boolean=false)
internal data class BrowserPage(val url:String,val title:String,val text:String,val links:List<Pair<String,String>>,val truncated:Boolean)
internal data class BrowserDocument(val url:String,val type:String,val content:String)

/** Independent public HTTP/HTML browser; no cookies, scripts, credentials or private-network connections. */
internal object PublicPageBrowser {
  private val command=Regex("(?i)^\\s*(?:đọc web|browser|mở trang web)(?:\\s+(js))?\\s*:\\s*(\\S+)\\s*(.*)$",RegexOption.DOT_MATCHES_ALL)
  fun requested(value:String)=command.matches(value)
  fun query(value:String):BrowserQuery? {
    val m=command.matchEntire(value)?:return null
    val url=validated(m.groupValues[2])?:return null
    if(!WebResearchPolicy.allowed(value))return null
    return BrowserQuery(url.toString(),m.groupValues[3].trim().ifBlank{"Tóm tắt nội dung chính và nêu giới hạn dữ liệu."},m.groupValues[1].isNotEmpty())
  }
  internal fun validated(raw:String):HttpUrl? {
    val u=raw.toHttpUrlOrNull()?:return null
    return u.takeIf{WebResearchPolicy.sourceUrl(raw)!=null&&it.isHttps&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()&&it.host.contains('.')&&it.fragment==null}
  }
  internal fun publicAddress(a:InetAddress):Boolean {
    if(a !is Inet4Address)return false
    val p=a.address.map{it.toInt() and 255}
    val x=p[0];val y=p[1];val z=p[2]
    return x in 1..223&&x!=10&&x!=127&&!(x==100&&y in 64..127)&&
      !(x==169&&y==254)&&!(x==172&&y in 16..31)&&
      !(x==192&&(y==168||y==0||y==88&&z==99))&&
      !(x==198&&(y in 18..19||y==51&&z==100))&&!(x==203&&y==0&&z==113)
  }
  private val client=OkHttpClient.Builder()
    .dns(object:Dns{
      override fun lookup(hostname:String):List<InetAddress>{
        val all=Dns.SYSTEM.lookup(hostname)
        val v4=all.filter{it is Inet4Address}
        if(v4.isEmpty()||v4.any{!publicAddress(it)})throw UnknownHostException("Public IPv4 required")
        return v4
      }
    }).proxy(Proxy.NO_PROXY).cookieJar(CookieJar.NO_COOKIES)
    .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
    .connectTimeout(12,TimeUnit.SECONDS).readTimeout(15,TimeUnit.SECONDS)
    .callTimeout(25,TimeUnit.SECONDS).build()
  internal fun extract(url:String,html:String):BrowserPage{
    val doc=Jsoup.parse(html,url)
    doc.select("script,style,noscript,template,svg,iframe").remove()
    val text=doc.body()?.text().orEmpty().trim()
    if(text.isBlank())throw AiFailure("Trang không có văn bản HTML đọc được; có thể cần JavaScript.")
    val links=doc.select("a[href]").asSequence().mapNotNull{a->
      validated(a.absUrl("href"))?.let{a.text().take(100) to it.toString()}
    }.distinctBy{it.second}.take(25).toList()
    return BrowserPage(url,doc.title().take(300),text.take(15000),links,text.length>15000)
  }
  suspend fun read(query:BrowserQuery,scopeHost:String?=null):BrowserPage{
    val doc=fetch(query,scopeHost)
    return if(doc.type=="text/plain")BrowserPage(doc.url,"",doc.content.take(15000),emptyList(),doc.content.length>15000) else extract(doc.url,doc.content)
  }
  suspend fun fetch(query:BrowserQuery,scopeHost:String?=null):BrowserDocument=runInterruptible(Dispatchers.IO){
    var url=validated(query.url)?:throw AiFailure("URL công khai HTTPS không hợp lệ.")
    val visited=mutableSetOf<String>()
    repeat(5){
      if(scopeHost!=null&&url.host!=scopeHost)throw AiFailure("Browser agent không tự chuyển sang tên miền khác.")
      if(!visited.add(url.toString()))throw AiFailure("Trang chuyển hướng vòng lặp.")
      val request=Request.Builder().url(url).get().header("Accept","text/html,application/xhtml+xml,text/plain").header("User-Agent","HyperOS-Agent/1.0").build()
      client.newCall(request).execute().use{response->
        if(response.code in setOf(301,302,303,307,308)){
          val next=response.header("Location")?.let{url.resolve(it)}
          url=next?.let{validated(it.toString())}?:throw AiFailure("Chuyển hướng không hợp lệ.")
        }else{
          if(!response.isSuccessful)throw AiFailure("Trang web trả HTTP "+response.code+".")
          val body=response.body?:throw AiFailure("Trang không có nội dung.")
          val mime=body.contentType()
          val type=mime?.let{it.type+"/"+it.subtype}.orEmpty()
          if(type !in setOf("text/html","application/xhtml+xml","text/plain"))throw AiFailure("Browser chỉ hỗ trợ HTML và văn bản công khai.")
          val data=body.byteStream().use{DashScopeClient.readBounded(it,1_500_000)}.toString(mime?.charset(Charsets.UTF_8)?:Charsets.UTF_8)
          return@runInterruptible BrowserDocument(url.toString(),type,data)
        }
      }
    }
    throw AiFailure("Trang chuyển hướng quá nhiều lần.")
  }
}
