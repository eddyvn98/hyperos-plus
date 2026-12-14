package com.hyperosplus.app.ai

import org.json.JSONObject
import java.net.URI

/** Declarative data only: no HTML, script, executable actions or arbitrary network resources. */
internal sealed interface RichBlock {
  data class Chart(val title:String,val kind:String,val unit:String,val points:List<Pair<String,Double>>):RichBlock
  data class Flow(val title:String,val steps:List<String>):RichBlock
  data class Calculator(val title:String,val inputs:List<CalcInput>,val expression:CalcExpr,val unit:String):RichBlock
  data class Callout(val title:String,val text:String,val tone:String):RichBlock
  data class FollowUps(val items:List<String>):RichBlock
  data class Artifact(val value:LocalArtifact):RichBlock
  data class Adaptive(val value:AdaptiveBlock):RichBlock
  data class Sources(val items:List<SourceEntry>):RichBlock
}
internal object RichResponse {
  val instructions="""
    Trình bày tự nhiên bằng Markdown: tiêu đề vừa phải, in đậm điểm chính, bảng Markdown khi so sánh.
    Khi trực quan thực sự hữu ích, thêm một khối dữ liệu JSON trong fence ```ong-ui (đóng bằng ```).
    Schema hợp lệ:
    {"type":"chart","title":"Tiêu đề","kind":"bar","unit":"%","points":[{"label":"A","value":10},{"label":"B","value":20}]}
    kind: bar, line hoặc pie (pie chỉ giá trị không âm, tổng dương). Chỉ số liệu có căn cứ hoặc ghi rõ giả định; không bịa số liệu.
    Khi người dùng cần đổi các giả định để tính toán, có thể thêm công cụ tính cục bộ:
    {"type":"calculator","title":"Tổng chi phí","inputs":[{"id":"price","label":"Đơn giá","value":10000,"unit":"đ"},{"id":"qty","label":"Số lượng","value":2,"unit":""}],"expression":["*","price","qty"],"unit":"đ"}
    expression là số, id biến hoặc mảng [phép toán,trái,phải], hỗ trợ +,-,*,/,pow,min,max. Không mã JavaScript, không công thức tùy ý. Nêu giả định và đơn vị; công thức phải chính xác.
    {"type":"flow","title":"Quy trình","steps":["Bước 1","Bước 2"]}
    {"type":"callout","title":"Lưu ý","text":"Nội dung","tone":"warning"}
    tone: info, warning, success. Không lạm dụng khối màu.
    Sau câu trả lời, nếu hữu ích, thêm duy nhất một fence:
    {"type":"followups","items":["Yêu cầu tiếp theo 1","Yêu cầu tiếp theo 2"]}
    Tối đa 3 gợi ý ngắn, có thể thực hiện bằng chat. Không tự gọi hành động, không tự tải ảnh/HTML/script.
    Không tạo link tệp giả; chỉ nói đã tạo sản phẩm nếu công cụ thực sự trả về tệp.
  """.trimIndent()+"\n"+AdaptiveUi.instructions
  fun parse(raw:String):RichBlock? = try {
    require(raw.length<=128_000)
    val tok=org.json.JSONTokener(raw.trim())
    val o=tok.nextValue() as JSONObject
    require(tok.nextClean()=='\u0000')
    require(o.optString("type")=="sources"||raw.length<=24_000)
    fun string(key:String,max:Int)=o.getString(key).trim().also{require(it.isNotBlank()&&it.length<=max)}
    fun list(key:String,max:Int,len:Int):List<String>{
      val arr=o.getJSONArray(key);require(arr.length() in 1..max)
      return (0 until arr.length()).map{arr.getString(it).trim().also{v->require(v.isNotEmpty()&&v.length<=len)}}
    }
    when(o.getString("type")){
      "chart"->{
        val p=o.getJSONArray("points");require(p.length() in 1..24)
        val kind=o.optString("kind","bar");require(kind in setOf("bar","line","pie"))
        val points=(0 until p.length()).map{
          val row=p.getJSONObject(it);val label=row.getString("label").trim();val value=row.getDouble("value")
          require(label.length in 1..60&&value.isFinite()&&kotlin.math.abs(value)<=1e15);label to value
        }
        if(kind=="pie")require(points.all{it.second>=0}&&points.sumOf{it.second}>0)
        RichBlock.Chart(string("title",120),kind,o.optString("unit").take(20),points)
      }
      "sources"->{
        require(o.keys().asSequence().toSet()==setOf("type","urls"))
        val urls=list("urls",SourcePresentation.LIMIT,1200)
        val items=SourcePresentation.entries(urls)
        require(items.isNotEmpty()&&urls.all{WebResearchPolicy.sourceUrl(it)!=null})
        RichBlock.Sources(items)
      }
      "adaptive"->RichBlock.Adaptive(AdaptiveUi.parse(o))
      "calculator"->LocalCalculator.parse(o)
      "flow"->RichBlock.Flow(string("title",120),list("steps",16,240))
      "callout"->RichBlock.Callout(string("title",100),string("text",1200),o.optString("tone","info").also{require(it in setOf("info","warning","success"))})
      "followups"->RichBlock.FollowUps(list("items",3,180).distinct())
      "artifact"->{val id=string("id",36);require(java.util.UUID.fromString(id).toString()==id);RichBlock.Artifact(LocalArtifact(id,CreativeKind.valueOf(string("kind",10).uppercase(java.util.Locale.ROOT))))}
      else->null
    }
  }catch(_:Exception){null}
  private val fences=Regex("(?ms)^\\s*```ong-ui[ \\t]*\\n(.*?)^\\s*```[ \\t]*$")
  fun plain(text:String):String=fences.replace(text){m->
    when(val b=parse(m.groupValues[1])){
      is RichBlock.Chart->b.title+"\n"+b.points.joinToString("\n"){it.first+": "+it.second+" "+b.unit}
      is RichBlock.Calculator->LocalCalculator.plain(b)
      is RichBlock.Flow->b.title+"\n"+b.steps.mapIndexed{i,v->"${i+1}. $v"}.joinToString("\n")
      is RichBlock.Callout->b.title+": "+b.text
      is RichBlock.FollowUps->""
      is RichBlock.Artifact->"[Tệp "+b.value.kind.label+"]"
      is RichBlock.Adaptive->AdaptiveUi.plain(b.value)
      is RichBlock.Sources->SourcePresentation.plain(b.items.map{it.url})
      else->m.value
    }
  }.trim()
  fun linksafe(raw:String):Boolean=try{val u=URI(raw);u.scheme=="https"&&u.host!=null&&u.userInfo==null&&raw.length<=2000}catch(_:Exception){false}
}
