package com.hyperosplus.app.agent

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import com.hyperosplus.app.R
import com.hyperosplus.app.ai.AssistantActivity
import com.hyperosplus.app.ai.Reminders
import com.hyperosplus.app.assist.ContextPolicy
import com.hyperosplus.app.memory.MemoryPolicy
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID

internal data class AppReadTask(
  val id:String=UUID.randomUUID().toString(),val owner:String,val instruction:String,val packages:List<String>,
  val collected:List<Pair<String,String>> = emptyList(),val next:Int=0,
  val phase:String="paused",val status:String="Chưa chạy",val page:Int=0,val zaloTarget:ZaloReadTarget?=null
)
internal object AppReadSession {
  val state=MutableStateFlow<AppReadTask?>(null)
}

/** Explicit foreground-only read authority. Scroll only after user authorizes multi-page reading. */
internal class AppReadController(private val service:AccessibilityService,private val scope:CoroutineScope,
  private val allowed:()->Boolean){
  private var job:Job?=null
  private var generation=0L
  private var target:String?=null
  private var observed=false
  private var internalClickUntil=0L
  private fun nm()=service.getSystemService(NotificationManager::class.java)
  fun start(owner:String,instruction:String,packages:List<String>,zaloTarget:ZaloReadTarget?=null):Boolean{
    if(AppReadSession.state.value!=null||job!=null||AgentSession.running.value||!allowed()||!Reminders.allowed(service)||
      packages.isEmpty()||packages.size>AppReadPolicy.MAX_APPS||packages.any{!AppReadPolicy.permitted(it)}||
      zaloTarget!=null&&packages!=listOf(ZaloConversationPolicy.PACKAGE))return false
    AppReadSession.state.value=AppReadTask(owner=owner,instruction=instruction.take(1500),packages=packages.distinct(),zaloTarget=zaloTarget)
    return resume()
  }
  fun resume():Boolean{
    val task=AppReadSession.state.value ?: return false
    if(job!=null||AgentSession.running.value||task.phase!="paused"||!allowed()||!Reminders.allowed(service))return false
    val ticket=++generation
    val initial=task.copy(phase="running",status="Đang mở ứng dụng…")
    AppReadSession.state.value=initial;AgentSession.running.value=true
    if(!notify(initial,true)){pause("Không có thông báo điều khiển.");return false}
    val started=scope.launch(start=CoroutineStart.LAZY){
      var current=initial
      try {
        while(current.next<current.packages.size){
          ensureActive()
          if(ticket!=generation)return@launch
          if(!allowed()){pause("Không còn quyền điều khiển.");return@launch}
          if(observed&&service.rootInActiveWindow?.packageName?.toString()!=target){pause("Bạn đã chuyển ứng dụng.");return@launch}
          val pkg=current.packages[current.next]
          val name=AppReadPolicy.apps.getValue(pkg)
          target=pkg;observed=false
          current=current.copy(status="Đang đọc "+name)
          AppReadSession.state.value=current
          if(!notify(current,true)){pause("Mất thông báo điều khiển.");return@launch}
          if(service.rootInActiveWindow?.packageName?.toString()!=pkg){
            val launch=service.packageManager.getLaunchIntentForPackage(pkg)
            if(launch==null){
              current=current.copy(collected=current.collected+(name to "Ứng dụng chưa cài hoặc không mở được."),next=current.next+1)
              AppReadSession.state.value=current;continue
            }
            try{service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
            catch(_:RuntimeException){pause("Android không cho mở "+name+".");return@launch}
          }
          var ready=false
          for(attempt in 0 until 12){
            delay(250)
            if(ticket!=generation)return@launch
            if(!allowed()){pause("Không còn quyền điều khiển.");return@launch}
            if(service.rootInActiveWindow?.packageName?.toString()==pkg){ready=true;observed=true;delay(500);break}
          }
          if(!ready||service.rootInActiveWindow?.packageName?.toString()!=pkg){
            pause("Không xác minh được cửa sổ "+name+".");return@launch
          }
          val named=current.zaloTarget
          if(named!=null&&pkg==ZaloConversationPolicy.PACKAGE){
            val result=ZaloConversationReader(service,{
              ticket==generation&&allowed()&&service.rootInActiveWindow?.packageName?.toString()==pkg
            }){ doClick ->
              internalClickUntil=android.os.SystemClock.elapsedRealtime()+450L
              doClick()
            }.search(named)
            if(ticket!=generation)return@launch
            if(result.blocks.isEmpty()){pause(result.status);return@launch}
            current=current.copy(collected=result.blocks,next=current.next+1,page=0,status=result.status)
            AppReadSession.state.value=current
            continue
          }
          // Observe -> collect -> scroll -> observe again; never click or submit.
          val maxPages=AppReadPolicy.pages(current.instruction)
          val seen=current.collected.filter{it.first.startsWith(name+" · màn hình ")}.map{it.second}.toMutableSet()
          var priorText:String?=null
          var attempts=0
          while(current.page<maxPages&&attempts++<maxPages*2){
            ensureActive()
            if(ticket!=generation)return@launch
            if(!allowed()||service.rootInActiveWindow?.packageName?.toString()!=pkg){pause("Đã mất cửa sổ "+name+".");return@launch}
            val frame=snapshot(pkg)
            if(frame==null){pause("Màn hình "+name+" không an toàn hoặc không đọc được. Hãy mở đúng nội dung rồi tiếp tục.");return@launch}
            if(frame.text==priorText)break
            priorText=frame.text
            if(seen.add(frame.text)){
              current=current.copy(collected=current.collected+((if(maxPages==1)name else name+" · màn hình "+(current.page+1)) to frame.text),page=current.page+1,status="Đã đọc "+name+" · "+(current.page+1)+"/"+maxPages)
              AppReadSession.state.value=current
              if(!notify(current,true)){pause("Mất thông báo điều khiển.");return@launch}
            }
            if(current.page>=maxPages||maxPages==1)break
            // Revalidate the exact window and semantic scroll container before acting.
            if(!allowed()||service.rootInActiveWindow?.windowId!=frame.window){pause("Cửa sổ đã thay đổi.");return@launch}
            val scroller=frame.scroller?:break
            if(!scroller.refresh()||scroller.windowId!=frame.window||scroller.packageName?.toString()!=pkg||!scroller.isVisibleToUser||!scroller.isEnabled)break
            if(!scroller.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))break
            delay(850)
            // Resume after pause never assumes the old node is still valid.
          }
          current=current.copy(next=current.next+1,page=0)
          AppReadSession.state.value=current
          delay(500)
        }
        if(ticket==generation){
          if(observed&&service.rootInActiveWindow?.packageName?.toString()!=target){pause("Bạn đã chuyển ứng dụng.");return@launch}
          val done=current.copy(phase="review",status=if(current.zaloTarget!=null)current.status else "Đã thu nội dung hiển thị. Xem lại trước khi gửi AI.")
          AppReadSession.state.value=done;AgentSession.running.value=false;job=null
          val alerted=com.hyperosplus.app.ai.TaskNotifications.post(service,done.id,com.hyperosplus.app.ai.TaskNotifications.Kind.APP_READ,
            com.hyperosplus.app.ai.TaskNotifications.chatIntent(service,done.owner))
          if(alerted)nm().cancel(NOTIFICATION) else notify(done,false)
          // Do not steal the foreground. The notification opens the exact owner conversation.
        }
      }catch(e:CancellationException){throw e}
      catch(_:Exception){if(ticket==generation)pause("Không đọc được ứng dụng.")}
      finally{if(ticket==generation){job=null;AgentSession.running.value=false;target=null;observed=false}}
    }
    job=started;started.start();return true
  }
  fun windowChanged(){
    if(job?.isActive!=true||!observed)return
    val root=service.rootInActiveWindow?.packageName?.toString() ?: return
    if(root!=target)pause("Đã nhường màn hình khi bạn chuyển ứng dụng.")
  }
  fun userInteraction(){
    if(job?.isActive==true&&observed&&android.os.SystemClock.elapsedRealtime()>internalClickUntil)pause("Đã tạm dừng khi bạn thao tác trên ứng dụng.")
  }
  fun pause(reason:String){
    val task=AppReadSession.state.value ?: return
    if(task.phase!="running")return
    generation++;job?.cancel();job=null;target=null;observed=false
    AgentSession.running.value=false
    val paused=task.copy(phase="paused",status=reason)
    AppReadSession.state.value=paused;notify(paused,false)
  }
  fun cancel(){
    if(job!=null){generation++;job?.cancel();job=null;AgentSession.running.value=false}
    target=null;observed=false
    AppReadSession.state.value=null;nm().cancel(NOTIFICATION)
  }
  private data class ReadFrame(val text:String,val window:Int,val scroller:AccessibilityNodeInfo?)
  private fun snapshot(pkg:String):ReadFrame?{
    if(!allowed())return null
    val root=service.rootInActiveWindow ?: return null
    if(root.packageName?.toString()!=pkg)return null
    val queue=ArrayDeque<AccessibilityNodeInfo>();queue.add(root)
    val lines=linkedSetOf<String>();var count=0;var length=0;var truncated=false
    val scrollables=mutableListOf<AccessibilityNodeInfo>()
    while(queue.isNotEmpty()){
      if(++count>500)return null
      val node=queue.removeFirst()
      if(node.packageName?.toString()!=pkg||node.isPassword)return null
      if(node.isVisibleToUser){
        if(node.isEnabled&&node.isScrollable&&!node.isEditable&&node.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD})scrollables.add(node)
        val resource=node.viewIdResourceName.orEmpty()
        if(ContextPolicy.sensitive(resource)||Regex("(?i)(password|sign_in|payment|purchase|verification)").containsMatchIn(resource))return null
        val values=listOf(node.text?.toString().orEmpty(),node.contentDescription?.toString().orEmpty())
        for(raw in values){
          val text=raw.trim()
          if(text.isBlank())continue
          if(ContextPolicy.sensitive(text)||!MemoryPolicy.safe(text))return null
          if(!node.isEditable){
            if(text in lines)continue
            val remaining=AppReadPolicy.MAX_TEXT-length-1
            if(remaining<=0){truncated=true;continue}
            val slice=text.take(remaining)
            if(slice.length<text.length)truncated=true
            if(lines.add(slice))length+=slice.length+1
          }
        }
      }
      if(node.childCount>500||count+queue.size+node.childCount>500)return null
      for(i in 0 until node.childCount)node.getChild(i)?.let(queue::add)
    }
    val result=lines.joinToString("\n").ifBlank{return null}
    return ReadFrame(result+(if(truncated)"\n[… Nội dung màn hình còn dài hơn phần đã thu; chưa đọc toàn bộ …]" else ""),root.windowId,scrollables.singleOrNull())
  }
  private fun notify(task:AppReadTask,running:Boolean):Boolean=try{
    if(!Reminders.allowed(service))false else{
      nm().createNotificationChannel(NotificationChannel(CHANNEL,"Agent · Điều khiển app",NotificationManager.IMPORTANCE_LOW))
      if(nm().getNotificationChannel(CHANNEL)?.importance==NotificationManager.IMPORTANCE_NONE)false else{
        val open=PendingIntent.getActivity(service,211,com.hyperosplus.app.ai.TaskNotifications.chatIntent(service,task.owner)
          .setData(Uri.parse("hyperos-ai://read-open/"+task.id)),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val pause=PendingIntent.getBroadcast(service,212,Intent(service,AgentStopReceiver::class.java)
          .setData(Uri.parse("hyperos-ai://read-pause/"+task.id)),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val cancel=PendingIntent.getBroadcast(service,213,Intent(service,AgentStopReceiver::class.java)
          .setData(Uri.parse("hyperos-ai://read-cancel/"+task.id)),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm().notify(NOTIFICATION,NotificationCompat.Builder(service,CHANNEL).setSmallIcon(R.drawable.ic_quick_tools)
          .setContentTitle("HyperOS AI · Đọc ứng dụng").setContentText(task.status).setOnlyAlertOnce(true)
          .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setOngoing(running).setContentIntent(open)
          .addAction(0,"Mở chat",open).apply{if(running)addAction(0,"Tạm dừng",pause)}.addAction(0,"Hủy",cancel).build())
        true
      }
    }
  }catch(_:RuntimeException){false}
  private companion object{const val CHANNEL="app_read_tasks";const val NOTIFICATION=211}
}
