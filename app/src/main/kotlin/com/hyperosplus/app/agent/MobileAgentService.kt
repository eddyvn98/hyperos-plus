package com.hyperosplus.app.agent

import android.accessibilityservice.AccessibilityService
import com.hyperosplus.app.memory.MemoryEngine
import com.hyperosplus.app.memory.MemoryKind
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.hyperosplus.app.R
import com.hyperosplus.app.ai.AiConfig
import com.hyperosplus.app.ai.DashScopeClient
import com.hyperosplus.app.ai.Reminders
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID

internal object AgentSession {
  val connected = MutableStateFlow(false)
  val running = MutableStateFlow(false)
  val status = MutableStateFlow("Chưa chạy tác vụ.")
  internal var service: MobileAgentService? = null
}

class MobileAgentService : AccessibilityService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var job: Job? = null
  private val reader by lazy { AppReadController(this,scope) { unlocked() && AgentSession.service===this } }
  private val computer by lazy { ComputerController(this,scope) { unlocked() && AgentSession.service===this } }
  private var videoTarget=AgentPolicy.MORPHE
  private var watchdog: Job? = null
  private var taskId: String? = null
  private var registered = false
  private val screenReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      if (intent.action == Intent.ACTION_SCREEN_OFF) { stopTask("Đã dừng vì màn hình tắt.");reader.pause("Màn hình đã tắt. Tiến độ đọc được giữ trong RAM.");computer.pause("Màn hình đã tắt. Tiến độ Computer Use đã lưu.") }
    }
  }

  override fun onServiceConnected() {
    super.onServiceConnected()
    AgentSession.service = this
    AgentSession.connected.value = true
    ComputerSession.restore(this)
    if (!registered) {
      ContextCompat.registerReceiver(this, screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF),
        ContextCompat.RECEIVER_NOT_EXPORTED)
      registered = true
    }
  }
  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    // Controller only observes events while a user-approved task is running.
    if(event!=null)computer.event(event)
    when(event?.eventType){
      AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED->reader.windowChanged()
      AccessibilityEvent.TYPE_VIEW_CLICKED,AccessibilityEvent.TYPE_VIEW_LONG_CLICKED->reader.userInteraction()
    }
  }
  override fun onInterrupt() { stopTask("Android đã ngắt Agent.");reader.pause("Android đã ngắt thao tác. Mở Agent để tiếp tục.");computer.pause("Android đã ngắt Computer Use.") }
  override fun onUnbind(intent: Intent?): Boolean { detach(); return super.onUnbind(intent) }
  override fun onDestroy() {
    detach()
    scope.cancel()
    if (registered) { runCatching { unregisterReceiver(screenReceiver) }; registered = false }
    super.onDestroy()
  }
  private fun detach() {
    stopTask("Accessibility đã ngắt.")
    reader.cancel()
    computer.detach()
    if (AgentSession.service === this) {
      AgentSession.service = null
      AgentSession.connected.value = false
    }
  }

  private fun unlocked() = getSystemService(PowerManager::class.java).isInteractive &&
    !getSystemService(KeyguardManager::class.java).isKeyguardLocked
  private fun available() = unlocked() && Reminders.allowed(this) &&
    getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE &&
    AgentSession.service === this

  internal fun startRead(owner:String,instruction:String,packages:List<String>,zaloTarget:ZaloReadTarget?=null)=reader.start(owner,instruction,packages,zaloTarget)
  internal fun startComputer(owner:String,goal:String,packages:List<String>,query:String,vision:Boolean,cfg:AiConfig,scoped:Boolean=false)=computer.start(owner,goal,packages,query,vision,cfg,scoped)
  internal fun resumeComputer(cfg:AiConfig)=computer.resume(cfg)
  internal fun pauseComputer(reason:String="Đã nhường quyền điều khiển.")=computer.pause(reason)
  internal fun discardComputer()=computer.discard()
  internal fun resumeRead()=reader.resume()
  internal fun pauseRead(reason:String="Đã tạm dừng để bạn điều khiển.")=reader.pause(reason)
  internal fun cancelRead()=reader.cancel()
  /** Called only by the foreground Activity after a visible user confirmation. */
  internal fun startTask(config: AiConfig, query: String, target:String=AgentPolicy.TARGET, owner:String="", launch: () -> Boolean): Boolean {
    if (job != null || AgentSession.running.value || !available() || !AgentPolicy.validQuery(query) || target !in AgentPolicy.VIDEO_TARGETS) return false
    videoTarget=target
    val id = UUID.randomUUID().toString()
    taskId = id
    AgentSession.running.value = true
    val appName=if(target==AgentPolicy.MORPHE)"Morphe" else "YouTube"
    AgentSession.status.value = "Đang mở "+appName+"..."
    if (!showNotification(id, "Đang mở "+appName,owner) || !launch()) {
      stopTask("Không mở được "+appName+" hoặc thông báo Agent.")
      return false
    }
    val started = scope.launch(start = CoroutineStart.LAZY) {
      var result = "Đã dừng."
      try {
        result = withTimeout(AgentPolicy.MAX_DURATION_MS) { runSearch(config, query, id,owner,appName) }
      } catch (_: TimeoutCancellationException) { result = "Hết thời gian tác vụ." }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { result = "Agent không thể tiếp tục. Kiểm tra model, quyền và giao diện "+appName+"." }
      finally {
        if (taskId == id) {
          taskId = null
          watchdog?.cancel(); watchdog = null
          job = null
          AgentSession.running.value = false
          AgentSession.status.value = result
          notificationManager().cancel(NOTIFICATION)
          com.hyperosplus.app.ai.TaskNotifications.post(this@MobileAgentService,id,
            if(result.startsWith("Đã gửi tìm kiếm"))com.hyperosplus.app.ai.TaskNotifications.Kind.SEARCH else com.hyperosplus.app.ai.TaskNotifications.Kind.FAILED,
            com.hyperosplus.app.ai.TaskNotifications.chatIntent(this@MobileAgentService,owner))
          // Keep the selected results visible; notification navigates to the original chat.
        }
      }
    }
    job = started
    started.start()
    watchdog = scope.launch {
      delay(4500) // bounded launch transition; task itself separately checks the active root
      while (taskId == id && isActive) {
        val inScope = runCatching { available() && rootInActiveWindow?.packageName?.toString() == videoTarget }.getOrDefault(false)
        if (!inScope) { stopTask("Đã dừng khi rời "+appName+" hoặc mất quyền.", id); break }
        delay(350)
      }
    }
    return true
  }

  internal fun stopTask(message: String = "Đã dừng Agent.", expected: String? = null) {
    if (expected != null && taskId != expected) return
    if (taskId == null && job == null) return
    taskId = null
    watchdog?.cancel(); watchdog = null
    val old = job
    job = null
    old?.cancel()
    if (AgentSession.service === this) {
      AgentSession.running.value = false
      AgentSession.status.value = message
    }
    notificationManager().cancel(NOTIFICATION)
  }

  private fun notificationManager() = getSystemService(NotificationManager::class.java)
  @SuppressLint("MissingPermission")
  private fun showNotification(id: String, text: String,owner:String): Boolean = try {
    if (!Reminders.allowed(this)) false else {
      val nm = notificationManager()
      nm.createNotificationChannel(NotificationChannel(CHANNEL, "Mobile Agent", NotificationManager.IMPORTANCE_LOW))
      if (nm.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) false else {
        val stop = PendingIntent.getBroadcast(this, 106,
          Intent(this, AgentStopReceiver::class.java).setData(Uri.parse("hyperos-ai://stop/$id")),
          PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 107,
          com.hyperosplus.app.ai.TaskNotifications.chatIntent(this,owner).setData(Uri.parse("hyperos-ai://search-open/$id")),
          PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(NOTIFICATION, NotificationCompat.Builder(this, CHANNEL)
          .setSmallIcon(R.drawable.ic_quick_tools).setContentTitle("HyperOS AI · Agent")
          .setContentText(text).setOngoing(true).setOnlyAlertOnce(true)
          .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open)
          .addAction(0, "Mở chat", open).addAction(0, "Dừng", stop).build())
        true
      }
    }
  } catch (_: RuntimeException) { false }

  private data class Snapshot(val window: Int, val controls: List<Control>, val nodes: List<AccessibilityNodeInfo>, val queryMatches: Boolean)

  /** Classify only known search controls. Never serialize arbitrary UI text or editable contents. */
  private fun snapshot(query: String): Snapshot? {
    if (!available()) return null
    val root = rootInActiveWindow ?: return null
    if (root.packageName?.toString() != videoTarget) return null
    val queue = ArrayDeque<AccessibilityNodeInfo>()
    queue.add(root)
    val controls = mutableListOf<Control>()
    val nodes = mutableListOf<AccessibilityNodeInfo>()
    var visited = 0
    var queryMatches = false
    while (queue.isNotEmpty()) {
      if (++visited > 400) return null // incomplete inspection fails closed
      val node = queue.removeFirst()
      if (node.packageName?.toString() != videoTarget) return null
      if (node.isPassword) return null
      val id = AgentPolicy.resourceId(node.viewIdResourceName.orEmpty(),videoTarget)
      val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
      val label = if (node.isEditable) "" else node.text?.toString()?.trim()?.lowercase().orEmpty()
      // Reject known sensitive or transactional windows before any model call.
      if (node.isVisibleToUser && (id.contains("password", true) || id.contains("sign_in", true) ||
        id.contains("payment", true) || id.contains("purchase", true) ||
        label in setOf("password", "mật khẩu", "sign in", "đăng nhập", "purchase", "buy", "payment", "thanh toán", "verification code", "mã xác minh"))) return null
      if (node.isVisibleToUser && id in setOf("com.google.android.youtube:id/search_edit_text",
        "com.google.android.youtube:id/search_query", "com.google.android.youtube:id/search_query_text") &&
        node.text?.toString()?.trim() == query) queryMatches = true
      if (node.isVisibleToUser && node.isEnabled) {
        val kind = when {
          node.isEditable && id in setOf("com.google.android.youtube:id/search_edit_text",
            "com.google.android.youtube:id/search_query") -> SearchControl.SEARCH_INPUT
          !node.isEditable && node.isClickable && (id == "com.google.android.youtube:id/menu_item_search" ||
            desc in setOf("search", "tìm kiếm") && id.endsWith("/menu_item_search")) -> SearchControl.OPEN_SEARCH
          !node.isEditable && node.isClickable && id in setOf("com.google.android.youtube:id/search_button",
            "com.google.android.youtube:id/search_submit") -> SearchControl.SUBMIT_SEARCH
          id in setOf("com.google.android.youtube:id/results", "com.google.android.youtube:id/search_results",
            "com.google.android.youtube:id/search_results_list") -> SearchControl.RESULTS
          else -> null
        }
        if (kind != null) {
          controls.add(Control(nodes.size, kind))
          nodes.add(node)
        }
      }
      if (node.childCount > 400 || visited + queue.size + node.childCount > 400) return null
      for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
    }
    return Snapshot(root.windowId, controls, nodes, queryMatches)
  }

  private suspend fun runSearch(config: AiConfig, query: String, id: String,owner:String,appName:String): String {
    val revision = MemoryEngine.revision(this)
    var typed = false
    var submitted = false
    var waits = 0
    // Give the user-requested launcher transition a bounded grace period.
    delay(1800)
    var initial: Snapshot? = null
    repeat(5) {
      if (initial == null) { initial = snapshot(query); if (initial == null) delay(500) }
    }
    if (initial == null) return "Không nhận được màn hình $appName an toàn. Hãy thử mở ứng dụng trước."
    for (step in 1..AgentPolicy.MAX_STEPS) {
      currentCoroutineContext().ensureActive()
      if (taskId != id || !available()) return "Đã dừng vì mất quyền hoặc khóa máy."
      val observed = snapshot(query) ?: return "Đã dừng: màn hình không còn đúng phạm vi hoặc không an toàn."
      val summary = observed.controls.joinToString(", ") { "${it.id}:${it.kind.name}" }
      val message = "Step $step; typed=$typed; submitted=$submitted; queryMatches=${observed.queryMatches}; controls=[$summary]."
      if (!showNotification(id, "$appName · bước $step/${AgentPolicy.MAX_STEPS}",owner)) return "Thông báo dừng không khả dụng."
      AgentSession.status.value = "Đang phân tích bước $step..."
      // Only structural search controls are sent; the query itself is typed locally.
      val reply = DashScopeClient.chat(config, message, system = AgentPolicy.SYSTEM)
      currentCoroutineContext().ensureActive()
      if (taskId != id || !available()) return "Đã dừng."
      val decision = AgentPolicy.parse(reply.text) ?: return "Model trả lệnh không hợp lệ."
      val fresh = snapshot(query) ?: return "Màn hình đã thay đổi."
      if (fresh.window != observed.window || fresh.controls != observed.controls ||
        !AgentPolicy.permits(decision, fresh.controls, typed, submitted, fresh.queryMatches)) return "Lệnh không phù hợp màn hình hiện tại."
      if (decision.action == SearchAction.STOP) return "Agent dừng do không tìm thấy thao tác phù hợp."
      if (decision.action == SearchAction.DONE) {
        if (revision >= 0) MemoryEngine.record(this,MemoryKind.EPISODE,"Tìm video: "+query.take(65),
          "Đã gửi tìm kiếm $appName và nhận diện vùng kết quả cùng từ khóa: $query. Chưa đọc kết quả video.", "operation:video",revision)
        return "Đã gửi tìm kiếm và nhận diện vùng kết quả cùng từ khóa. Kiểm tra $appName."
      }
      if (decision.action == SearchAction.WAIT) {
        if (++waits > 2) return "Màn hình chưa sẵn sàng."
        delay(650); continue
      }
      waits = 0
      val node = fresh.nodes.getOrNull(decision.id ?: -1) ?: return "Không tìm thấy điều khiển."
      val ok = when (decision.action) {
        SearchAction.CLICK -> node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        SearchAction.TYPE_QUERY -> node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,
          Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query) })
        SearchAction.SUBMIT -> {
          // Recheck the field contains exactly the user-provided query before submitting.
          val field = fresh.controls.singleOrNull { it.kind == SearchControl.SEARCH_INPUT }
            ?.let { fresh.nodes[it.id] }
          if (field?.text?.toString() != query) false
          else if (fresh.controls.firstOrNull { it.id == decision.id }?.kind == SearchControl.SEARCH_INPUT)
            node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
          else node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        else -> false
      }
      if (!ok) return "Android hoặc $appName từ chối thao tác. Không thử lại tự động."
      if (decision.action == SearchAction.TYPE_QUERY) typed = true
      if (decision.action == SearchAction.SUBMIT) submitted = true
      delay(900)
    }
    return "Đã đạt giới hạn bước; chưa xác minh kết quả."
  }

  private companion object {
    const val CHANNEL = "mobile_agent"
    const val NOTIFICATION = 106
  }
}

class AgentStopReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val data = intent.data ?: return
    if(data.scheme!="hyperos-ai")return
    val id=data.lastPathSegment ?: return
    when(data.authority){
      "stop" -> AgentSession.service?.stopTask(expected=id)
      "read-pause" -> if(AppReadSession.state.value?.id==id)AgentSession.service?.pauseRead()
      "read-cancel" -> if(AppReadSession.state.value?.id==id)AgentSession.service?.cancelRead()
      "computer-pause" -> if(ComputerSession.state.value?.id==id)AgentSession.service?.pauseComputer()
    }
  }
}
