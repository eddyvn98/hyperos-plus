package com.hyperosplus.app.ai

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred

/** Foreground microphone lease for an explicitly started Activity-owned call.
 * No credentials or microphone data are kept in the service or its Intent. */
internal class MimiCallService:Service(){
  internal class Lease(val token:String,val stop:()->Unit){
    val ready=CompletableDeferred<Unit>()
  }
  companion object{
    private const val CHANNEL="mimi_live_call"
    private const val ID=50402
    private const val STOP="com.hyperosplus.app.ai.STOP_LIVE_CALL"
    private var active:Lease?=null
    fun createLease(stop:()->Unit):Lease{
      check(active==null)
      return Lease(java.util.UUID.randomUUID().toString(),stop).also{active=it}
    }
    fun start(context:Context,lease:Lease){
      ContextCompat.startForegroundService(context,Intent(context,MimiCallService::class.java).putExtra("token",lease.token))
    }
    fun release(context:Context,token:String){
      if(active?.token!=token)return
      active=null
      context.stopService(Intent(context,MimiCallService::class.java))
    }
  }
  private var token:String?=null
  override fun onBind(intent:Intent?):IBinder?=null
  override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
    val lease=active
    if(intent?.action==STOP){
      if(lease!=null&&intent.getStringExtra("token")==lease.token)lease.stop()
      return START_NOT_STICKY
    }
    if(lease==null||intent?.getStringExtra("token")!=lease.token){stopSelf(startId);return START_NOT_STICKY}
    token=lease.token
    try{
      val manager=getSystemService(NotificationManager::class.java)
      manager.createNotificationChannel(NotificationChannel(CHANNEL,"Cuộc gọi Mimi",NotificationManager.IMPORTANCE_LOW))
      val stop=PendingIntent.getService(this,ID,Intent(this,MimiCallService::class.java).setAction(STOP).putExtra("token",lease.token),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
      val reopen=PendingIntent.getActivity(this,ID+1,Intent(this,AssistantActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
      val notification=Notification.Builder(this,CHANNEL).setContentIntent(reopen).setSmallIcon(android.R.drawable.stat_sys_phone_call)
        .setContentTitle(MimiProfile.name(this)+" đang gọi").setContentText("Microphone đang hoạt động")
        .setOngoing(true).setCategory(Notification.CATEGORY_CALL)
        .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Kết thúc",stop).build()).build()
      startForeground(ID,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
      lease.ready.complete(Unit)
    }catch(e:Exception){lease.ready.completeExceptionally(e);stopSelf(startId)}
    return START_NOT_STICKY
  }
  override fun onDestroy(){
    val lease=active
    if(lease!=null&&lease.token==token){
      active=null
      lease.ready.completeExceptionally(IllegalStateException("Call service stopped"))
      lease.stop()
    }
    super.onDestroy()
  }
}
