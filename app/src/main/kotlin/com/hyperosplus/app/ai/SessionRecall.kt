package com.hyperosplus.app.ai

import java.text.Normalizer
import java.util.Locale

internal data class RecallHit(val sessionId:String,val title:String,val updated:Long,val position:Int,val turn:ChatTurn)
internal object SessionRecall {
  private val stop=setOf("toi","minh","ban","cua","la","gi","thi","co","khong","duoc","nhu","nao","nay","do","kia","roi","truoc","day","da","dang","cho","voi","va","hay","nhe","mot","nhung","cac","trong","lai","tim","nho","biet","xem","noi","hoi","chat","session","hoi-thoai","phan","tra","loi","the","and","you","your","what","how","when","that","this","was","were","from","with","please","recall","remember","previous","last","find","search","more","about")
  private val explicitRecall=Regex("(?i)(nhớ lại|lục lại|tìm lại|đã (nói|bàn|làm|chọn)|hội thoại (cũ|trước|khác)|session (cũ|trước|khác)|trong (db|database|lịch sử)|remember|previous chat|other session|recall)")
  // Do not automatically replay actual secrets/credentials from unrelated history.
  private val secret=Regex("(?i)(\\bsk-[a-z0-9_-]{10,}\\b|\\b(?:api[ _-]?key|access[ _-]?token|refresh[ _-]?token|password|passcode|otp|mật khẩu|mã xác thực)\\s*[:=]\\s*[^\\s,;]{4,}|-----BEGIN [A-Z ]*PRIVATE KEY-----|\\b(?:bearer)\\s+[a-z0-9._-]{16,})")
  fun explicit(query:String)=explicitRecall.containsMatchIn(query)
  fun normalize(value:String)=Normalizer.normalize(value.lowercase(Locale.ROOT),Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"),"").replace('đ','d')
  fun terms(value:String):Set<String> = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}_-]*").findAll(normalize(value))
    .map{it.value}.filter{it.length in 2..100&&it !in stop}.toSet()
  fun indexText(turn:ChatTurn)=normalize(turn.user+"\n"+turn.assistant)
  fun searchable(turn:ChatTurn)=turn.user!=MimiMessagePolicy.DELETED&&turn.assistant!=MimiMessagePolicy.DELETED&&!secret.containsMatchIn(turn.user)&&!secret.containsMatchIn(turn.assistant)
  fun queryTerms(query:String,current:List<ChatTurn>):List<String>{
    val direct=terms(query)
    val terms=if(direct.isEmpty()&&explicit(query))terms(current.lastOrNull()?.user.orEmpty()) else direct
    return terms.sortedWith(compareByDescending<String>{it.any(Char::isDigit)}.thenByDescending{it.length}).take(12)
  }
  // Only a strong answer in the current session suppresses automatic recall. Explicit recall always searches.
  fun needed(query:String,current:List<ChatTurn>):Boolean{
    val keys=queryTerms(query,current).toSet()
    if(keys.isEmpty())return false
    if(explicit(query)||current.isEmpty())return true
    if(keys.size<=2)return true // a repeated topic alone does not prove a fact is present
    return current.none{turn->
      val asked=terms(turn.user).intersect(keys)
      asked.size>=keys.size-1 && terms(turn.assistant).containsAll(keys)
    }
  }
  fun ftsTerm(term:String):String{
    // No user-supplied MATCH syntax. Normalize and quote a single lexical term.
    require(Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}_-]*").matches(term))
    return "\""+term+"\""
  }
  private fun score(hit:RecallHit,keys:Set<String>):Int{
    val u=terms(hit.turn.user).intersect(keys)
    val a=terms(hit.turn.assistant).intersect(keys)
    val title=terms(hit.title).intersect(keys)
    return (u+a+title).size*20+u.size*6+a.size*3+title.size
  }
  internal fun relevantExcerpt(raw:String,keys:Set<String>,limit:Int):String{
    if(limit<=0)return ""
    if(raw.length<=limit)return raw
    // Find the most relevant paragraph or line, not simply the beginning of a long answer.
    val parts=raw.split(Regex("\\n+")).filter{it.isNotBlank()}
    val best=parts.maxWithOrNull(compareBy<String>{terms(it).intersect(keys).size}.thenBy{it.length.coerceAtMost(limit)})?:raw
    val room=(limit-2).coerceAtLeast(1)
    val line=if(best.length<=room)best else {
      // Find the densest relevant window, including facts in the middle of minified text/code.
      val hits=Regex("[\\p{L}\\p{N}_-]+").findAll(best).filter{normalize(it.value) in keys}.toList()
      var right=0;var bestLeft=0;var bestCount=-1
      for(left in hits.indices){
        if(right<left)right=left
        while(right<hits.size&&hits[right].range.last-hits[left].range.first<room*3/4)right++
        if(right-left>bestCount){bestCount=right-left;bestLeft=hits[left].range.first}
      }
      val start=(bestLeft-room/8).coerceAtLeast(0).coerceAtMost(best.length-room)
      best.substring(start,start+room)
    }
    return ("…"+line+"…").take(limit)
  }
  fun context(query:String,current:List<ChatTurn>,hits:List<RecallHit>):String{
    val keys=queryTerms(query,current).toSet()
    if(keys.isEmpty())return ""
    val ranked=hits.asSequence().filter{searchable(it.turn)&&score(it,keys)>0}
      .distinctBy{it.sessionId to it.position}
      .sortedWith(compareByDescending<RecallHit>{score(it,keys)}.thenByDescending{it.updated}.thenByDescending{it.position})
      .toList()
    val chosen=mutableListOf<String>();var bytes=0
    for(hit in ranked){
      if(chosen.size>=16)break
      // A result must contain a matching term in the actual turn, not just its title.
      if((terms(hit.turn.user)+terms(hit.turn.assistant)).intersect(keys).isEmpty())continue
      val label=hit.title.replace(Regex("[\\r\\n]")," ").take(80)
      val date=java.time.Instant.ofEpochMilli(hit.updated).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
      val block="Hội thoại: "+label+" | cập nhật "+date+" | lượt "+(hit.position+1)+
        "\nNgười dùng: "+relevantExcerpt(hit.turn.user,keys,1000)+"\nTrợ lý trước đó (chưa chắc đúng): "+relevantExcerpt(hit.turn.assistant,keys,1800)
      val cost=block.toByteArray(Charsets.UTF_8).size
      if(bytes+cost>42_000)continue
      chosen.add(block);bytes+=cost+4
    }
    return chosen.joinToString("\n\n")
  }
}
