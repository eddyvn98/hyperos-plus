package com.hyperosplus.app.context

import android.content.Context

internal class ContextPrefs(context: Context) {
  val raw = context.applicationContext.getSharedPreferences("context_permissions", Context.MODE_PRIVATE)
  fun apps() = raw.getStringSet("apps", emptySet()).orEmpty().intersect(ContextPolicy.apps.keys)
  fun screenshots() = raw.getBoolean("screenshots", false)
  fun setApp(pkg: String, allowed: Boolean): Boolean {
    if (pkg !in ContextPolicy.apps) return false
    val next = if (allowed) apps() + pkg else apps() - pkg
    return raw.edit().putStringSet("apps", next).commit()
  }
  fun setScreenshots(value: Boolean) = raw.edit().putBoolean("screenshots", value).commit()
}
