package com.hyperosplus.app.ai

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.pow

internal data class CalcInput(val id:String,val label:String,val value:Double,val unit:String)
internal sealed interface CalcExpr{
  data class Constant(val value:Double):CalcExpr
  data class Variable(val id:String):CalcExpr
  data class Binary(val op:String,val left:CalcExpr,val right:CalcExpr):CalcExpr
}
/** Data-only expression tree. No script, executable code, device action or network. */
internal object LocalCalculator{
  private val ops=setOf("+","-","*","/","pow","min","max")
  fun parse(o:JSONObject):RichBlock.Calculator{
    val title=o.getString("title").trim();require(title.length in 1..120)
    val fields=o.getJSONArray("inputs");require(fields.length() in 1..8)
    val inputs=(0 until fields.length()).map{i->
      val x=fields.getJSONObject(i);val id=x.getString("id");val label=x.getString("label").trim()
      val value=(x.get("value") as? Number)?.toDouble()?:error("numeric value")
      require(id.matches(Regex("[A-Za-z][A-Za-z0-9_]{0,31}"))&&label.length in 1..80&&value.isFinite()&&kotlin.math.abs(value)<=1e15)
      CalcInput(id,label,value,x.optString("unit").take(20))
    }
    val names=inputs.map{it.id}.toSet();require(names.size==inputs.size)
    var nodes=0
    fun parseExpr(raw:Any?,depth:Int):CalcExpr{
      require(depth<=12&&++nodes<=80)
      return when(raw){
        is Number->CalcExpr.Constant(raw.toDouble().also{require(it.isFinite()&&kotlin.math.abs(it)<=1e15)})
        is String->CalcExpr.Variable(raw.also{require(it in names)})
        is JSONArray->{
          require(raw.length()==3);val op=raw.getString(0);require(op in ops)
          CalcExpr.Binary(op,parseExpr(raw.get(1),depth+1),parseExpr(raw.get(2),depth+1))
        }
        else->error("expression")
      }
    }
    val expression=parseExpr(o.get("expression"),0)
    return RichBlock.Calculator(title,inputs,expression,o.optString("unit").take(20))
  }
  fun evaluate(e:CalcExpr,values:Map<String,Double>):Double?{
    fun eval(x:CalcExpr):Double=when(x){
      is CalcExpr.Constant->x.value
      is CalcExpr.Variable->values[x.id]?:Double.NaN
      is CalcExpr.Binary->{
        val a=eval(x.left);val b=eval(x.right)
        if(!a.isFinite()||!b.isFinite())Double.NaN else when(x.op){
          "+"->a+b;"-"->a-b;"*"->a*b;"/"->if(b==0.0)Double.NaN else a/b
          "pow"->a.pow(b);"min"->minOf(a,b);"max"->maxOf(a,b);else->Double.NaN
        }
      }
    }
    return eval(e).takeIf{it.isFinite()}
  }
  fun formula(e:CalcExpr,labels:Map<String,String>):String=when(e){
    is CalcExpr.Constant->e.value.toString().removeSuffix(".0")
    is CalcExpr.Variable->labels[e.id]?:e.id
    is CalcExpr.Binary->{
      val a=formula(e.left,labels);val b=formula(e.right,labels)
      when(e.op){
        "min","max"->e.op+"("+a+", "+b+")"
        else->"("+a+" "+when(e.op){"*"->"×";"/"->"÷";"pow"->"^";else->e.op}+" "+b+")"
      }
    }
  }
  fun initial(b:RichBlock.Calculator)=evaluate(b.expression,b.inputs.associate{it.id to it.value})
  fun plain(b:RichBlock.Calculator)=b.title+"\n"+b.inputs.joinToString("\n"){it.label+": "+it.value+" "+it.unit}+
    "\nCông thức: "+formula(b.expression,b.inputs.associate{it.id to it.label})+
    "\nKết quả theo giá trị mặc định: "+(initial(b)?.toString()?:"Không xác định")+" "+b.unit
}
