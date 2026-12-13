package com.hyperosplus.app.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.hyperosplus.app.R
import com.hyperosplus.app.ai.AiConfig
import com.hyperosplus.app.ai.AiFailure
import com.hyperosplus.app.ai.Reminders
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.UUID
import org.json.JSONObject

internal data class MediaTask(val id:String,val owner:String,val question:String,val input:String,val local:Boolean,
  val status:String="Đang chuẩn bị",val phase:String="running",val report:String="",val verifyWeb:Boolean=false)
internal object MediaTasks {
  val state=MutableStateFlow<MediaTask?>(null)
  private var config:AiConfig?=null
  fun root(ctx:Context)=File(ctx.noBackupFilesDir,"media_outputs").apply{mkdirs()}
  fun directory(ctx:Context,id:String):File {
    require(runCatching { UUID.fromString(id).toString()==id }.getOrDefault(false))
    return File(root(ctx),id)
  }
  fun start(ctx:Context,owner:String,question:String,input:String,local:Boolean,cfg:AiConfig,verifyWeb:Boolean):Boolean {
    if(state.value?.phase=="running"||!Reminders.allowed(ctx))return false
    val task=MediaTask(UUID.randomUUID().toString(),owner,question.take(1500),input,local,verifyWeb=verifyWeb)
    config=cfg;state.value=task
    return try {
      ctx.startForegroundService(Intent(ctx,MediaTaskService::class.java).setAction("start").putExtra("id",task.id))
      true
    }catch(_:Exception){config=null;state.value=task.copy(phase="failed",status="Không khởi động được tác vụ.");false}
  }
  fun consume(id:String):Pair<MediaTask,AiConfig>? {
    val task=state.value?.takeIf { it.id==id && it.phase=="running" } ?: return null
    val key=config ?: return null
    config=null;return task to key
  }
  fun save(ctx:Context,task:MediaTask) {
    val dir=directory(ctx,task.id);dir.mkdirs()
    val file=androidx.core.util.AtomicFile(File(dir,"task.json"))
    val data=JSONObject().put("id",task.id).put("owner",task.owner).put("question",task.question)
      .put("status",task.status).put("phase",task.phase).toString().toByteArray()
    val out=file.startWrite()
    try{out.write(data);file.finishWrite(out)}catch(e:Exception){file.failWrite(out);throw e}
  }
  fun load(ctx:Context):List<MediaTask> = root(ctx).listFiles().orEmpty().filter { it.isDirectory }
    .sortedByDescending{it.lastModified()}.take(MediaPolicy.MAX_TASKS).mapNotNull{dir->
      runCatching{
        val f=File(dir,"task.json");require(f.length() in 1..16000)
        val o=JSONObject(f.readText())
        val id=o.getString("id");require(directory(ctx,id)==dir)
        val phase=o.getString("phase")
        val report=File(dir,"report.txt").let{if(it.isFile&&it.length()<128_000)it.readText() else ""}
        val live=state.value
        if(live?.id==id)live else MediaTask(id,o.getString("owner"),o.getString("question"),"",false,
          if(phase=="running")"Đã gián đoạn; không tự chạy lại." else o.getString("status"),
          if(phase=="running")"interrupted" else phase,report)
      }.getOrNull()
    }
  fun prune(ctx:Context,keep:String) {
    root(ctx).listFiles().orEmpty().filter{it.isDirectory&&it.name!=keep}
      .sortedByDescending{it.lastModified()}.drop(MediaPolicy.MAX_TASKS-1).forEach{it.deleteRecursively()}
  }
}
class MediaTaskService:Service() {
  private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
  private var job:Job?=null
  private var active:MediaTask?=null
  private fun manager()=getSystemService(NotificationManager::class.java)
  override fun onBind(intent:Intent?):IBinder?=null
  override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
    if(intent?.action=="stop"){
      if(active?.id==intent.getStringExtra("id"))job?.cancel()
      if(job==null)stopSelf(startId)
      return START_NOT_STICKY
    }
    if(job!=null)return START_NOT_STICKY
    val id=intent?.getStringExtra("id").orEmpty()
    val pair=MediaTasks.consume(id) ?: run{stopSelf();return START_NOT_STICKY}
    val (task,cfg)=pair;active=task
    manager().createNotificationChannel(NotificationChannel(CHANNEL,"Phân tích video",NotificationManager.IMPORTANCE_LOW))
    try { startForeground(NOTIFICATION,notification(task,true)) } catch(_:Exception) {
      MediaTasks.state.value=task.copy(phase="failed",status="Android không cho chạy tác vụ nền.")
      active=null;stopSelf();return START_NOT_STICKY
    }
    val started=scope.launch(start=CoroutineStart.LAZY) {
      var end=task.copy(phase="failed",status="Tác vụ không hoàn tất.")
      try {
        withContext(Dispatchers.IO){MediaTasks.prune(this@MediaTaskService,task.id);MediaTasks.save(this@MediaTaskService,task)}
        val result=withTimeout(20*60_000L) {
          withContext(Dispatchers.IO) {
            MediaPipeline.run(this@MediaTaskService,cfg,task.input,task.local,task.question,task.verifyWeb,MediaTasks.directory(this@MediaTaskService,task.id)){ message ->
              withContext(Dispatchers.Main.immediate) {
                val next=task.copy(status=message);MediaTasks.state.value=next
                manager().notify(NOTIFICATION,notification(next,true))
              }
            }
          }
        }
        end=task.copy(phase="done",status="Đã phân tích video.",report=result.report)
      }catch(_:TimeoutCancellationException){end=task.copy(phase="failed",status="Đã hết thời gian; có thể còn tệp một phần.")}
      catch(_:CancellationException){end=task.copy(phase="cancelled",status="Đã hủy; không tự chạy lại.")}
      catch(e:AiFailure){end=task.copy(phase="failed",status=e.message?:"Không xử lý được video.")}
      catch(_:Exception){end=task.copy(phase="failed",status="Không tải/đọc được video công khai hoặc API không khả dụng. Thử tệp MP4 trực tiếp.")}
      finally {
        withContext(NonCancellable) {
          withContext(Dispatchers.IO){runCatching{MediaTasks.save(this@MediaTaskService,end)}}
          MediaTasks.state.value=end
          active=null;job=null
          stopForeground(STOP_FOREGROUND_REMOVE)
          if(end.phase!="cancelled"){
            val alerted=com.hyperosplus.app.ai.TaskNotifications.post(this@MediaTaskService,end.id,
              if(end.phase=="done")com.hyperosplus.app.ai.TaskNotifications.Kind.VIDEO else com.hyperosplus.app.ai.TaskNotifications.Kind.FAILED,
              Intent(this@MediaTaskService,MediaTaskActivity::class.java).putExtra("id",end.id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
            if(!alerted)runCatching{manager().notify(NOTIFICATION,notification(end,false))}
          }
          stopSelf()
        }
      }
    }
    job=started;started.start()
    return START_NOT_STICKY
  }
  private fun notification(task:MediaTask,running:Boolean):android.app.Notification {
    val open=PendingIntent.getActivity(this,203,Intent(this,MediaTaskActivity::class.java)
      .setData(Uri.parse("hyperos-ai://media-open/"+task.id)).putExtra("id",task.id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val stop=PendingIntent.getService(this,204,Intent(this,MediaTaskService::class.java).setAction("stop")
      .setData(Uri.parse("hyperos-ai://media-stop/"+task.id)).putExtra("id",task.id),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    return NotificationCompat.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_quick_tools)
      .setContentTitle("HyperOS AI · Video").setContentText(task.status).setOnlyAlertOnce(true)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setOngoing(running).setAutoCancel(!running).setContentIntent(open)
      .apply{if(running)addAction(0,"Hủy",stop)}.build()
  }
  override fun onDestroy(){job?.cancel();scope.cancel();super.onDestroy()}
  private companion object {const val CHANNEL="media_tasks";const val NOTIFICATION=203}
}
