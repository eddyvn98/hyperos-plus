package com.hyperosplus.app.quicktools

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hyperosplus.app.R
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme

class QuickToolsActivity : ComponentActivity() {
  private lateinit var repository: QuickToolsRepository
  private var apps by mutableStateOf<List<LaunchableApp>>(emptyList())
  private var favorites by mutableStateOf<List<String>>(emptyList())
  private var editing by mutableStateOf(false)
  private var query by mutableStateOf("")
  private var message by mutableStateOf<String?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    repository = QuickToolsRepository(this)
    enableEdgeToEdge()
    setContent {
      HyperOSPlusTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          ToolsScreen()
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    refreshApps()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    editing = false
    query = ""
    message = null
  }

  private fun refreshApps() {
    try {
      apps = repository.apps()
      favorites = repository.favorites(apps.map { it.id }.toSet())
    } catch (_: RuntimeException) {
      apps = emptyList()
      favorites = emptyList()
      message = "Could not load launchable apps. Try reopening Tools."
    }
  }

  private fun save(ids: List<String>) {
    val available = apps.map { it.id }.toSet()
    if (repository.save(ids, available)) {
      favorites = repository.favorites(available)
      message = null
    } else {
      message = "Could not save favorites."
    }
  }

  private fun addTile() {
    try {
      getSystemService(StatusBarManager::class.java).requestAddTileService(
        ComponentName(this, QuickToolsTile::class.java),
        getString(R.string.quick_tools_tile),
        Icon.createWithResource(this, R.drawable.ic_quick_tools),
        mainExecutor,
      ) { result ->
        message = when (result) {
          StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Quick Tools tile added."
          StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Quick Tools tile already added."
          StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> "Tile not added. You can add it manually in Quick Settings edit."
          else -> "Open Quick Settings edit and look for Quick Tools."
        }
      }
    } catch (_: RuntimeException) {
      message = "Open Quick Settings edit and look for Quick Tools."
    }
  }

  private fun openSetting(action: String) {
    try {
      startActivity(Intent(action))
    } catch (_: RuntimeException) {
      message = "This settings page is unavailable on your device."
    }
  }

  @Composable
  private fun ToolsScreen() {
    BackHandler(editing) { editing = false; query = "" }
    Scaffold { padding ->
      LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          Column(modifier = Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("HYPEROS PLUS", style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary)
            Text(if (editing) "Choose favorites" else "Quick Tools", style = MaterialTheme.typography.headlineLarge)
            Text(if (editing) "Select up to 8 apps. Changes are saved locally."
              else "Open favorite apps and system settings in two taps.",
              style = MaterialTheme.typography.bodyMedium)
          }
        }
        if (editing) {
          item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically) {
              Text("${favorites.size}/${FavoritePolicy.MAX_FAVORITES} selected")
              Button(onClick = { editing = false; query = "" }) { Text("Done") }
            }
          }
          item {
            OutlinedTextField(
              value = query, onValueChange = { query = it.take(120) },
              label = { Text("Find an app") }, singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
          items(apps.filter { it.label.contains(query, ignoreCase = true) }, key = { it.id }) { app ->
            val selected = app.id in favorites
            OutlinedButton(
              modifier = Modifier.fillMaxWidth(),
              enabled = selected || favorites.size < FavoritePolicy.MAX_FAVORITES,
              onClick = { save(FavoritePolicy.toggle(favorites, app.id, apps.map { it.id }.toSet())) },
            ) {
              Text(if (selected) "Remove  " else "Add  ")
              Text(app.label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        } else {
          item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(onClick = { editing = true }, modifier = Modifier.weight(1f)) { Text("Edit favorites") }
              OutlinedButton(onClick = ::addTile, modifier = Modifier.weight(1f)) { Text("Add QS tile") }
            }
          }
          if (favorites.isEmpty()) item {
            Text("No favorites yet. Choose the apps you want to open quickly.")
          }
          items(favorites, key = { it }) { id ->
            val app = apps.firstOrNull { it.id == id }
            if (app != null) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Button(
                  modifier = Modifier.weight(1f),
                  onClick = {
                    if (repository.launch(this@QuickToolsActivity, id)) finish()
                    else { refreshApps(); message = "App is no longer available or cannot be opened." }
                  },
                ) { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                OutlinedButton(enabled = favorites.indexOf(id) > 0,
                  onClick = { save(FavoritePolicy.move(favorites, id, -1)) }) { Text("Up") }
                OutlinedButton(enabled = favorites.indexOf(id) < favorites.lastIndex,
                  onClick = { save(FavoritePolicy.move(favorites, id, 1)) }) { Text("Down") }
              }
            }
          }
          item {
            Text("System shortcuts", style = MaterialTheme.typography.titleLarge)
          }
          items(listOf(
            "Wi-Fi" to Settings.ACTION_WIFI_SETTINGS,
            "Bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
            "Sound" to Settings.ACTION_SOUND_SETTINGS,
            "Display" to Settings.ACTION_DISPLAY_SETTINGS,
            "Battery saver" to Settings.ACTION_BATTERY_SAVER_SETTINGS,
          )) { (label, action) ->
            OutlinedButton(onClick = { openSetting(action) }, modifier = Modifier.fillMaxWidth()) {
              Text(label)
            }
          }
          item {
            Text("No overlay, notification access or background monitoring. " +
              "Quick Settings availability depends on Android and HyperOS.",
              style = MaterialTheme.typography.bodySmall)
          }
        }
        item {
          message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
          Box(Modifier.padding(bottom = 20.dp))
        }
      }
    }
  }
}
