package com.hyperosplus.app.ai

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.hyperosplus.app.R

/** Terminal notifications use a separate channel from silent ongoing progress. No prompt, answer, URL or contact text. */
internal object TaskNotifications {
  const val CHANNEL="agent_task_results"
  const val OPEN_CHAT="com.hyperosplus.ai.OPEN_TASK_CHAT"
  const val OWNER="conversation_id"
  const val OPEN_PROACTIVE="com.hyperosplus.ai.OPEN_PROACTIVE"
  fun proactiveIntent(ctx:Context)=Intent(ctx,AssistantActivity::class.java).setAction(OPEN_PROACTIVE)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
  private fun prefs(ctx:Context)=ctx.getSharedPreferences("agent_web_prefs",Context.MODE_PRIVATE)
  fun enabled(ctx:Context)=prefs(ctx).getBoolean("task_completion_alerts",true)
  fun setEnabled(ctx:Context,value:Boolean){prefs(ctx).edit().putBoolean("task_completion_alerts",value).apply()}
  fun createChannel(ctx:Context){
    val manager=ctx.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(CHANNEL,"Kết quả tác vụ",NotificationManager.IMPORTANCE_DEFAULT).apply{
      description="Khi AI hoàn thành, gặp lỗi hoặc cần bạn xác nhận."
    })
  }
  fun available(ctx:Context):Boolean=runCatching{
    createChannel(ctx)
    Reminders.allowed(ctx)&&ctx.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE
  }.getOrDefault(false)
  fun chatIntent(ctx:Context,owner:String)=Intent(ctx,AssistantActivity::class.java).setAction(OPEN_CHAT)
    .putExtra(OWNER,owner).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

  @SuppressLint("MissingPermission")
  fun post(ctx:Context,id:String,kind:Kind,destination:Intent):Boolean=runCatching {
    if(!enabled(ctx)||!available(ctx))return false
    // URI is unique to this notification and contains no source URL or prompt.
    val open=PendingIntent.getActivity(ctx,230,destination.setData(Uri.parse("hyperos-ai://task-result/"+Uri.encode(id))),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification=NotificationCompat.Builder(ctx,CHANNEL)
      .setSmallIcon(R.drawable.ic_quick_tools).setContentTitle("HyperOS AI · "+kind.title)
      .setContentText(kind.message).setContentIntent(open).setAutoCancel(true)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setCategory(NotificationCompat.CATEGORY_STATUS)
      .setOnlyAlertOnce(true).build()
    ctx.getSystemService(NotificationManager::class.java).notify("result:"+id,230,notification)
    true
  }.getOrDefault(false)

  enum class Kind(val title:String,val message:String){
    CHAT("Đã trả lời","Bấm để mở hội thoại."),
    PLAN("Cần bạn duyệt","Kế hoạch đã sẵn sàng. Mở chat để xác nhận."),
    VIDEO("Đã phân tích video","Bấm để xem báo cáo và tệp kết quả."),
    APP_READ("Đã đọc ứng dụng","Mở chat để xem lại nội dung trước khi gửi AI."),
    COMPUTER("Computer Use · đã kết thúc","Mở chat để kiểm tra nhận xét và nhật ký thao tác."),
    SEARCH("Đã tìm video","Bấm để quay lại Agent."),
    RECOVERY("Mimi · Có tác vụ cần khôi phục","Mở hội thoại để tiếp tục hoặc xem tiến độ."),
    GOAL_DONE("Mục tiêu đã chạy hết kế hoạch","Mở Tác vụ để xem kết quả và đánh giá."),
    GOAL_INPUT("Mục tiêu cần bạn kiểm tra","Mở Tác vụ để duyệt bàn giao hoặc tiếp tục."),
    PROACTIVE("Tác vụ theo lịch có kết quả","Mở Tác vụ để xem báo cáo hoặc điều kiện theo dõi."),
    PROACTIVE_FAILED("Tác vụ theo lịch cần kiểm tra","Mở Tác vụ để xem trạng thái trước khi tiếp tục."),
    FAILED("Tác vụ chưa hoàn tất","Mở Agent để xem lý do và thử lại.")
  }
}
