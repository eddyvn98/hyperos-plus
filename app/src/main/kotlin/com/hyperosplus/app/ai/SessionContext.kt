package com.hyperosplus.app.ai

import java.text.Normalizer
import java.util.Locale

internal data class SessionDigest(val through:Int=0,val text:String="")
/** Raw turns are immutable history. Only successful response completion may advance the digest.
 * Estimates use UTF-8 bytes / 3, plus message overhead; not API billing/tokenizer counts.
 */
internal object SessionContext {
  const val COMPACT_AT=400_000L
  internal const val KEEP_RECENT=80_000L
  data class Selection(val recent:List<ChatTurn>,val archive:String)
  private fun weight(s:String)=s.toByteArray(Charsets.UTF_8).size+24
  private fun weight(t:ChatTurn)=weight(t.user)+weight(t.assistant)
  fun estimate(s:String):Long=(weight(s).toLong()+2)/3
  fun estimate(t:ChatTurn):Long=estimate(t.user)+estimate(t.assistant)
  private fun words(s:String):Set<String> = Regex("[\\p{L}\\p{N}_-]{3,}").findAll(
    Normalizer.normalize(s.lowercase(Locale.ROOT),Normalizer.Form.NFD).replace(Regex("\\p{M}+"),"").replace('đ','d'))
    .map{it.value}.filterNot{it in setOf("cua","cho","the","and","nay","voi","nhung","trong","that","what","this","please","hay","nhu","tiep")}.toSet()
  private fun excerpt(s:String,budget:Int):String{
    if(weight(s)<=budget)return s
    if(budget<100)return ""
    var hi=s.length;var lo=0
    while(lo<hi){val mid=(lo+hi+1)/2;if(weight(s.take(mid/2)+"\n[…rút gọn…]\n"+s.takeLast(mid-mid/2))<=budget)lo=mid else hi=mid-1}
    return if(lo==0)"" else s.take(lo/2)+"\n[…rút gọn…]\n"+s.takeLast(lo-lo/2)
  }
  fun afterCompleted(history:List<ChatTurn>,old:SessionDigest):SessionDigest {
    val prior=old.takeIf{it.through in 0..history.size}?:SessionDigest()
    if(estimate(prior.text)+history.drop(prior.through).sumOf{estimate(it)}<COMPACT_AT)return prior
    var recent=0L;var boundary=history.size
    for(i in history.indices.reversed()){
      val cost=estimate(history[i])
      if(recent+cost>KEEP_RECENT&&boundary<history.size)break
      recent+=cost;boundary=i
    }
    if(boundary<=prior.through)return prior
    // Extractive chronological digest, including the first goal and sampled later decisions.
    // Full originals remain queryable even when a detail is not sampled.
    val start=prior.through
    val count=boundary-start
    val step=((count+79)/80).coerceAtLeast(1)
    val decision=Regex("(?i)(đã quyết định|chốt|yêu cầu|không được|ưu tiên|giữ nguyên|đã chọn|quy định|must|decided|requirement|do not)")
    val important=(start until boundary).filter{decision.containsMatchIn(history[it].user)}.takeLast(40)
    val picks=((start until boundary step step).toList()+important+listOf(start,boundary-1)).distinct().sorted()
    val summary=buildString{
      if(prior.text.isNotBlank())append(excerpt(prior.text,8000)).append("\n")
      for(i in picks){
        val t=history[i]
        append("Lượt ").append(i+1).append(": ").append(excerpt(t.user,170)).append("\n")
        append(excerpt(t.assistant,300)).append("\n")
      }
    }
    return SessionDigest(boundary,excerpt(summary,48_000))
  }
  fun prepare(history:List<ChatTurn>,prompt:String,system:String,hasImage:Boolean,digest:SessionDigest=SessionDigest(),budgetBytes:Int=if(hasImage)48_000 else 100_000):Selection{
    if(history.isEmpty())return Selection(emptyList(),"")
    // Per-request budget, separate from the 400k persistent compaction threshold.
    val budget=(budgetBytes-weight(prompt)-weight(system)).coerceAtLeast(0)
    if(budget==0)return Selection(emptyList(),"")
    // Stop counting as soon as the request budget is exceeded; avoid encoding every old turn on each reply.
    var total=0L
    for(i in history.indices.reversed()){total+=weight(history[i]);if(total>budget-256L)break}
    if(total<=budget-256L)return Selection(history,"")
    val recentBudget=budget*3/4
    val selected=mutableListOf<ChatTurn>();var used=0;var boundary=history.size
    for(i in history.indices.reversed()){
      val turn=history[i];val cost=weight(turn)
      if(used+cost>recentBudget){
        if(selected.isEmpty()&&recentBudget>512){
          val part=ChatTurn(excerpt(turn.user,recentBudget/3),excerpt(turn.assistant,recentBudget*2/3-100),turn.webQuery)
          if(part.user.isNotBlank()&&part.assistant.isNotBlank()){selected.add(part);used+=weight(part);boundary=i}
        }
        break
      }
      selected.add(turn);used+=cost;boundary=i
    }
    var left=(budget-used-256).coerceAtLeast(0)
    if(boundary==0||left<256)return Selection(selected.asReversed(),"")
    val digestText=if(digest.through in 1..boundary)excerpt(digest.text,minOf(left/3,12_000)) else ""
    left-=weight(digestText)
    val queryWords=words(prompt+" "+history.lastOrNull()?.user.orEmpty().take(1500))
    val ranked=(0 until boundary).map{i->
      val t=history[i]
      val score=(words(t.user).intersect(queryWords).size*4+words(t.assistant).intersect(queryWords).size)*10
      i to score
    }.sortedWith(compareByDescending<Pair<Int,Int>>{it.second}.thenByDescending{it.first})
    val chosen=mutableListOf<Pair<Int,String>>()
    for(index in (listOf(0)+ranked.map{it.first}).distinct()){
      if(left<350)break
      val t=history[index];val slice=minOf(left-64,if(index==0)3000 else 6000)
      val q=SessionRecall.relevantExcerpt(t.user,queryWords,slice/3)
      val a=SessionRecall.relevantExcerpt(t.assistant,queryWords,slice*2/3-80)
      val block="Lượt ${index+1}\nHỏi: "+excerpt(q,slice/3)+"\nĐáp: "+excerpt(a,slice*2/3-80)
      val cost=weight(block)
      if(cost<=left){chosen.add(index to block);left-=cost}
    }
    return Selection(selected.asReversed(),listOf(digestText,chosen.sortedBy{it.first}.joinToString("\n\n"){it.second}).filter{it.isNotBlank()}.joinToString("\n\n"))
  }
  fun publicFollowUp(user:String,history:List<ChatTurn>):String{
    val follow=Regex("(?i)(tiếp|vừa rồi|cái đó|cái này|so sánh|thêm|continue|previous|that|those)")
    if(!follow.containsMatchIn(user))return user
    val previous=history.lastOrNull{it.webQuery.isNotBlank()}?.webQuery.orEmpty()
    if(previous.isBlank())return user
    val combined="Chủ đề web trước: "+previous.take(2500)+"\nYêu cầu mới: "+user
    return if(WebResearchPolicy.allowed(combined))combined else user
  }
}
