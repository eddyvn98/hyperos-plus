package com.hyperosplus.app.agent

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo as Node
import com.hyperosplus.app.assist.ContextPolicy
import com.hyperosplus.app.memory.MemoryPolicy
import java.time.LocalDate
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.delay

internal object ZaloConversationPolicy {
  const val PACKAGE = "com.zing.zalo"
  const val PAGES = 6
  private val spaces=Regex("\\s+")
  fun name(value:String)=Normalizer.normalize(value.trim().replace(spaces," "),Normalizer.Form.NFC).lowercase(Locale.ROOT)
  fun validName(value:String)=value.length in 1..100 && value.any(Char::isLetter) &&
    value.none(Char::isISOControl) && !value.contains('@') && MemoryPolicy.safe(value)
  fun explicitlyNamed(question:String,contact:String):Boolean{
    if(!validName(contact))return false
    return Regex("(?<![\\p{L}\\p{N}])"+Regex.escape(name(contact))+"(?![\\p{L}\\p{N}])")
      .containsMatchIn(name(question))
  }
  data class Line(val content:String,val dateMarker:Boolean)
  data class Filtered(val messages:List<String>,val sawRequestedDate:Boolean,val sawOlderDate:Boolean)
  private val dateFormat=Regex("(?iu)^(?:(?:[01]?\\d|2[0-3]):[0-5]\\d\\s*[,·–-]?\\s*)?(?:thứ\\s+[^,]+,\\s*)?(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?$")
  fun labelledDate(text:String,today:LocalDate):LocalDate?{
    val s=name(text)
    if(Regex("^(?:[0-2]?\\d:[0-5]\\d\\s*[,·–-]?\\s*)?hôm nay$").matches(s))return today
    if(Regex("^(?:[0-2]?\\d:[0-5]\\d\\s*[,·–-]?\\s*)?hôm qua$").matches(s))return today.minusDays(1)
    val m=dateFormat.matchEntire(s)?:return null
    return runCatching{
      val year=m.groupValues[3].toIntOrNull()?:today.year
      val date=LocalDate.of(year,m.groupValues[2].toInt(),m.groupValues[1].toInt())
      if(m.groupValues[3].isEmpty()&&date.isAfter(today))date.minusYears(1) else date
    }.getOrNull()
  }
  fun betweenPages(newestFirst:List<List<Line>>,wanted:LocalDate,today:LocalDate):Filtered{
    var date:LocalDate?=null
    var seen=false
    var older=false
    val messages=linkedSetOf<String>()
    for(line in newestFirst.asReversed().flatten()){
      if(line.dateMarker){
        val marker=labelledDate(line.content,today)
        // An unrecognized divider cannot lend its preceding date to later messages.
        date=marker
        if(marker==wanted)seen=true
        if(marker!=null&&marker.isBefore(wanted))older=true
      }else if(date==wanted && line.content.isNotBlank())messages.add(line.content)
    }
    return Filtered(messages.toList(),seen,older)
  }
}
internal data class ZaloReadTarget(val contact:String,val date:LocalDate)
internal data class ZaloReadResult(val blocks:List<Pair<String,String>>,val status:String)

/** Exact non-mutating navigation in the approved Zalo app; no screenshots, no AI or network in this layer. */
internal class ZaloConversationReader(
  private val service:AccessibilityService, private val allowed:()->Boolean,
  private val internallyClick:(()->Boolean)->Boolean
){
  private val pkg=ZaloConversationPolicy.PACKAGE
  private fun id(n:Node)=n.viewIdResourceName.orEmpty().substringAfterLast('/')
  private fun text(n:Node)=n.text?.toString()?.trim()?.takeIf{it.isNotEmpty()}?:n.contentDescription?.toString().orEmpty().trim()
  private fun snapshot():Node?=if(allowed())service.rootInActiveWindow?.takeIf{it.packageName?.toString()==pkg} else null
  private fun nodes(root:Node):List<Node>{
    val q=ArrayDeque<Node>();q.add(root)
    val found=ArrayList<Node>()
    var visited=0
    while(q.isNotEmpty()){
      if(++visited>650)return emptyList()
      val n=q.removeFirst()
      if(n.packageName?.toString()!=pkg||!n.isVisibleToUser)continue
      if(n.isPassword)return emptyList()
      found.add(n)
      if(q.size+n.childCount>650)return emptyList()
      for(i in 0 until n.childCount)n.getChild(i)?.let(q::add)
    }
    return found
  }
  private fun same(n:Node):Boolean {
    val r=snapshot()?:return false
    return n.refresh()&&n.windowId==r.windowId&&n.packageName?.toString()==pkg&&n.isVisibleToUser&&n.isEnabled
  }
  private fun click(n:Node):Boolean=if(!same(n)||!n.isClickable)false
    else internallyClick{n.performAction(Node.ACTION_CLICK)}
  private fun ancestor(n:Node,ids:Set<String>):Boolean{
    var p:Node?=n
    repeat(7){val parent=p?:return false;if(id(parent) in ids)return true;p=parent.parent}
    return false
  }
  private fun exact(n:Node,contact:String)=ZaloConversationPolicy.name(text(n))==ZaloConversationPolicy.name(contact)
  private fun verifiedTitle(nodes:List<Node>,contact:String)=nodes.filter{id(it) in titleIds}.let{titles->
    titles.isNotEmpty()&&titles.all{exact(it,contact)}
  }

  suspend fun search(target:ZaloReadTarget):ZaloReadResult {
    fun unavailable(message:String)=ZaloReadResult(emptyList(),message)
    var controls=snapshot()?.let(::nodes).orEmpty()
    var input=controls.singleOrNull{it.isEditable&&id(it) in searchInput}
    if(input==null){
      // Only leave another conversation via its known back control; never leave a nonempty draft.
      if(controls.any{id(it) in titleIds} && controls.none{it.isEditable&&text(it).isNotBlank()&&!it.isShowingHintText}){
        val back=controls.singleOrNull{id(it)=="btn_back_conversation"&&it.isClickable}
        if(back!=null&&click(back)){delay(350);controls=snapshot()?.let(::nodes).orEmpty()}
      }
      val open=controls.singleOrNull{it.isClickable&&id(it) in searchEntry}
        ?:return unavailable("Chưa nhận diện được ô tìm kiếm của Zalo; không mở chat nào.")
      if(!click(open))return unavailable("Zalo không mở được tìm kiếm.")
      for(i in 0 until 10){
        delay(200)
        input=snapshot()?.let(::nodes)?.singleOrNull{it.isEditable&&id(it) in searchInput}
        if(input!=null)break
      }
    }
    val field=input?:return unavailable("Không thấy ô tìm tên trong Zalo.")
    if(!same(field))return unavailable("Cửa sổ tìm kiếm đã thay đổi.")
    val set=Bundle().apply{putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,target.contact)}
    if(!field.performAction(Node.ACTION_SET_TEXT,set))return unavailable("Zalo không nhận tên tìm kiếm.")
    // Wait for the asynchronous contact results to settle; never open a partial name or a message hit.
    delay(1250)
    val found=snapshot()?.let(::nodes).orEmpty()
    val contacts=found.filter{id(it) in resultNames&&exact(it,target.contact)&&ancestor(it,contactList)}
    if(contacts.size!=1)return unavailable(if(contacts.isEmpty())"Chưa tìm thấy liên hệ khớp chính xác; cần tên hiển thị đầy đủ." else "Có nhiều liên hệ trùng tên; cần bạn chọn đúng người.")
    val name=contacts.single()
    var row:Node?=name
    var clicked=false
    repeat(4){
      val candidate=row?:return@repeat
      if(!clicked&&id(candidate) !in contactList&&candidate.isClickable){clicked=click(candidate);row=null}
      else if(id(candidate) in contactList)row=null
      else row=candidate.parent
    }
    if(!clicked)return unavailable("Không xác nhận được nút mở liên hệ trong Zalo.")
    var opened=false
    for(i in 0 until 12){delay(230);if(verifiedTitle(snapshot()?.let(::nodes).orEmpty(),target.contact)){opened=true;break}}
    if(!opened)return unavailable("Tên trên đầu cuộc trò chuyện không khớp; không đọc nội dung.")
    val today=LocalDate.now()
    val pages=mutableListOf<List<ZaloConversationPolicy.Line>>()
    var reachedEnd=false
    while(pages.size<ZaloConversationPolicy.PAGES){
      val root=snapshot()?:return unavailable("Đã rời Zalo; chưa gửi nội dung.")
      if(!verifiedTitle(nodes(root),target.contact))return unavailable("Hội thoại đã thay đổi; chưa gửi nội dung.")
      val list=nodes(root).filter{it.isScrollable&&id(it) in messageLists}.singleOrNull()
        ?:return unavailable("Không xác minh được vùng tin nhắn của đúng hội thoại.")
      val ordered=nodes(list).mapNotNull{n->
        val key=id(n)
        val date=key in dateIds
        if(!date&&(n.isEditable||!ancestor(n,messageBubbles)))return@mapNotNull null
        val value=text(n)
        if(value.isBlank()||value.length>1500||ContextPolicy.sensitive(value)||!MemoryPolicy.safe(value))return@mapNotNull null
        val bounds=android.graphics.Rect();n.getBoundsInScreen(bounds)
        Triple(bounds.top,bounds.left,ZaloConversationPolicy.Line(value,date))
      }.sortedWith(compareBy<Triple<Int,Int,ZaloConversationPolicy.Line>>{it.first}.thenBy{it.second})
        .map{it.third}.distinct()
      if(ordered.isEmpty()||pages.lastOrNull()==ordered)break
      pages.add(ordered)
      val preview=ZaloConversationPolicy.betweenPages(pages,target.date,today)
      if(preview.sawOlderDate){reachedEnd=true;break}
      if(!same(list))return unavailable("Vùng tin nhắn đã đổi; chưa gửi nội dung.")
      if(list.actionList.none{it.id==Node.ACTION_SCROLL_BACKWARD}||!list.performAction(Node.ACTION_SCROLL_BACKWARD)){
        reachedEnd=true;break
      }
      delay(650)
    }
    val evidence=ZaloConversationPolicy.betweenPages(pages,target.date,today)
    if(!evidence.sawRequestedDate||evidence.messages.isEmpty())
      return unavailable("Không xác minh được tin nhắn thuộc ngày ${target.date}; chưa gửi nội dung.")
    val result=evidence.messages.joinToString("\n").take(AppReadPolicy.MAX_TEXT)
    val complete=reachedEnd&&result.length<AppReadPolicy.MAX_TEXT
    return ZaloReadResult(listOf(("Zalo · ${target.contact} · ${target.date}"+if(complete)"" else " · chỉ phần đọc được") to result),
      if(complete)"Đã thu tin trong ngày yêu cầu. Kiểm tra trước khi gửi AI." else "Chỉ thu phần đọc được trong giới hạn; kiểm tra trước khi gửi AI.")
  }
  private companion object{
    val titleIds=setOf("chatnav_name","chattitle_name")
    val searchEntry=setOf("global_search_btn","global_search_edt","action_bar_search_btn","btn_search_global")
    val searchInput=setOf("searchEditTxt","global_search_edt")
    val resultNames=setOf("nameTxt","tv_suggest_contact_name")
    val contactList=setOf("contentList","ll_search_friend")
    val messageLists=setOf("chatline_list","chatlinelist","chatlist")
    val dateIds=setOf("chatline_timestamp","chatline_offline_timestamp","chatline_timestamp_row")
    val messageBubbles=setOf("layoutMessageBody","chatline_left_message","chatline_right_message","chatline_offline_message")
  }
}
