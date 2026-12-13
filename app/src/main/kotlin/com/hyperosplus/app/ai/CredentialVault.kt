package com.hyperosplus.app.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Optional encrypted credential, never conversation or attachment data. */
internal class CredentialVault(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences("ai_credential_v1", Context.MODE_PRIVATE)
  private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
  private fun key(create: Boolean): SecretKey? {
    val existing = store().getKey(ALIAS, null) as? SecretKey
    if (existing != null || !create) return existing
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
      init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
      generateKey()
    }
  }
  fun save(config: AiConfig): Boolean = try {
    require(valid(config))
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key(true) ?: error("Key unavailable"))
    val clear = JSONObject().put("key", config.key).put("endpoint", config.endpoint)
      .put("textModel", config.textModel).put("visionModel", config.visionModel)
      .put("effort", config.effort)
      .toString().toByteArray(Charsets.UTF_8)
    val encrypted = try { cipher.doFinal(clear) } finally { clear.fill(0) }
    prefs.edit().putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
      .putString("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()
  } catch (_: Exception) { false }

  fun load(): AiConfig? = try {
    val iv = prefs.getString("iv", null)
    val data = prefs.getString("ciphertext", null)
    val secret = key(false)
    if (iv == null || data == null || secret == null) null else {
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
      val clear = cipher.doFinal(Base64.decode(data, Base64.NO_WRAP))
      try {
        val obj = JSONObject(clear.toString(Charsets.UTF_8))
        AiConfig(obj.getString("endpoint"), obj.getString("key"), obj.getString("textModel"), obj.getString("visionModel"),
          obj.optString("effort", "medium"))
          .takeIf(::valid)
      } finally { clear.fill(0) }
    }
  } catch (_: Exception) { null }

  /** Binding to the exact encrypted saved configuration. Saving a replacement revokes old schedule authorization. */
  private fun binding():String?{
    val iv=prefs.getString("iv",null)?:return null
    val data=prefs.getString("ciphertext",null)?:return null
    return ProactivePolicy.hash(iv+":"+data)
  }
  fun loadBound():Pair<String,AiConfig>?{
    val before=binding()?:return null
    val cfg=load()?:return null
    return if(before==binding())before to cfg else null
  }
  fun forget(): Boolean {
    val deleted = runCatching { store().deleteEntry(ALIAS); true }.getOrDefault(false)
    val cleared = runCatching { prefs.edit().clear().commit() }.getOrDefault(false)
    return deleted || cleared
  }
  private fun valid(config: AiConfig) = AiPolicy.endpoint(config.endpoint) != null &&
    AiPolicy.validKey(config.key) && AiPolicy.validModel(config.textModel) && AiPolicy.validModel(config.visionModel) &&
    config.effort.length in 1..10
  private companion object { const val ALIAS = "hyperos_ai_credential_v1" }
}
