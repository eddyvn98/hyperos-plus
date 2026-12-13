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
  data class OpenApp(val name: String) : PhoneAction
  data class OpenSettings(val page: String) : PhoneAction
  data class Remind(val minutes: Int, val label: String) : PhoneAction
  data class Answer(val text: String) : PhoneAction
}

/** Model output is untrusted. Strict shape, fixed verbs; never run model-generated intents. */
internal object ActionParser {
  const val SYSTEM = """Bạn là bộ lập kế hoạch thao tác điện thoại. Chỉ trả một JSON object thuần, không Markdown.
Các dạng hợp lệ: {"action":"open_app","name":"tên app"} hoặc {"action":"open_settings","page":"wifi|bluetooth|display|sound|battery|apps"} hoặc {"action":"remind","minutes":10,"label":"nội dung"} hoặc {"action":"answer","text":"câu trả lời"}.
Chỉ đề xuất một thao tác. Không có khả năng gửi tin nhắn, thanh toán, bấm UI, đọc dữ liệu ứng dụng, chạy shell hay thay đổi cài đặt trực tiếp. Nếu yêu cầu không phù hợp, dùng answer. Người dùng phải xác nhận thao tác."""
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
          "answer" -> if (keys == setOf("action", "text")) (obj.opt("text") as? String)
            ?.takeIf { it.isNotBlank() && it.length <= 6000 }?.let(PhoneAction::Answer) else null
          else -> null
        }
      }
    }
  } catch (_: Exception) { null }
}
