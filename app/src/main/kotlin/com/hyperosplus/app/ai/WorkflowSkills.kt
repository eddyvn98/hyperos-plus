package com.hyperosplus.app.ai

import org.json.JSONArray

/**
 * Learned recipes are declarative research plans, never executable instructions.
 * Learn only from completed research with actual web-use events and source URLs.
 * Prior results, credentials and page content are not stored in the recipe.
 */
internal data class ResearchRecipe(val id:String,val owner:String,val question:String,val queries:List<String>,val updated:Long)

internal object WorkflowSkills {
  private val timeSensitive=Regex("(?i)(hôm nay|ngày mai|hôm qua|mới nhất|hiện tại|tuần này|tháng này|năm nay|today|tomorrow|latest|current|this week|this month|\\b20\\d{2}\\b)")
  fun learn(job:ResearchJob):ResearchRecipe?{
    if(job.stage!="complete"||job.report.isBlank()||job.queries.size !in 2..4||
      job.queries.size!=job.findings.size||job.findings.any{!it.searched||it.sources.isEmpty()}||
      job.findings.flatMap{it.sources}.distinct().size<2||!WebResearchPolicy.allowed(job.question)||
      job.queries.any{!WebResearchPolicy.allowed(it)||it.length>1200})return null
    return ResearchRecipe(job.id,job.owner,job.question,job.queries,job.updated)
  }
  fun key(question:String)=SessionRecall.normalize(question).trim().replace(Regex("\\s+")," ")
  /** Exact stable task only; otherwise use a prior plan as a planning hint, not a tool call. */
  fun reusable(recipe:ResearchRecipe,question:String):Boolean=
    key(recipe.question)==key(question)&&!timeSensitive.containsMatchIn(question)&&
      recipe.queries.all{!timeSensitive.containsMatchIn(it)&&WebResearchPolicy.allowed(it)}
  fun related(recipe:ResearchRecipe,question:String):Boolean{
    val generic=setOf("nghien","cuu","sau","deep","research","dive","chuyen","toan","dien","hom","nay","moi","nhat")
    val left=SessionRecall.terms(recipe.question)-generic
    val right=SessionRecall.terms(question)-generic
    return left.size>=2&&right.size>=2&&left.intersect(right).size>=2&&
      left.intersect(right).size.toDouble()/maxOf(left.size,right.size)>=0.75
  }
  fun encode(queries:List<String>)=JSONArray(queries).toString()
  fun decode(raw:String):List<String>{
    val a=JSONArray(raw);require(a.length() in 2..4)
    return (0 until a.length()).map{a.getString(it).also{q->require(q.length<=1200&&WebResearchPolicy.allowed(q))}}
  }
}
