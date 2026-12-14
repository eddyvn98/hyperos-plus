package com.hyperosplus.app.ai

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale

/** Only display real returned URLs. Site labels are derived locally, never invented article titles. */
internal data class SourceEntry(val url:String,val site:String,val path:String)
internal object SourcePresentation{
  const val LIMIT=96
  private val headings=setOf("## Nguồn do DashScope trả về","## Nguồn công cụ trả về","## Nguồn trả về từ các bước nghiên cứu")
  private val numbered=Regex("^[-*]\\s+\\[Nguồn \\d+\\]\\((https://[^\\s()]+)\\)$")
  private val rawLink=Regex("^[-*]\\s+(https://[^\\s()]+)$")
  fun entries(urls:List<String>):List<SourceEntry>{
    return urls.mapNotNull(WebResearchPolicy::sourceUrl).distinct().take(LIMIT).map{url->
      val uri=URI(url)
      val host=uri.host.lowercase(Locale.ROOT).removePrefix("www.")
      val path=uri.rawPath.orEmpty().ifBlank{"/"}
      SourceEntry(url,host,path)
    }
  }
  fun fence(urls:List<String>):String{
    val clean=entries(urls)
    if(clean.isEmpty())return ""
    val data=JSONObject().put("type","sources").put("urls",JSONArray(clean.map{it.url}))
    return "\n\n"+'\u0060'+'\u0060'+'\u0060'+"ong-ui\n"+data.toString()+"\n"+'\u0060'+'\u0060'+'\u0060'+"\n"
  }
  fun plain(urls:List<String>)=entries(urls).joinToString("\n",prefix="Nguồn:\n"){it.site+" — "+it.url}
  /** Legacy generated appendix only; leave ordinary Markdown, numbered citations and code intact. */
  fun legacy(lines:List<String>,start:Int):Pair<List<SourceEntry>,Int>?{
    if(lines.getOrNull(start)?.trim() !in headings)return null
    val urls=mutableListOf<String>()
    var end=start+1
    while(end<lines.size){
      val line=lines[end].trim()
      val url=(numbered.matchEntire(line)?:rawLink.matchEntire(line))?.groupValues?.get(1)?:break
      if(WebResearchPolicy.sourceUrl(url)==null)break
      urls.add(url);end++
    }
    if(urls.isEmpty()||urls.size>LIMIT)return null
    return entries(urls) to end
  }
}
