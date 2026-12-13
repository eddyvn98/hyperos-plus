package com.hyperosplus.app.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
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
)

class IslandSettingsStore(context: Context) {
  private val dataStore = context.applicationContext.islandDataStore

  val settings: Flow<IslandSettings> = dataStore.data.map { preferences ->
    IslandSettings(
      widthDp = preferences[WIDTH_DP] ?: 160,
      heightDp = preferences[HEIGHT_DP] ?: 32,
      verticalOffsetDp = preferences[VERTICAL_OFFSET_DP] ?: 4,
      position = preferences[POSITION]?.let { value ->
        runCatching { IslandPosition.valueOf(value) }.getOrDefault(IslandPosition.CAMERA_AREA)
      } ?: IslandPosition.CAMERA_AREA,
      chargingAnimation = preferences[CHARGING_ANIMATION] ?: true,
    )
  }.distinctUntilChanged()

  suspend fun setWidthDp(value: Int) = updateInt(WIDTH_DP, value.coerceIn(120, 260))

  suspend fun setHeightDp(value: Int) = updateInt(HEIGHT_DP, value.coerceIn(28, 56))

  suspend fun setVerticalOffsetDp(value: Int) = updateInt(VERTICAL_OFFSET_DP, value.coerceIn(0, 32))

  suspend fun setPosition(value: IslandPosition) {
    dataStore.edit { it[POSITION] = value.name }
  }

  suspend fun setChargingAnimation(value: Boolean) {
    dataStore.edit { it[CHARGING_ANIMATION] = value }
  }

  suspend fun reset() {
    dataStore.edit { it.clear() }
  }

  private suspend fun updateInt(key: androidx.datastore.preferences.core.Preferences.Key<Int>, value: Int) {
    dataStore.edit { it[key] = value }
  }

  private companion object {
    val WIDTH_DP = intPreferencesKey("width_dp")
    val HEIGHT_DP = intPreferencesKey("height_dp")
    val VERTICAL_OFFSET_DP = intPreferencesKey("vertical_offset_dp")
    val POSITION = stringPreferencesKey("position")
    val CHARGING_ANIMATION = booleanPreferencesKey("charging_animation")
  }
}
