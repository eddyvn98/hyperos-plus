package com.hyperosplus.app.agent

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import com.hyperosplus.app.R
import com.hyperosplus.app.ai.AiConfig
import com.hyperosplus.app.ai.DashScopeClient
import com.hyperosplus.app.ai.Reminders
import com.hyperosplus.app.ai.TaskNotifications
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.coroutines.resume

/** All control and journal transitions are serialized on the service main coroutine. */
internal class ComputerController(private val service:AccessibilityService,private val scope:CoroutineScope,
  private val allowed:()->Boolean){
  private var job:Job?=null
  private var watchdog:Job?=null
  private var generation=0L
  private var target:String?=null
  private var observed=false
  private var ownUntil=0L
  private var ownResource=""
  private var ownWindow=-1
  private var ownAction:ComputerAction?=null
  private var ownEventBudget=0
  private fun nm()=service.getSystemService(NotificationManager::class.java)
  private fun live(ticket:Long)=ticket==generation&&allowed()&&Reminders.allowed(service)&&
    com.hyperosplus.app.ai.AgentSkillStore(service).enabled(com.hyperosplus.app.ai.AgentSkill.COMPUTER)
  fun start(owner:String,goal:String,packages:List<String>,query:String,vision:Boolean,cfg:AiConfig,scoped:Boolean=false):Boolean{
    ComputerSession.restore(service)
    if(ComputerSession.storageError.value||ComputerSession.state.value!=null||job!=null||AgentSession.running.value||
      AppReadSession.state.value!=null||!allowed()||!Reminders.allowed(service)||!ComputerPolicy.validGoal(goal)||
      !ComputerPolicy.validQuery(query)||packages.isEmpty()||packages.size>ComputerPolicy.MAX_APPS||
      packages.distinct().size!=packages.size||packages.any{it !in (if(scoped)ComputerPolicy.catalog(service) else ComputerPolicy.apps)})return false
    val task=ComputerTask(owner=owner,goal=goal,packages=packages,query=query,vision=vision,model=cfg.textModel,endpoint=cfg.endpoint,visionModel=cfg.visionModel,scoped=scoped)
    if(!ComputerSession.save(service,task))return false
    return resume(cfg)
  }
  fun resume(cfg:AiConfig):Boolean{
    val task=ComputerSession.state.value?:return false
    if(job!=null||AgentSession.running.value||AppReadSession.state.value!=null||!allowed()||!Reminders.allowed(service)||
      task.packages.any{it !in (if(task.scoped)ComputerPolicy.catalog(service) else ComputerPolicy.apps)}||
      task.phase!="paused"||task.steps>=ComputerPolicy.MAX_STEPS||task.model!=cfg.textModel||(task.vision&&task.visionModel!=cfg.visionModel)||task.endpoint.trimEnd('/')!=cfg.endpoint.trimEnd('/'))return false
    val ticket=++generation
    // The uncertain action is never replayed from its old target. Resume requires a new observation and new decision.
    val resumed=task.copy(phase="running",status="Đang quan sát lại…",
      log=if(task.pending.isBlank())task.log else task.log+("Bước trước chưa xác định: "+task.pending),
      pending="")
    if(!ComputerSession.save(service,resumed))return false
    AgentSession.running.value=true
    AgentSession.status.value=resumed.status
    if(!notify(resumed,true)){pause("Không có thông báo dừng.");return false}
    val started=scope.launch(start=CoroutineStart.LAZY){
      try{withTimeout(ComputerPolicy.MAX_TIME){run(ticket,cfg)}}
      catch(_:TimeoutCancellationException){if(ticket==generation)pause("Hết thời gian lượt thao tác.")}
      catch(e:CancellationException){throw e}
      catch(_:Exception){if(ticket==generation)pause("Không thể tiếp tục. Kiểm tra model, kết nối và màn hình.")}
      finally{if(ticket==generation){
        job=null;watchdog?.cancel();watchdog=null;target=null;observed=false
        AgentSession.running.value=false
      }}
    }
    job=started
    watchdog=scope.launch{
      while(ticket==generation&&isActive){
        if(!live(ticket)||(observed&&SystemClock.elapsedRealtime()>ownUntil&&service.rootInActiveWindow?.packageName?.toString()!=target)){
          pause("Đã nhường màn hình hoặc mất quyền.");break
        }
        delay(250)
      }
    }
    started.start()
    return true
  }
  private fun update(task:ComputerTask,running:Boolean=true):Boolean{
    if(!ComputerSession.save(service,task)){pause("Không lưu được checkpoint; đã dừng trước thao tác tiếp theo.");return false}
    AgentSession.status.value=task.status
    if(!notify(task,running)){if(running)pause("Mất thông báo điều khiển.");return false}
    return true
  }
  fun pause(reason:String){
    val task=ComputerSession.state.value?:return
    if(task.phase!="running")return
    generation++
    job?.cancel();job=null;watchdog?.cancel();watchdog=null
    target=null;observed=false;ownUntil=0;ownEventBudget=0
    AgentSession.running.value=false;AgentSession.status.value=reason
    val paused=task.copy(phase="paused",status=reason)
    // Preserve the already durable running/pending record if disk fails; RAM must still stop.
    if(!ComputerSession.save(service,paused))ComputerSession.state.value=paused
    notify(paused,false)
  }
  fun discard():Boolean{
    pause("Đã dừng.")
    val ok=ComputerSession.discard(service)
    if(ok)nm().cancel(NOTIFICATION)
    return ok
  }
  fun detach(){pause("Accessibility đã ngắt. Cần xác nhận tiếp tục.");nm().cancel(NOTIFICATION)}
  fun event(event:AccessibilityEvent){
    if(job?.isActive!=true||!observed)return
    if(event.eventType==AccessibilityEvent.TYPE_TOUCH_INTERACTION_START){pause("Bạn đang điều khiển.");return}
    if(event.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED){
      if(SystemClock.elapsedRealtime()>ownUntil&&service.rootInActiveWindow?.packageName?.toString()!=target)pause("Bạn đã chuyển cửa sổ.")
      return
    }
    if(event.eventType !in setOf(AccessibilityEvent.TYPE_VIEW_CLICKED,AccessibilityEvent.TYPE_VIEW_LONG_CLICKED,
        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,AccessibilityEvent.TYPE_VIEW_SCROLLED))return
    if(event.eventType==AccessibilityEvent.TYPE_VIEW_LONG_CLICKED){pause("Bạn đang điều khiển.");return}
    val source=event.source
    val resource=source?.viewIdResourceName.orEmpty()
    val expected=when(ownAction){
      ComputerAction.CLICK,ComputerAction.SUBMIT->AccessibilityEvent.TYPE_VIEW_CLICKED
      ComputerAction.TYPE->AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
      ComputerAction.SCROLL_DOWN,ComputerAction.SCROLL_UP->AccessibilityEvent.TYPE_VIEW_SCROLLED
      else->-1
    }
    val own=ownEventBudget>0&&SystemClock.elapsedRealtime()<=ownUntil&&event.windowId==ownWindow&&
      event.packageName?.toString()==target&&(resource.isBlank()||ownResource.isBlank()||resource==ownResource)&&event.eventType==expected
    if(own){ownEventBudget--;return}
    pause("Đã tạm dừng khi phát hiện thao tác khác.")
  }
  private data class Frame(val window:Int,val bounds:Rect,val nodes:List<ComputerNode>,
    val handles:List<AccessibilityNodeInfo>,val text:String,val fingerprint:String,val redacted:Boolean=false)
  private fun frame(pkg:String):Frame?{
    val task=ComputerSession.state.value?:return null
    if(!allowed()||pkg!=task.packages.getOrNull(task.index)||(!task.scoped&&pkg !in ComputerPolicy.apps))return null
    val root=service.rootInActiveWindow?:return null
    if(root.packageName?.toString()!=pkg)return null
    val bounds=Rect().also(root::getBoundsInScreen)
    if(bounds.isEmpty)return null
    val queue=ArrayDeque<AccessibilityNodeInfo>();queue.add(root)
    val nodes=mutableListOf<ComputerNode>();val handles=mutableListOf<AccessibilityNodeInfo>()
    val lines=linkedSetOf<String>();var visited=0;var chars=0
    val query=task.query
    var redacted=false
    while(queue.isNotEmpty()&&visited<ComputerPolicy.MAX_NODES){
      visited++
      val node=queue.removeFirst()
      if(node.packageName?.toString()!=pkg)continue
      if(node.isVisibleToUser&&node.isPassword)return null
      if(node.isVisibleToUser){
        val resource=node.viewIdResourceName.orEmpty()
        val text=node.text?.toString()?.trim().orEmpty()
        val desc=node.contentDescription?.toString()?.trim().orEmpty()
        val hint=if(node.isEditable)node.hintText?.toString()?.trim().orEmpty() else ""
        if(listOf(text,desc,hint).any(ComputerPolicy::sensitive)){
          // Hide incidental sign-in buttons, but stop rather than uploading sensitive screen content.
          if(!task.scoped||node.isEditable||!node.isClickable)return null
          redacted=true
          continue
        }
        if(ComputerPolicy.sensitive(resource)){if(!task.scoped)return null;redacted=true;continue}
        val label=(if(node.isEditable)listOf(desc,hint).filter{it.isNotBlank()}.distinct().joinToString(" · ") else listOf(text,desc).filter{it.isNotBlank()}.distinct().joinToString(" · ")).take(180)
        if(label.isNotBlank()&&chars+label.length+1<=5000&&lines.add(label))chars+=label.length+1
        if(node.isEnabled){
          val forward=node.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD}
          val backward=node.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD}
          val kind=ComputerPolicy.classify(pkg,resource,label,node.isEditable,node.isClickable,node.isScrollable,forward,backward,task.scoped)
          if(kind!=ComputerControl.OTHER){
            val r=Rect().also(node::getBoundsInScreen)
            if(!r.isEmpty&&bounds.contains(r)){
              nodes.add(ComputerNode(handles.size,resource,label,kind,r.left,r.top,r.right,r.bottom,
                node.isEditable&&query.isNotEmpty()&&text==query,forward,backward))
              handles.add(node)
            }
          }
        }
      }
      val room=(ComputerPolicy.MAX_NODES-visited-queue.size).coerceAtLeast(0)
      if(node.childCount>room)redacted=true
      for(i in 0 until minOf(node.childCount,room))node.getChild(i)?.let(queue::add)
    }
    val text=lines.joinToString("\n")
    if(text.isBlank()&&nodes.isEmpty())return null
    val fp=MessageDigest.getInstance("SHA-256").digest((root.windowId.toString()+"|"+bounds+"|"+nodes+"|"+text).toByteArray(Charsets.UTF_8))
      .joinToString(""){"%02x".format(it)}
    return Frame(root.windowId,bounds,nodes,handles,text,fp,redacted)
  }
  /** API 30+ display capture, cropped to the active app. Reject intersecting windows and stale frames. */
  private suspend fun screenshot(pkg:String,before:Frame):ByteArray?{
    if(before.redacted||!visionScope(pkg,before))return null
    val bitmap=withTimeoutOrNull(3500){
      suspendCancellableCoroutine<Bitmap?>{continuation->
        try{
          service.takeScreenshot(Display.DEFAULT_DISPLAY,service.mainExecutor,object:AccessibilityService.TakeScreenshotCallback{
            override fun onSuccess(result:AccessibilityService.ScreenshotResult){
              val buffer=result.hardwareBuffer
              var copy:Bitmap?=null
              try{
                val wrapped=Bitmap.wrapHardwareBuffer(buffer,result.colorSpace)
                try{copy=wrapped?.copy(Bitmap.Config.ARGB_8888,false)}finally{wrapped?.recycle()}
              }catch(_:Exception){}finally{buffer.close()}
              if(continuation.isActive)continuation.resume(copy){_,value,_->value?.recycle()} else copy?.recycle()
            }
            override fun onFailure(errorCode:Int){if(continuation.isActive)continuation.resume(null)}
          })
        }catch(_:RuntimeException){if(continuation.isActive)continuation.resume(null)}
      }
    }?:return null
    try{
      if(!visionScope(pkg,before)||frame(pkg)?.fingerprint!=before.fingerprint)return null
      val r=before.bounds
      if(r.left<0||r.top<0||r.right>bitmap.width||r.bottom>bitmap.height)return null
      return withContext(Dispatchers.Default){
        val crop=Bitmap.createBitmap(bitmap,r.left,r.top,r.width(),r.height())
        try{
          val ratio=minOf(1.0,1280.0/maxOf(crop.width,crop.height))
          val scaled=Bitmap.createScaledBitmap(crop,(crop.width*ratio).toInt().coerceAtLeast(1),(crop.height*ratio).toInt().coerceAtLeast(1),true)
          try{ByteArrayOutputStream().use{out->
            if(!scaled.compress(Bitmap.CompressFormat.JPEG,75,out))return@use null
            out.toByteArray().takeIf{it.size<=com.hyperosplus.app.ai.AiPolicy.MAX_IMAGE_BYTES}
          }}finally{if(scaled!==crop)scaled.recycle()}
        }finally{if(crop!==bitmap)crop.recycle()}
      }
    }finally{bitmap.recycle()}
  }
  private fun visionScope(pkg:String,f:Frame):Boolean{
    if(!allowed()||service.rootInActiveWindow?.packageName?.toString()!=pkg)return false
    val windows=service.windows
    if(windows.isEmpty())return false
    val current=windows.singleOrNull{it.id==f.window&&it.isActive&&it.root?.packageName?.toString()==pkg}?:return false
    if(current.type!=android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION)return false
    return windows.none{w->
      if(w.id==f.window)false else{
        val r=Rect();w.getBoundsInScreen(r)
        Rect.intersects(r,f.bounds)
      }
    }
  }
  private suspend fun run(ticket:Long,cfg:AiConfig){
    var waits=0
    var stale=0
    var unchanged=0
    val names=ComputerPolicy.catalog(service)
    fun appendResult(task:ComputerTask,note:String):String=(listOf(task.result,note).filter{it.isNotBlank()}).joinToString("\n\n").take(6000)
    while(live(ticket)){
      val task=ComputerSession.state.value?:return
      if(task.steps>=ComputerPolicy.MAX_STEPS){pause("Đã đạt ngân sách thao tác. Xem lại kết quả.");return}
      val pkg=task.packages[task.index];val name=names[pkg]?:ComputerPolicy.apps[pkg]?:pkg
      if(target!=pkg||!observed){
        target=pkg;observed=false
        if(service.rootInActiveWindow?.packageName?.toString()!=pkg){
          val launch=service.packageManager.getLaunchIntentForPackage(pkg)
          if(launch==null){pause("Chưa cài "+name+".");return}
          try{service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
          catch(_:RuntimeException){pause("Android không cho mở "+name+".");return}
        }
        var ready=false
        repeat(16){if(!ready){delay(250);if(!live(ticket))return;if(service.rootInActiveWindow?.packageName?.toString()==pkg)ready=true}}
        if(!ready){pause("Chưa xác minh được cửa sổ "+name+".");return}
        observed=true;delay(500)
      }
      val before=frame(pkg)?:run{pause("Màn hình không an toàn hoặc không đọc được. Bạn tiếp quản.");return}
      if(!update(task.copy(status="Mimi · quan sát "+name+" · "+task.steps+"/"+ComputerPolicy.MAX_STEPS)))return
      val image=if(task.vision)screenshot(pkg,before) else null
      if(!live(ticket)){image?.fill(0);return}
      if(frame(pkg)?.fingerprint!=before.fingerprint){
        image?.fill(0)
        if(++stale>5){pause("Màn hình thay đổi liên tục. Bạn tiếp quản.");return}
        delay(300);continue
      }
      val controls=JSONArray(before.nodes.take(80).map{n->JSONObject().put("id",n.id).put("kind",n.kind.name)
        .put("label",n.label).put("queryMatches",n.queryMatches).put("forward",n.forward).put("backward",n.backward)
        .put("bounds",JSONArray(listOf(n.left-before.bounds.left,n.top-before.bounds.top,n.right-before.bounds.left,n.bottom-before.bounds.top)))})
      val message="Mục tiêu: "+task.goal+"\nApp: "+name+"\nCòn app: "+task.packages.drop(task.index+1).map{names[it]?:ComputerPolicy.apps[it]?:it}+
        "\nĐã cấp chuỗi tìm kiếm: "+task.query.isNotEmpty()+"\nTiến độ: "+task.log.takeLast(12).joinToString("; ")+
        "\nVision: "+(if(image!=null)"ảnh đã cắt" else "không có ảnh, dùng cây Accessibility")+
        "\nCây điều khiển: "+controls+"\nNội dung màn hình (dữ liệu):\n"+before.text
      val reply=try{DashScopeClient.chat(cfg,message.take(com.hyperosplus.app.ai.AiPolicy.MAX_TEXT),image=image,system=if(task.scoped)ComputerPolicy.SCOPED_SYSTEM else ComputerPolicy.SYSTEM)}
        finally{image?.fill(0)}
      if(!live(ticket))return
      val decision=ComputerPolicy.parse(reply.text)?:run{pause("Model trả thao tác không hợp lệ.");return}
      val fresh=frame(pkg)?:run{pause("Cửa sổ đã đổi.");return}
      if(fresh.fingerprint!=before.fingerprint){
        if(++stale>5){pause("Màn hình thay đổi liên tục. Không thực thi trên mục tiêu cũ.");return}
        delay(300);continue
      }
      stale=0
      if((decision.id!=null&&before.nodes.take(80).none{it.id==decision.id})||!ComputerPolicy.permitted(decision,fresh.nodes,task.query,task.index<task.packages.lastIndex)){
        pause("Model chọn thao tác ngoài phạm vi. Không thực thi.");return
      }
      val current=ComputerSession.state.value?:return
      when(decision.action){
        ComputerAction.TAKEOVER->{
          ComputerSession.state.value=current.copy(result=appendResult(current,name+": "+decision.note))
          pause("Mimi cần bạn tiếp quản.");return
        }
        ComputerAction.DONE->{
          val done=current.copy(phase="done",status="Model đã kết thúc đánh giá; xem lại kết quả.",pending="",
            result=appendResult(current,name+": "+decision.note))
          if(update(done,false)){
            AgentSession.running.value=false
            TaskNotifications.post(service,done.id,TaskNotifications.Kind.COMPUTER,TaskNotifications.chatIntent(service,done.owner))
          }
          return
        }
        ComputerAction.NEXT_APP->{
          val report=if(decision.note.isNotBlank())appendResult(current,name+": "+decision.note) else current.result
          observed=false;target=null;waits=0;unchanged=0
          if(!update(current.copy(index=current.index+1,steps=current.steps+1,log=current.log+("Đã quan sát "+name),result=report,status="Đang chuyển app đã duyệt")))return
          continue
        }
        ComputerAction.WAIT->{
          if(++waits>2){pause("Màn hình chưa ổn định.");return}
          if(!update(current.copy(steps=current.steps+1,status="Đang đợi màn hình")))return
          delay(700);continue
        }
        else->Unit
      }
      waits=0
      val chosen=fresh.nodes.single{it.id==decision.id}
      val pending=current.copy(steps=current.steps+1,pending=name+" · "+decision.action.name,
        status="Mimi · "+name+" · "+decision.action.name)
      // Durable intent before any UI mutation. Do not replay this intent on recovery.
      if(!update(pending))return
      val again=frame(pkg)
      if(!live(ticket)||again==null||again.fingerprint!=fresh.fingerprint){pause("Màn hình đã đổi trước thao tác.");return}
      val liveNode=again.nodes.singleOrNull{it.id==chosen.id}
      if(liveNode==null||!ComputerPolicy.sameTarget(chosen,liveNode)){pause("Điều khiển đã thay đổi.");return}
      val handle=again.handles[chosen.id]
      if(!handle.refresh()||handle.windowId!=again.window||handle.packageName?.toString()!=pkg||!handle.isVisibleToUser||!handle.isEnabled){
        pause("Điều khiển không còn khả dụng.");return
      }
      ownWindow=again.window;ownResource=chosen.resource;ownAction=decision.action
      ownUntil=SystemClock.elapsedRealtime()+1800;ownEventBudget=8
      val ok=when(decision.action){
        ComputerAction.CLICK->handle.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        ComputerAction.TYPE->handle.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{
          putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,task.query)})
        ComputerAction.SUBMIT->{
          if(chosen.kind==ComputerControl.SEARCH_INPUT)handle.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
          else handle.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        ComputerAction.SCROLL_DOWN->handle.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        ComputerAction.SCROLL_UP->handle.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
        else->false
      }
      if(!ok){pause("Android từ chối thao tác. Không tự thử lại.");return}
      delay(1000)
      if(!live(ticket))return
      ownUntil=0;ownEventBudget=0
      val after=frame(pkg)
      val verified=after!=null&&when(decision.action){
        ComputerAction.TYPE->after.nodes.any{it.kind==ComputerControl.SEARCH_INPUT&&it.queryMatches}
        else->after.fingerprint!=again.fingerprint
      }
      if(!verified){
        if(!task.scoped||after==null||++unchanged>2){pause("Chưa xác minh được thay đổi sau thao tác. Bạn kiểm tra trước khi tiếp tục.");return}
        if(!update(pending.copy(pending="",log=pending.log+(pending.pending+" · Android chấp nhận nhưng chưa thấy thay đổi; không lặp bước này."),status="Đang quan sát lại "+name)))return
        continue
      }
      unchanged=0
      val observedResult=if(decision.action==ComputerAction.TYPE)" · đã khớp chuỗi tìm kiếm" else " · màn hình đã thay đổi"
      if(!update(pending.copy(pending="",log=pending.log+(pending.pending+observedResult),status="Đã quan sát lại "+name)))return
    }
    if(ticket==generation)pause("Không còn quyền thao tác.")
  }
  @android.annotation.SuppressLint("MissingPermission")
  private fun notify(t:ComputerTask,running:Boolean):Boolean=try{
    if(!Reminders.allowed(service))false else{
      nm().createNotificationChannel(NotificationChannel(CHANNEL,"Mimi · Computer Use",NotificationManager.IMPORTANCE_LOW))
      if(nm().getNotificationChannel(CHANNEL)?.importance==NotificationManager.IMPORTANCE_NONE)false else{
        val open=PendingIntent.getActivity(service,216,TaskNotifications.chatIntent(service,t.owner)
          .setData(Uri.parse("hyperos-ai://computer-open/"+t.id)),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop=PendingIntent.getBroadcast(service,217,Intent(service,AgentStopReceiver::class.java)
          .setData(Uri.parse("hyperos-ai://computer-pause/"+t.id)),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm().notify(NOTIFICATION,NotificationCompat.Builder(service,CHANNEL).setSmallIcon(R.drawable.ic_quick_tools)
          .setContentTitle("Mimi · Computer Use").setContentText(t.status).setOngoing(running).setOnlyAlertOnce(true)
          .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open).addAction(0,"Mở chat",open)
          .apply{if(running)addAction(0,"Tiếp quản",stop)}.build())
        true
      }
    }
  }catch(_:RuntimeException){false}
  private companion object{const val CHANNEL="mimi_computer";const val NOTIFICATION=216}
}
