package com.hyperosplus.app.ai

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import org.json.JSONObject

internal data class AppEntry(val component: String, val label: String)

internal object AppCatalog {
  fun list(context: Context): List<AppEntry> {
    val pm = context.packageManager
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
      PackageManager.ResolveInfoFlags.of(0)).mapNotNull {
      val info = it.activityInfo ?: return@mapNotNull null
      if (info.packageName == context.packageName || !info.exported || !info.enabled ||
        (!info.permission.isNullOrEmpty() && pm.checkPermission(info.permission, context.packageName) != PackageManager.PERMISSION_GRANTED)
      ) return@mapNotNull null
      AppEntry(ComponentName(info.packageName, info.name).flattenToString(),
        it.loadLabel(pm).toString().filterNot(Char::isISOControl).take(100))
    }.distinctBy { it.component }.sortedBy { it.label.lowercase() }
  }

  fun launch(context: Context, component: String): Boolean = try {
    if (list(context).none { it.component == component }) false else {
      val target = ComponentName.unflattenFromString(component)
      if (target == null) false else {
        context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
          .setComponent(target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
      }
    }
  } catch (_: RuntimeException) { false }
}

internal sealed interface PhoneAction {
  data object ReadClock : PhoneAction
  data class OpenApp(val name: String) : PhoneAction
  data class Directions(val destination:String,val origin:String="",val mode:String="") : PhoneAction
  data class ReadZaloConversation(val contact:String,val date:java.time.LocalDate) : PhoneAction
  data class DraftEmail(val to:String,val subject:String,val body:String,val from:String="") : PhoneAction
  data class Alarm(val hour:Int,val minute:Int,val label:String="",val inMinutes:Int?=null) : PhoneAction
  data class Timer(val seconds:Int,val label:String="") : PhoneAction
  data class InvalidTool(val reason:String) : PhoneAction
  data class ComputerUse(val goal:String,val apps:List<String>,val query:String="") : PhoneAction
  data class OpenSettings(val page: String) : PhoneAction
  data class Remind(val minutes: Int, val label: String, val daily: Boolean = false, val batteryBelow: Int? = null) : PhoneAction
  data class Dial(val number: String) : PhoneAction
  data class DialContact(val name:String) : PhoneAction
  data class DraftSms(val number: String, val message: String) : PhoneAction
  data class CalendarDraft(val title: String, val start: String, val end: String) : PhoneAction
  data class WebSearch(val query: String) : PhoneAction
  data class Answer(val text: String) : PhoneAction
}

/** Independent non-sending native paths need not wait behind an unrelated permission card. */
internal fun PhoneAction.allowsDirectHandoff()= this is PhoneAction.OpenApp||this is PhoneAction.Directions||
  this is PhoneAction.DraftEmail||this is PhoneAction.Alarm||this is PhoneAction.Timer||this is PhoneAction.CalendarDraft||this is PhoneAction.DialContact

/** Rendering only. A model's plain JSON is never executable. */
internal object PhoneReplyPresentation {
  const val STOPPED = "Mimi đã dừng yêu cầu. Không thực hiện thêm thao tác."
  const val NOT_EXECUTED = "Mimi chưa thực hiện thao tác này. Model trả về lệnh dạng văn bản thay vì gọi công cụ."
  private val explicitFormat=Regex("\\b(json|ma nguon|source code|payload|schema)\\b")
  fun visible(user:String,answer:String):String{
    if(explicitFormat.containsMatchIn(SessionRecall.normalize(user)))return answer
    val code=answer.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    if(!code.startsWith("{")||code.length>12_000)return answer
    val actions=ActionParser.parsePlan(code)?:return answer
    return if(actions.isNotEmpty()&&actions.none{it is PhoneAction.Answer})NOT_EXECUTED else answer
  }
}

/** Model output is untrusted. Strict shape, fixed verbs; never run model-generated intents. */
internal object ActionParser {
  const val SYSTEM = """Bạn là bộ lập kế hoạch thao tác điện thoại. Chỉ trả một JSON object thuần, không Markdown.
Các dạng hợp lệ: {"action":"open_app","name":"tên app"} hoặc {"action":"open_settings","page":"wifi|bluetooth|display|sound|battery|apps"} hoặc {"action":"remind","minutes":10,"label":"nội dung"} hoặc {"action":"remind_daily","minutes":10,"label":"nội dung"} (mỗi khoảng 24 giờ sau lần chạy) hoặc {"action":"remind_if_battery_below","minutes":10,"label":"nội dung","batteryBelow":20} (kiểm tra pin một lần lúc đến hạn, không giám sát liên tục) hoặc {"action":"dial","number":"số điện thoại"} hoặc {"action":"draft_sms","number":"số điện thoại","message":"nội dung"} hoặc {"action":"calendar","title":"tiêu đề","start":"ISO 8601 có offset","end":"ISO 8601 có offset"} hoặc {"action":"web_search","query":"cụm từ"} hoặc {"action":"answer","text":"câu trả lời"}. Chỉ dùng số điện thoại hoặc thời gian rõ ràng do người dùng cung cấp; nếu thiếu thì hỏi lại.
Nếu cần nhiều thao tác độc lập, trả {"steps":[object1,object2]} tối đa 5 bước, mỗi object phải thuộc các dạng trên trừ answer. Không lồng kế hoạch, không dựa vào kết quả chưa biết của bước trước. Nếu chỉ cần một thao tác, dùng object đơn. Chỉ mở bản nháp trong app gọi/SMS/lịch, không tự gọi hoặc gửi. Không thanh toán, bấm UI, đọc dữ liệu ứng dụng, chạy shell hay thay đổi cài đặt trực tiếp. Nếu yêu cầu không phù hợp, dùng answer. Người dùng phải xác nhận thao tác."""
  /** Reject the entire plan if any step is invalid. */
  fun parsePlan(raw: String): List<PhoneAction>? = try {
    if (raw.length > 12_000) null else {
      val tokener = org.json.JSONTokener(raw.trim())
      val obj = tokener.nextValue() as? JSONObject
      if (obj == null || tokener.nextClean() != '\u0000') null
      else if (!obj.has("steps")) parse(raw)?.let { listOf(it) }
      else {
        val steps = obj.optJSONArray("steps")
        if (obj.keys().asSequence().toSet() != setOf("steps") || steps == null || steps.length() !in 1..5) null
        else {
          val parsed = (0 until steps.length()).map { steps.optJSONObject(it)?.toString()?.let(::parse) }
          if (parsed.any { it == null || it is PhoneAction.Answer }) null else parsed.filterNotNull()
        }
      }
    }
  } catch (_: Exception) { null }

  fun parse(raw: String): PhoneAction? = try {
    if (raw.length > 8000) null else {
      val tokener = org.json.JSONTokener(raw.trim())
      val obj = tokener.nextValue() as? JSONObject
      if (obj == null || tokener.nextClean() != '\u0000') null else {
        val keys = obj.keys().asSequence().toSet()
        fun str(key: String, max: Int): String? =
          (obj.opt(key) as? String)?.takeIf { it.isNotBlank() && it.length <= max && it.none(Char::isISOControl) }
        when (obj.opt("action")) {
          "open_app" -> if (keys == setOf("action", "name")) str("name", 100)?.let { PhoneAction.OpenApp(it) } else null
          "open_settings" -> if (keys == setOf("action", "page")) str("page", 40)
            ?.takeIf { it in AiPolicy.settings }?.let { PhoneAction.OpenSettings(it) } else null
          "remind" -> if (keys == setOf("action", "minutes", "label")) {
            val minutes = obj.opt("minutes") as? Int
            val label = str("label", 160)
            if (minutes != null && label != null && AiPolicy.validReminder(minutes, label)) PhoneAction.Remind(minutes, label) else null
          } else null
          "remind_daily" -> if (keys == setOf("action", "minutes", "label")) {
            val minutes = obj.opt("minutes") as? Int
            val label = str("label", 160)
            if (minutes != null && label != null && AiPolicy.validReminder(minutes, label))
              PhoneAction.Remind(minutes, label, daily = true) else null
          } else null
          "remind_if_battery_below" -> if (keys == setOf("action", "minutes", "label", "batteryBelow")) {
            val minutes = obj.opt("minutes") as? Int
            val label = str("label", 160)
            val threshold = obj.opt("batteryBelow") as? Int
            if (minutes != null && label != null && threshold != null && threshold in 1..100 &&
              AiPolicy.validReminder(minutes, label))
              PhoneAction.Remind(minutes, label, batteryBelow = threshold) else null
          } else null
          "dial" -> if (keys == setOf("action", "number")) {
            str("number", 24)?.takeIf(AiPolicy::validPhone)?.let { PhoneAction.Dial(it) }
          } else null
          "dial_contact" -> if(keys==setOf("action","name"))
            str("name",ContactDialPolicy.MAX_NAME)?.takeIf(ContactDialPolicy::validName)?.let{PhoneAction.DialContact(it)} else null
          "draft_sms" -> if (keys == setOf("action", "number", "message")) {
            val number = str("number", 24)?.takeIf(AiPolicy::validPhone)
            val message = (obj.opt("message") as? String)?.takeIf { it.isNotBlank() && it.length <= 1600 && '\u0000' !in it }
            if (number != null && message != null) PhoneAction.DraftSms(number, message) else null
          } else null
          "calendar" -> if (keys == setOf("action", "title", "start", "end")) {
            val title = str("title", 160)
            val start = str("start", 40)
            val end = str("end", 40)
            if (title != null && start != null && end != null && AiPolicy.validCalendar(start, end))
              PhoneAction.CalendarDraft(title, start, end) else null
          } else null
          "web_search" -> if (keys == setOf("action", "query")) str("query", 300)?.let { PhoneAction.WebSearch(it) } else null
          "answer" -> if (keys == setOf("action", "text")) (obj.opt("text") as? String)
            ?.takeIf { it.isNotBlank() && it.length <= 6000 }?.let { PhoneAction.Answer(it) } else null
          else -> null
        }
      }
    }
  } catch (_: Exception) { null }
}
