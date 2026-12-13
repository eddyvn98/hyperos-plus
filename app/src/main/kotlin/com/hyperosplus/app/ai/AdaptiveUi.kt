package com.hyperosplus.app.ai

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.round

/** Versioned, local, declarative subset inspired by A2UI. No code, URLs as actions, or tool invocation. */
internal sealed interface AdaptiveBlock{
  data class Form(val title:String,val fields:List<UiField>,val submit:String):AdaptiveBlock
  data class Plot(val title:String,val kind:String,val xUnit:String,val yUnit:String,val series:List<UiSeries>):AdaptiveBlock
  data class Metrics(val title:String,val items:List<UiMetric>):AdaptiveBlock
  data class Gallery(val title:String,val items:List<LocalArtifact>):AdaptiveBlock
  data class Links(val title:String,val items:List<Pair<String,String>>):AdaptiveBlock
  data class Layout(val title:String,val columns:Int,val children:List<AdaptiveBlock>):AdaptiveBlock
}
internal data class UiField(val id:String,val label:String,val kind:String,val initial:String,
  val options:List<String> = emptyList(),val min:Double=0.0,val max:Double=100.0,val step:Double=1.0,val required:Boolean=false)
internal data class UiPoint(val x:Double,val y:Double)
internal data class UiSeries(val label:String,val points:List<UiPoint>)
internal data class UiMetric(val label:String,val value:String,val detail:String)
internal object AdaptiveUi{
  private val id=Regex("[A-Za-z][A-Za-z0-9_]{0,31}")
  private fun JSONObject.text(key:String,limit:Int,optional:Boolean=false):String{
    val s=if(optional&&!has(key))"" else get(key) as? String?:error("text")
    require(s.length<=limit&&(optional||s.isNotBlank())&&'\u0000' !in s)
    return s
  }
  private fun JSONObject.number(key:String):Double=(get(key) as? Number)?.toDouble()?.also{require(it.isFinite()&&abs(it)<=1e12)}?:error("number")
  private fun JSONObject.keysOnly(vararg keys:String){require(this.keys().asSequence().all{it in keys})}
  private fun JSONObject.items(key:String,max:Int):List<JSONObject>{
    val a=getJSONArray(key);require(a.length() in 1..max)
    return List(a.length()){a.getJSONObject(it)}
  }
  fun parse(o:JSONObject):AdaptiveBlock{
    require(o.opt("version") is Number&&o.getInt("version")==1&&o.getDouble("version")==1.0)
    o.keysOnly("type","version","body")
    var count=0
    fun block(b:JSONObject,depth:Int):AdaptiveBlock{
      require(depth<=1&&++count<=9)
      val title=b.text("title",120)
      return when(b.text("type",20)){
        "form"->{
          b.keysOnly("type","title","fields","submit")
          val fields=b.items("fields",10).map{v->
            v.keysOnly("id","label","kind","initial","options","min","max","step","required")
            val key=v.text("id",32);require(id.matches(key))
            val kind=v.text("kind",20);require(kind in setOf("text","number","checkbox","select","slider"))
            val raw=v.get("initial")
            val initial=when(kind){
              "checkbox"->(raw as? Boolean?:error("boolean")).toString()
              "slider","number"->(raw as? Number?:error("numeric")).toDouble().also{require(it.isFinite()&&abs(it)<=1e12)}.toString()
              else->(raw as? String?:error("string")).also{require(it.length<=300)}
            }
            val options=if(kind=="select"){
              val arr=v.getJSONArray("options");require(arr.length() in 2..12)
              List(arr.length()){i->(arr.get(i) as? String?:error("option")).also{require(it.length in 1..80)}}.also{require(it.distinct().size==it.size&&initial in it)}
            }else emptyList()
            val min=if(kind=="slider")v.number("min") else 0.0
            val max=if(kind=="slider")v.number("max") else 100.0
            val step=if(kind=="slider")v.number("step") else 1.0
            if(kind=="slider"){
              val intervals=(max-min)/step
              require(min<max&&step>0&&intervals in 1.0..200.0&&abs(intervals-round(intervals))<1e-6&&initial.toDouble() in min..max)
              require(abs((initial.toDouble()-min)/step-round((initial.toDouble()-min)/step))<1e-6)
            }
            UiField(key,v.text("label",80),kind,initial,options,min,max,step,v.optBoolean("required",false))
          }
          require(fields.map{it.id}.distinct().size==fields.size)
          AdaptiveBlock.Form(title,fields,b.text("submit",80))
        }
        "plot"->{
          b.keysOnly("type","title","kind","xUnit","yUnit","series")
          val kind=b.text("kind",16);require(kind in setOf("line","scatter","bar"))
          val series=b.items("series",4).map{s->
            s.keysOnly("label","points")
            val points=s.items("points",60).map{p->p.keysOnly("x","y");UiPoint(p.number("x"),p.number("y"))}
            if(kind!="scatter")require(points.zipWithNext().all{(a,c)->a.x<c.x})
            UiSeries(s.text("label",60),points)
          }
          require(series.map{it.label}.distinct().size==series.size)
          AdaptiveBlock.Plot(title,kind,b.text("xUnit",20,true),b.text("yUnit",20,true),series)
        }
        "metrics"->{
          b.keysOnly("type","title","items")
          AdaptiveBlock.Metrics(title,b.items("items",6).map{it.keysOnly("label","value","detail");UiMetric(it.text("label",80),it.text("value",80),it.text("detail",180,true))})
        }
        "gallery"->{
          b.keysOnly("type","title","items")
          val items=b.items("items",8).map{v->
            v.keysOnly("id","kind");val key=v.text("id",36);require(java.util.UUID.fromString(key).toString()==key)
            LocalArtifact(key,CreativeKind.valueOf(v.text("kind",10).uppercase(java.util.Locale.ROOT)))
          }
          require(items.distinct().size==items.size);AdaptiveBlock.Gallery(title,items)
        }
        "links"->{
          b.keysOnly("type","title","items")
          AdaptiveBlock.Links(title,b.items("items",8).map{v->
            v.keysOnly("label","url");val url=v.text("url",2000);require(RichResponse.linksafe(url))
            v.text("label",120) to url
          })
        }
        "layout"->{
          b.keysOnly("type","title","columns","children")
          require(depth==0)
          val cols=b.getInt("columns");require(b.opt("columns") is Number&&b.getDouble("columns")==cols.toDouble()&&cols in 1..2)
          AdaptiveBlock.Layout(title,cols,b.items("children",8).map{block(it,depth+1)})
        }
        else->error("unsupported block")
      }
    }
    return block(o.getJSONObject("body"),0)
  }
  fun normalize(field:UiField,value:String):String?{
    if(value.length>300||'\u0000' in value)return null
    return when(field.kind){
      "text"->value
      "checkbox"->value.takeIf{it=="true"||it=="false"}
      "select"->value.takeIf{it in field.options}
      "number"->value.takeIf{it.isEmpty()||it.replace(',','.').toDoubleOrNull()?.let{n->n.isFinite()&&abs(n)<=1e12}==true}
      "slider"->value.toDoubleOrNull()?.takeIf{it.isFinite()&&it in field.min..field.max}?.let{
        (field.min+round((it-field.min)/field.step)*field.step).coerceIn(field.min,field.max).toString()
      }
      else->null
    }
  }
  fun draft(form:AdaptiveBlock.Form,values:Map<String,String>):String?{
    val fields=form.fields.map{f->
      val value=normalize(f,values[f.id]?:f.initial)?:return null
      if(f.required&&value.isBlank())return null
      f.label+": "+(if(f.kind=="checkbox")if(value=="true")"Có" else "Không" else value)
    }
    return form.submit+"\nBiểu mẫu: "+form.title+"\n"+fields.joinToString("\n")
  }
  fun plain(b:AdaptiveBlock):String=when(b){
    is AdaptiveBlock.Form->b.title+"\n"+b.fields.joinToString("\n"){it.label+": "+it.initial}
    is AdaptiveBlock.Plot->b.title+"\n"+b.series.joinToString("\n"){s->s.label+": "+s.points.joinToString(", "){"("+it.x+", "+it.y+")"}}
    is AdaptiveBlock.Metrics->b.title+"\n"+b.items.joinToString("\n"){it.label+": "+it.value+" "+it.detail}
    is AdaptiveBlock.Gallery->b.title+"\n"+b.items.joinToString("\n"){"[Tệp "+it.kind.label+"]"}
    is AdaptiveBlock.Links->b.title+"\n"+b.items.joinToString("\n"){it.first+": "+it.second}
    is AdaptiveBlock.Layout->b.title+"\n"+b.children.joinToString("\n\n",transform=::plain)
  }
  val instructions="""
    Giao diện tương tác Mimi dùng khối ong-ui JSON có type adaptive, version 1, body là một trong các loại sau:
    {"type":"adaptive","version":1,"body":{"type":"form","title":"Thông tin","submit":"Phân tích lựa chọn của tôi","fields":[{"id":"qty","label":"Số lượng","kind":"slider","initial":5,"min":1,"max":10,"step":1},{"id":"mode","label":"Chế độ","kind":"select","initial":"A","options":["A","B"]},{"id":"extra","label":"Thêm phí","kind":"checkbox","initial":false},{"id":"note","label":"Ghi chú","kind":"text","initial":"","required":false},{"id":"price","label":"Đơn giá","kind":"number","initial":10000}]}}
    {"type":"adaptive","version":1,"body":{"type":"plot","title":"So sánh","kind":"scatter","xUnit":"kg","yUnit":"đ","series":[{"label":"A","points":[{"x":1,"y":10},{"x":2,"y":20}]}]}}
    Plot: line, scatter, bar; tối đa 4 series, 60 điểm/series; line/bar có x tăng dần. Chỉ dùng số liệu thật hoặc giả định ghi rõ.
    {"type":"adaptive","version":1,"body":{"type":"metrics","title":"Tổng quan","items":[{"label":"Tổng","value":"100","detail":"Đơn vị"}]}}
    {"type":"adaptive","version":1,"body":{"type":"layout","title":"Tổng hợp","columns":2,"children":[{"type":"metrics","title":"Chỉ số","items":[{"label":"A","value":"1"}]},{"type":"links","title":"Nguồn","items":[{"label":"Nguồn thật","url":"https://example.com"}]}]}}
    Layout tối đa 8 children, không lồng layout; ưu tiên 1 cột với nội dung dài. Links chỉ dùng URL nguồn thực, mở khi người dùng bấm. Gallery {"type":"gallery","title":"Tệp đã tạo","items":[{"id":"UUID thực của tệp do công cụ trả về","kind":"IMAGE"}]} chỉ khi có ID thật. Không bịa tệp/URL, không dùng script, không tự gửi biểu mẫu hay gọi tool. Nút biểu mẫu chỉ đưa nội dung vào ô chat để người dùng xem lại và gửi.
  """.trimIndent()
}
