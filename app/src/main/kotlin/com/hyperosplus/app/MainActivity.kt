package com.hyperosplus.app

import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.hyperosplus.app.service.IslandForegroundService
import com.hyperosplus.app.service.IslandServiceMode
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge()
    setContent {
      HyperOSPlusTheme { Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { MainNavigation() } }
    }
  }

  override fun onResume() {
    super.onResume()
    if (
      !Settings.canDrawOverlays(this) &&
      IslandForegroundService.serviceMode.value != IslandServiceMode.STOPPED
    ) {
      IslandForegroundService.stop(this)
    }
  }
}
