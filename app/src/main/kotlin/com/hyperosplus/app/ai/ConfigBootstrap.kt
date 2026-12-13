package com.hyperosplus.app.ai

import android.content.Context
import android.util.Log
import java.io.File

/**
 * One-shot secure config injection: reads a JSON config from the app's private sandbox,
 * persists it through CredentialVault (AndroidKeyStore AES/GCM), then shreds the file.
 * The injection file is pushed via `adb shell run-as … cat > files/ai_bootstrap.json`.
 * No config values ever appear in adb stdout, logcat, or UI text fields.
 */
internal object ConfigBootstrap {
  private const val TAG = "MimiBootstrap"
  private const val FILE = "ai_bootstrap.json"

  fun tryInject(context: Context, vault: CredentialVault): Boolean {
    val file = File(context.filesDir, FILE)
    if (!file.exists()) return false
    return try {
      val raw = file.readBytes()
      // Shred immediately regardless of parse result.
      file.writeBytes(ByteArray(raw.size) { 0 })
      file.delete()
      val text = raw.toString(Charsets.UTF_8).trim()
      raw.fill(0)
      if (!text.startsWith("{") || !text.endsWith("}")) return false
      val obj = org.json.JSONObject(text)
      val cfg = AiConfig(
        endpoint = obj.getString("endpoint"),
        key = obj.getString("key"),
        textModel = obj.getString("textModel"),
        visionModel = obj.getString("visionModel"),
        effort = obj.optString("effort", "medium")
      )
      if (!vault.save(cfg)) {
        Log.w(TAG, "Bootstrap file parsed but CredentialVault rejected config")
        return false
      }
      Log.i(TAG, "Config bootstrapped and encrypted; injection file shredded.")
      true
    } catch (_: Exception) {
      Log.w(TAG, "Bootstrap file could not be consumed; already shredded.")
      false
    }
  }
}