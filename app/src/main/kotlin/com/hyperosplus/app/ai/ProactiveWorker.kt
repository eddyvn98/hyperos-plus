package com.hyperosplus.app.ai

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import java.util.concurrent.TimeUnit

/** WorkManager owns scheduled work; no Activity, foreground service launch or boot receiver required. */
class ProactiveWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters){
  override suspend fun doWork():Result=withContext(Dispatchers.IO+ProviderLane(true)){
    ProactiveStore(applicationContext).use{store->
      try{
        flushAlerts(store)
        // Limit work per wake, not the number of schedules or lifetime of the agent.
        for(slot in 0 until 3){
          currentCoroutineContext().ensureActive()
          val rule=store.claim(System.currentTimeMillis())?:break
          try{
            val result=withTimeout(140_000L){
              if(!store.current(rule.id,rule.runId))throw CancellationException("Schedule revoked")
              execute(rule,store)
            }
            store.finish(rule.id,rule.runId,System.currentTimeMillis(),result)
          }catch(e:TimeoutCancellationException){
            store.finish(rule.id,rule.runId,System.currentTimeMillis(),null,"Hết thời gian xử lý; không tự gọi lại.")
          }catch(e:CancellationException){
            withContext(NonCancellable+Dispatchers.IO){
              runCatching{store.finish(rule.id,rule.runId,System.currentTimeMillis(),null,"Đã gián đoạn. Kiểm tra trước khi tiếp tục; API có thể đã tính phí.")}
            }
            throw e
          }catch(e:Exception){
            store.finish(rule.id,rule.runId,System.currentTimeMillis(),null,if(e is AiFailure)e.message.orEmpty().take(300) else "Tác vụ không hoàn tất. Không tự gọi lại.")
          }
          flushAlerts(store)
        }
        flushAlerts(store)
        Result.success()
      }catch(e:CancellationException){throw e}
      catch(_:Exception){Result.retry()} // Claim is durable; a retry cannot replay a RUNNING/UNCERTAIN occurrence.
    }
  }
  private suspend fun flushAlerts(store:ProactiveStore){
    store.list().filter{it.pendingAlert.isNotEmpty()}.forEach{r->
      val report=r.reports.firstOrNull{it.runId==r.pendingAlert}?:return@forEach
      val timeline=AgentWebHistoryStore(applicationContext)
      try{timeline.appendSystemReport("proactive:"+r.id+":"+report.runId,r.title,report.text.ifBlank{"Tác vụ chưa có nội dung."},report.at)}finally{timeline.close()}
      val kind=if(report.ok)TaskNotifications.Kind.PROACTIVE else TaskNotifications.Kind.PROACTIVE_FAILED
      if(TaskNotifications.post(applicationContext,"proactive:"+r.id+":"+report.runId,kind,TaskNotifications.proactiveIntent(applicationContext)))
        store.clearAlert(r.id,report.runId)
    }
  }
  private suspend fun execute(r:ProactiveRule,store:ProactiveStore):ProactiveOutcome{
    if(r.kind!=ProactiveKind.AI_REPORT&&!applicationContext.getSharedPreferences("agent_web_prefs",Context.MODE_PRIVATE).getBoolean("web_research",false))
      throw AiFailure("Nghiên cứu web đã tắt. Tác vụ tạm dừng; bật web và duyệt tiếp tục.")
    if(!r.kind.needsAi){
      val host=checkNotNull(PublicPageBrowser.validated(r.url)).host
      val page=PublicPageBrowser.read(BrowserQuery(r.url,""),host)
      return ProactivePolicy.page(r,page)
    }
    val bound=CredentialVault(applicationContext).loadBound()
      ?:throw AiFailure("Không còn API key đã lưu. Tác vụ đã dừng; tạo lịch mới sau khi lưu cấu hình.")
    if(bound.first!=r.binding||bound.second.textModel!=r.model)
      throw AiFailure("Cấu hình AI đã thay đổi. Tạo lịch mới để duyệt lại model và chi phí.")
    if(!store.current(r.id,r.runId))throw CancellationException("Schedule revoked")
    val cfg=bound.second
    return when(r.kind){
      ProactiveKind.AI_REPORT->{
        val answer=DashScopeClient.chat(cfg,r.prompt,system="Bạn là Mimi thực hiện báo cáo đã được lên lịch. Chỉ dùng yêu cầu được duyệt, không đọc lịch sử/bộ nhớ, không dùng công cụ ngoài, không tuyên bố đã kiểm tra thông tin hiện tại nếu chưa có nguồn. Trả lời bằng tiếng Việt.")
        if(answer.text.isBlank())throw AiFailure("Model không trả nội dung.")
        ProactiveOutcome(answer.text.take(ProactivePolicy.MAX_REPORT),true,tokens=answer.tokens)
      }
      ProactiveKind.WEB_REPORT->{
        if(!applicationContext.getSharedPreferences("agent_web_prefs",Context.MODE_PRIVATE).getBoolean("web_research",false))
          throw AiFailure("Nghiên cứu web đã tắt. Duyệt lại trước khi tiếp tục.")
        val out=StringBuilder();var verified=false;var urls=emptyList<String>();var tokens:Int?=null
        WebResearch.stream(cfg,r.prompt).collect{u->when(u){
          is WebUpdate.Text->if(out.length<ProactivePolicy.MAX_REPORT-2000)out.append(u.value.take(ProactivePolicy.MAX_REPORT-2000-out.length))else Unit
          is WebUpdate.Finished->{verified=u.searched||u.extracted;urls=u.sources;tokens=u.tokens}
          is WebUpdate.Status->Unit
        }}
        if(!verified||out.isBlank())throw AiFailure("Không có sự kiện web đã hoàn thành; không báo như kết quả tra cứu.")
        val report=out.toString()+SourcePresentation.fence(urls)
        ProactiveOutcome(report.take(ProactivePolicy.MAX_REPORT),true,tokens=tokens)
      }
      else->error("Unsupported schedule")
    }
  }
  companion object{
    private const val PERIODIC="mimi-proactive-periodic"
    private const val KICK="mimi-proactive-kick"
    private fun constraints()=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    internal fun schedule(ctx:Context){
      val request=PeriodicWorkRequestBuilder<ProactiveWorker>(15,TimeUnit.MINUTES).setConstraints(constraints()).build()
      WorkManager.getInstance(ctx.applicationContext).enqueueUniquePeriodicWork(PERIODIC,ExistingPeriodicWorkPolicy.KEEP,request)
    }
    internal fun kick(ctx:Context,delayMinutes:Long=0){
      schedule(ctx)
      val request=OneTimeWorkRequestBuilder<ProactiveWorker>().setConstraints(constraints())
        .setInitialDelay(delayMinutes.coerceAtLeast(0),TimeUnit.MINUTES).build()
      WorkManager.getInstance(ctx.applicationContext).enqueueUniqueWork(KICK,ExistingWorkPolicy.KEEP,request)
    }
  }
}
