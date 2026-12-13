package com.hyperosplus.app.ai

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/** Durable watchdog, not a second executor. Unknown paid requests must not be replayed. */
class TaskRecoveryWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters){
  override suspend fun doWork():Result{
    val db=AgentWebHistoryStore(applicationContext)
    return try{
      val rows=withContext(Dispatchers.IO){db.taskJournal()}
      for(row in rows.filter{!it.notified}){
        val active=withContext(Dispatchers.Main){AgentBackground.runs.containsKey(row.owner)||AgentBackground.unsaved.containsKey(row.owner)}
        if(active)continue
        if(TaskNotifications.post(applicationContext,"recovery:"+row.id,TaskNotifications.Kind.RECOVERY,TaskNotifications.chatIntent(applicationContext,row.owner))){
          withContext(Dispatchers.IO){db.markTaskNotified(row.id,row.owner)}
        }
      }
      Result.success()
    }catch(e:CancellationException){throw e}
    catch(_:Exception){Result.retry()}
    finally{withContext(Dispatchers.IO){db.close()}}
  }
  companion object{
    internal fun schedule(ctx:Context){
      val request=PeriodicWorkRequestBuilder<TaskRecoveryWorker>(15,TimeUnit.MINUTES).build()
      WorkManager.getInstance(ctx.applicationContext).enqueueUniquePeriodicWork("mimi-task-recovery",ExistingPeriodicWorkPolicy.KEEP,request)
    }
  }
}
