package com.hyperosplus.app.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.hyperosplus.app.notification.NotificationApps
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.islandDataStore by preferencesDataStore(name = "island_settings")

enum class IslandPosition {
  CAMERA_AREA,
  BELOW_STATUS_BAR,
}

data class IslandSettings(
  val widthDp: Int = 160,
  val heightDp: Int = 32,
  val verticalOffsetDp: Int = 4,
  val position: IslandPosition = IslandPosition.CAMERA_AREA,
  val chargingAnimation: Boolean = true,
  val notificationPackages: Set<String> = emptySet(),
  val mediaEnabled: Boolean = false,
)

class IslandSettingsStore(context: Context) {
  private val dataStore = context.applicationContext.islandDataStore

  val settings: Flow<IslandSettings> = dataStore.data
    .catch { error ->
      if (error is IOException) emit(emptyPreferences()) else throw error
    }
    .map { preferences ->
      sanitizeIslandSettings(
        widthDp = preferences[WIDTH_DP] ?: 160,
        heightDp = preferences[HEIGHT_DP] ?: 32,
        verticalOffsetDp = preferences[VERTICAL_OFFSET_DP] ?: 4,
        position = preferences[POSITION],
        chargingAnimation = preferences[CHARGING_ANIMATION] ?: true,
        notificationPackages = preferences[NOTIFICATION_PACKAGES].orEmpty(),
        mediaEnabled = preferences[MEDIA_ENABLED] ?: false,
      )
    }
    .distinctUntilChanged()

  suspend fun setWidthDp(value: Int) =
    updateInt(WIDTH_DP, value.coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP))

  suspend fun setHeightDp(value: Int) =
    updateInt(HEIGHT_DP, value.coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP))

  suspend fun setVerticalOffsetDp(value: Int) =
    updateInt(VERTICAL_OFFSET_DP, value.coerceIn(MIN_VERTICAL_OFFSET_DP, MAX_VERTICAL_OFFSET_DP))

  suspend fun setPosition(value: IslandPosition) {
    try {
      dataStore.edit { it[POSITION] = value.name }
    } catch (_: IOException) {
      Unit
    }
  }

  suspend fun setChargingAnimation(value: Boolean) {
    try {
      dataStore.edit { it[CHARGING_ANIMATION] = value }
    } catch (_: IOException) {
      Unit
    }
  }

  suspend fun setNotificationApp(packageName: String, enabled: Boolean) {
    if (packageName !in NotificationApps.labels) return
    try {
      dataStore.edit { preferences ->
        val selected = preferences[NOTIFICATION_PACKAGES].orEmpty()
          .filter { it in NotificationApps.labels }.toSet()
        preferences[NOTIFICATION_PACKAGES] =
          if (enabled) selected + packageName else selected - packageName
      }
    } catch (_: IOException) {
      // Preserve the last committed preference on write failure.
    }
  }

  suspend fun setMediaEnabled(enabled: Boolean) {
    try {
      dataStore.edit { it[MEDIA_ENABLED] = enabled }
    } catch (_: IOException) {
      // Keep the previous committed setting.
    }
  }

  suspend fun reset() {
    try {
      dataStore.edit { it.clear() }
    } catch (_: IOException) {
      Unit
    }
  }

  private suspend fun updateInt(key: androidx.datastore.preferences.core.Preferences.Key<Int>, value: Int) {
    try {
      dataStore.edit { it[key] = value }
    } catch (_: IOException) {
      Unit
    }
  }

  private companion object {
    val WIDTH_DP = intPreferencesKey("width_dp")
    val HEIGHT_DP = intPreferencesKey("height_dp")
    val VERTICAL_OFFSET_DP = intPreferencesKey("vertical_offset_dp")
    val POSITION = stringPreferencesKey("position")
    val CHARGING_ANIMATION = booleanPreferencesKey("charging_animation")
    val NOTIFICATION_PACKAGES = stringSetPreferencesKey("notification_packages")
    val MEDIA_ENABLED = booleanPreferencesKey("media_enabled")
  }
}

internal fun sanitizeIslandSettings(
  widthDp: Int,
  heightDp: Int,
  verticalOffsetDp: Int,
  position: String?,
  chargingAnimation: Boolean,
  notificationPackages: Set<String> = emptySet(),
  mediaEnabled: Boolean = false,
): IslandSettings = IslandSettings(
  widthDp = widthDp.coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP),
  heightDp = heightDp.coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP),
  verticalOffsetDp = verticalOffsetDp.coerceIn(MIN_VERTICAL_OFFSET_DP, MAX_VERTICAL_OFFSET_DP),
  position = IslandPosition.entries.firstOrNull { it.name == position } ?: IslandPosition.CAMERA_AREA,
  chargingAnimation = chargingAnimation,
  notificationPackages = notificationPackages.filter { it in NotificationApps.labels }.toSet(),
  mediaEnabled = mediaEnabled,
)

private const val MIN_WIDTH_DP = 120
private const val MAX_WIDTH_DP = 260
private const val MIN_HEIGHT_DP = 28
private const val MAX_HEIGHT_DP = 56
private const val MIN_VERTICAL_OFFSET_DP = 0
private const val MAX_VERTICAL_OFFSET_DP = 32
