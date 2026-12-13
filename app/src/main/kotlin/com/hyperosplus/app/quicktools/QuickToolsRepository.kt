package com.hyperosplus.app.quicktools

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.util.Locale
import org.json.JSONArray

internal data class LaunchableApp(val id: String, val label: String)

internal class QuickToolsRepository(context: Context) {
  private val appContext = context.applicationContext
  private val pm = appContext.packageManager
  private val prefs = appContext.getSharedPreferences("quick_tools", Context.MODE_PRIVATE)

  fun apps(): List<LaunchableApp> {
    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(query, PackageManager.ResolveInfoFlags.of(0L))
      .mapNotNull { resolved ->
        val info = resolved.activityInfo ?: return@mapNotNull null
        if (info.packageName == appContext.packageName || !info.exported || !info.enabled) {
          return@mapNotNull null
        }
        // Activities requiring permissions are not valid generic launcher shortcuts.
        if (!info.permission.isNullOrEmpty() &&
          pm.checkPermission(info.permission, appContext.packageName) != PackageManager.PERMISSION_GRANTED
        ) return@mapNotNull null
        val id = ComponentName(info.packageName, info.name).flattenToString()
        val label = resolved.loadLabel(pm).toString().trim().take(120).ifEmpty { info.packageName }
        LaunchableApp(id, label)
      }.distinctBy { it.id }
      .sortedWith(compareBy<LaunchableApp> { it.label.lowercase(Locale.ROOT) }.thenBy { it.id })
  }

  fun favorites(available: Set<String>): List<String> {
    val saved = try {
      val json = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
      (0 until minOf(json.length(), FavoritePolicy.MAX_FAVORITES))
        .mapNotNull { json.optString(it).takeIf(String::isNotBlank) }
    } catch (_: RuntimeException) {
      emptyList()
    } catch (_: org.json.JSONException) {
      emptyList()
    }
    return FavoritePolicy.sanitize(saved, available)
  }

  fun save(ids: List<String>, available: Set<String>): Boolean = try {
    val safe = FavoritePolicy.sanitize(ids, available)
    prefs.edit().putString(KEY, JSONArray(safe).toString()).commit()
  } catch (_: RuntimeException) {
    false
  }

  /** Only a fresh, explicitly selected launcher activity can be launched. */
  fun launch(context: Context, id: String): Boolean {
    return try {
      if (apps().none { it.id == id }) return false
      val component = ComponentName.unflattenFromString(id) ?: return false
      context.startActivity(
        Intent(Intent.ACTION_MAIN)
          .addCategory(Intent.CATEGORY_LAUNCHER)
          .setComponent(component)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
      )
      true
    } catch (_: RuntimeException) {
      false
    }
  }

  private companion object { const val KEY = "favorites" }
}
