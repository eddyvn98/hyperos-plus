package com.hyperosplus.app.ui.main

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.animation.ValueAnimator
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hyperosplus.app.core.IslandPosition
import com.hyperosplus.app.core.IslandSettings
import com.hyperosplus.app.core.IslandSettingsStore
import com.hyperosplus.app.notification.NotificationIslandBridge
import com.hyperosplus.app.notification.NotificationApps
import com.hyperosplus.app.recovery.RecoveryStore
import com.hyperosplus.app.recovery.RecoveryEnvironment
import com.hyperosplus.app.recovery.RecoveryPreferences
import com.hyperosplus.app.diagnostics.DiagnosticSnapshot
import com.hyperosplus.app.service.IslandForegroundService
import com.hyperosplus.app.service.IslandServiceMode
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun MainScreen() {
  val context = LocalContext.current
  val appContext = context.applicationContext
  val store = remember(appContext) { IslandSettingsStore(appContext) }
  val recoveryStore = remember(appContext) { RecoveryStore(appContext) }
  var recovery by remember { mutableStateOf(recoveryStore.read()) }
  var recoveryEnvironment by remember { mutableStateOf(RecoveryEnvironment.read(appContext)) }
  var recoveryError by remember { mutableStateOf(false) }
  var settingsError by remember { mutableStateOf<String?>(null) }
  val settings by store.settings.collectAsStateWithLifecycle(initialValue = IslandSettings())
  val scope = rememberCoroutineScope()
  val lifecycleOwner = LocalLifecycleOwner.current

  var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(appContext)) }
  var hasNotificationsPermission by remember {
    mutableStateOf(appContext.hasNotificationsPermission())
  }
  val serviceMode by IslandForegroundService.serviceMode.collectAsStateWithLifecycle()
  val isRunning = serviceMode == IslandServiceMode.RUNNING
  val isPreviewing = serviceMode == IslandServiceMode.PREVIEW_ONLY
  androidx.compose.runtime.LaunchedEffect(serviceMode) {
    recovery = recoveryStore.read()
  }
  val listenerConnected by NotificationIslandBridge.connected.collectAsStateWithLifecycle()
  var hasListenerAccess by remember { mutableStateOf(NotificationIslandBridge.hasAccess(appContext)) }

  fun openSystemSettings(intent: android.content.Intent) {
    settingsError = null
    try {
      context.startActivity(intent)
    } catch (_: RuntimeException) {
      settingsError = "This settings page is unavailable on your device. Open Settings manually."
    }
  }

  val overlayLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult(),
  ) {
    hasOverlayPermission = Settings.canDrawOverlays(appContext)
  }
  val notificationsLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    hasNotificationsPermission = granted
  }

  DisposableEffect(lifecycleOwner, appContext) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        hasOverlayPermission = Settings.canDrawOverlays(appContext)
        hasNotificationsPermission = appContext.hasNotificationsPermission()
        hasListenerAccess = NotificationIslandBridge.hasAccess(appContext)
        recovery = recoveryStore.read()
        recoveryEnvironment = RecoveryEnvironment.read(appContext)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  MainScreenContent(
    settings = settings,
    hasOverlayPermission = hasOverlayPermission,
    hasNotificationsPermission = hasNotificationsPermission,
    isRunning = isRunning,
    isPreviewing = isPreviewing,
    notificationSettings = {
      NotificationIslandSettings(
        selected = settings.notificationPackages,
        accessGranted = hasListenerAccess,
        connected = listenerConnected,
        onOpenAccess = {
          openSystemSettings(android.content.Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        },
        onSelect = { pkg, selected ->
          scope.launch { store.setNotificationApp(pkg, selected) }
        },
      )
      MediaIslandSettings(
        enabled = settings.mediaEnabled,
        accessGranted = hasListenerAccess,
        connected = listenerConnected,
        running = isRunning,
        onEnabled = { enabled -> scope.launch { store.setMediaEnabled(enabled) } },
        onShow = { IslandForegroundService.showMedia(appContext) },
      )
      BackgroundCompatibilitySettings(
        recovery = recovery,
        environment = recoveryEnvironment,
        running = isRunning,
        writeFailed = recoveryError,
        onRestart = { value ->
          recoveryError = !recoveryStore.setProcessRecovery(value)
          recovery = recoveryStore.read()
          runCatching { IslandForegroundService.refreshRecoveryPolicy(appContext) }
        },
        onBoot = { value ->
          recoveryError = !recoveryStore.setBootRecovery(value)
          recovery = recoveryStore.read()
        },
        onDisarm = {
          recoveryError = !recoveryStore.setArmed(false)
          recovery = recoveryStore.read()
          runCatching { IslandForegroundService.refreshRecoveryPolicy(appContext) }
        },
        onBatterySettings = {
          openSystemSettings(android.content.Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        },
        onAppSettings = {
          openSystemSettings(android.content.Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${appContext.packageName}")))
        },
      )
    },
    supportSettings = {
      DiagnosticsSettings(
        error = settingsError,
        onCopy = {
          val environment = RecoveryEnvironment.read(appContext)
          val snapshot = DiagnosticSnapshot(
            appVersion = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
              .versionName.orEmpty(),
            apiLevel = Build.VERSION.SDK_INT,
            serviceMode = IslandForegroundService.serviceMode.value.name,
            overlayAllowed = environment.overlayAllowed,
            notificationsAllowed = environment.notificationsAllowed,
            listenerAccess = NotificationIslandBridge.hasAccess(appContext),
            listenerConnected = NotificationIslandBridge.connected.value,
            selectedAppCount = settings.notificationPackages.size,
            mediaEnabled = settings.mediaEnabled,
            processRecovery = recovery.processRecovery,
            bootRecovery = recovery.bootRecovery,
            recoveryArmed = recovery.armed,
            backgroundRestricted = environment.backgroundRestricted,
            batteryExempt = environment.batteryExempt,
            animationsEnabled = ValueAnimator.areAnimatorsEnabled(),
            placement = settings.position.name,
            widthDp = settings.widthDp,
            heightDp = settings.heightDp,
            offsetDp = settings.verticalOffsetDp,
          )
          try {
            appContext.getSystemService(ClipboardManager::class.java)
              .setPrimaryClip(ClipData.newPlainText("HyperOS Plus diagnostics", snapshot.toReport()))
            true
          } catch (_: RuntimeException) {
            false
          }
        },
      )
    },
    onGrantOverlay = {
      val intent = android.content.Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${appContext.packageName}"),
      )
      try {
        settingsError = null
        overlayLauncher.launch(intent)
      } catch (_: RuntimeException) {
        settingsError = "Overlay settings could not be opened. Open Settings manually."
      }
    },
    onGrantNotifications = {
      notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    },
    onStart = { IslandForegroundService.start(appContext) },
    onStop = { IslandForegroundService.stop(appContext) },
    onPreview = { IslandForegroundService.preview(appContext) },
    onChargingAnimationChange = { enabled ->
      scope.launch { store.setChargingAnimation(enabled) }
    },
    onPositionChange = { position ->
      scope.launch { store.setPosition(position) }
    },
    onWidthChange = { width -> scope.launch { store.setWidthDp(width) } },
    onHeightChange = { height -> scope.launch { store.setHeightDp(height) } },
    onVerticalOffsetChange = { offset ->
      scope.launch { store.setVerticalOffsetDp(offset) }
    },
    onReset = {
      recoveryError = !recoveryStore.resetOptions()
      recovery = recoveryStore.read()
      runCatching { IslandForegroundService.refreshRecoveryPolicy(appContext) }
      scope.launch { store.reset() }
    },
  )
}

@Composable
internal fun MainScreenContent(
  settings: IslandSettings = IslandSettings(),
  hasOverlayPermission: Boolean = false,
  hasNotificationsPermission: Boolean = false,
  isRunning: Boolean = false,
  isPreviewing: Boolean = false,
  notificationSettings: @Composable () -> Unit = {},
  supportSettings: @Composable () -> Unit = {},
  onGrantOverlay: () -> Unit = {},
  onGrantNotifications: () -> Unit = {},
  onStart: () -> Unit = {},
  onStop: () -> Unit = {},
  onPreview: () -> Unit = {},
  onChargingAnimationChange: (Boolean) -> Unit = {},
  onPositionChange: (IslandPosition) -> Unit = {},
  onWidthChange: (Int) -> Unit = {},
  onHeightChange: (Int) -> Unit = {},
  onVerticalOffsetChange: (Int) -> Unit = {},
  onReset: () -> Unit = {},
) {
  val canControlIsland = hasOverlayPermission && hasNotificationsPermission

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 32.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      Column(
        modifier = Modifier.padding(top = 20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = "PERSONALIZE YOUR SCREEN",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "HyperIsland",
          style = MaterialTheme.typography.headlineLarge,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "Useful information, right where you need it.",
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      IslandHeroPreview(settings = settings)

      SettingsSection(
        title = "Permissions",
        subtitle = "Step 1: Grant overlay and service notification permissions. Notification Access is optional.",
      ) {
          PermissionItem(
            title = "Display over other apps",
            description = "Shows the island above your other apps.",
            granted = hasOverlayPermission,
            actionLabel = "Grant overlay",
            onGrant = onGrantOverlay,
          )
          PermissionItem(
            title = "Notifications",
            description = "Keeps live activities and alerts visible.",
            granted = hasNotificationsPermission,
            actionLabel = "Grant notifications",
            onGrant = onGrantNotifications,
          )
      }

      SettingsSection(
        title = "Island controls",
        subtitle = if (canControlIsland) {
          "Step 2: Start the island or use the temporary test preview."
        } else {
          "Grant both permissions to start the island and use test preview."
        },
      ) {
          StatusPill(
            text = when {
              isRunning -> "Running"
              isPreviewing -> "Previewing"
              else -> "Stopped"
            },
            positive = isRunning,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Button(
              onClick = onStart,
              enabled = canControlIsland && !isRunning,
              modifier = Modifier.weight(1f),
            ) {
              Text("Start island")
            }
            OutlinedButton(
              onClick = onStop,
              enabled = isRunning || isPreviewing,
              modifier = Modifier.weight(1f),
            ) {
              Text("Stop island")
            }
          }
          OutlinedButton(
            onClick = onPreview,
            enabled = canControlIsland,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Test preview")
          }
      }

      SettingsSection(
        title = "Appearance",
        subtitle = "Step 3: Adjust placement and size. Optional features are below.",
      ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .toggleable(
                value = settings.chargingAnimation,
                role = Role.Switch,
                onValueChange = onChargingAnimationChange,
              )
              .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Charging animation",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = "Animate charging progress inside the island.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = settings.chargingAnimation,
              onCheckedChange = null,
            )
          }

          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = "Island position",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Camera area is experimental on some devices.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              FilterChip(
                selected = settings.position == IslandPosition.CAMERA_AREA,
                onClick = { onPositionChange(IslandPosition.CAMERA_AREA) },
                label = { Text("Camera area") },
                modifier = Modifier.weight(1f),
              )
              FilterChip(
                selected = settings.position == IslandPosition.BELOW_STATUS_BAR,
                onClick = { onPositionChange(IslandPosition.BELOW_STATUS_BAR) },
                label = { Text("Below status bar") },
                modifier = Modifier.weight(1f),
              )
            }
          }

          DimensionSlider(
            title = "Width",
            value = settings.widthDp,
            valueRange = 120f..260f,
            steps = 139,
            onValueChange = onWidthChange,
          )
          DimensionSlider(
            title = "Height",
            value = settings.heightDp,
            valueRange = 28f..56f,
            steps = 27,
            onValueChange = onHeightChange,
          )
          DimensionSlider(
            title = "Vertical offset",
            value = settings.verticalOffsetDp,
            valueRange = 0f..32f,
            steps = 31,
            onValueChange = onVerticalOffsetChange,
          )
      }

      notificationSettings()
      supportSettings()

      OutlinedButton(
        onClick = onReset,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text("Reset defaults")
      }
      Text(
        text = "Reset clears appearance, notification selections, media and recovery opt-ins. Android permissions are managed in system settings.",
        modifier = Modifier.align(Alignment.CenterHorizontally),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun IslandHeroPreview(settings: IslandSettings) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(28.dp),
    shadowElevation = 4.dp,
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(280.dp)
        .background(
          Brush.linearGradient(
            colors = listOf(
              Color(0xFF101416),
              Color(0xFF1C2A28),
              Color(0xFF252436),
            ),
          ),
        ),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "9:41",
          color = Color.White,
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "5G   100%",
          color = Color.White.copy(alpha = 0.9f),
          style = MaterialTheme.typography.labelMedium,
        )
      }

      val topOffset = when (settings.position) {
        IslandPosition.CAMERA_AREA -> 48
        IslandPosition.BELOW_STATUS_BAR -> 72
      } + settings.verticalOffsetDp
      Row(
        modifier = Modifier
          .align(Alignment.TopCenter)
          .padding(top = topOffset.dp)
          .width(settings.widthDp.dp)
          .height(settings.heightDp.dp)
          .border(
            width = 1.dp,
            brush = Brush.linearGradient(
              colors = listOf(
                Color.White.copy(alpha = 0.22f),
                Color(0xFF66E39A).copy(alpha = 0.32f),
                Color.White.copy(alpha = 0.08f),
              ),
            ),
            shape = CircleShape,
          )
          .background(
            Brush.horizontalGradient(
              colors = listOf(Color(0xF20B1110), Color(0xE6141B1D)),
            ),
            CircleShape,
          )
          .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Box(
          modifier = Modifier
            .size(7.dp)
            .background(Color(0xFF66E39A), CircleShape),
        )
        Text(
          text = if (settings.chargingAnimation) "  Charging  82%" else "  HyperIsland",
          color = Color.White,
          style = MaterialTheme.typography.labelMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Column(
        modifier = Modifier
          .align(Alignment.BottomStart)
          .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = "LIVE PREVIEW",
          color = Color.White.copy(alpha = 0.65f),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "A little island. A lot more useful.",
          color = Color.White,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

@Composable
private fun SettingsSection(
  title: String,
  subtitle: String,
  content: @Composable () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = { content() },
      )
    }
  }
}

@Composable
private fun PermissionItem(
  title: String,
  description: String,
  granted: Boolean,
  actionLabel: String,
  onGrant: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = if (granted) "Allowed" else "Required",
        style = MaterialTheme.typography.labelMedium,
        color = if (granted) Color(0xFF278552) else MaterialTheme.colorScheme.error,
        fontWeight = FontWeight.Bold,
      )
    }
    if (granted) {
      StatusPill(text = "Ready", positive = true)
    } else {
      OutlinedButton(onClick = onGrant) {
        Text(actionLabel)
      }
    }
  }
}

@Composable
private fun StatusPill(text: String, positive: Boolean) {
  Surface(
    shape = CircleShape,
    color = if (positive) {
      Color(0xFFDCF8E7)
    } else {
      MaterialTheme.colorScheme.surfaceVariant
    },
  ) {
    Text(
      text = text,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
      style = MaterialTheme.typography.labelMedium,
      color = if (positive) Color(0xFF17663A) else MaterialTheme.colorScheme.onSurfaceVariant,
      fontWeight = FontWeight.Bold,
    )
  }
}

@Composable
private fun DimensionSlider(
  title: String,
  value: Int,
  valueRange: ClosedFloatingPointRange<Float>,
  steps: Int,
  onValueChange: (Int) -> Unit,
) {
  var displayedValue by remember { mutableFloatStateOf(value.toFloat()) }
  LaunchedEffect(value) {
    displayedValue = value.toFloat()
  }

  Column {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
      ) {
        Text(
          text = "${displayedValue.roundToInt()} dp",
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
      }
    }
    Slider(
      value = displayedValue,
      onValueChange = { displayedValue = it },
      onValueChangeFinished = { onValueChange(displayedValue.roundToInt()) },
      valueRange = valueRange,
      steps = steps,
    )
  }
}

private fun Context.hasNotificationsPermission(): Boolean =
  ContextCompat.checkSelfPermission(
    this,
    Manifest.permission.POST_NOTIFICATIONS,
  ) == PackageManager.PERMISSION_GRANTED

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun MainScreenPreview() {
  HyperOSPlusTheme {
    MainScreenContent(
      hasOverlayPermission = true,
      hasNotificationsPermission = true,
    )
  }
}

@Composable
private fun NotificationIslandSettings(
  selected: Set<String>,
  accessGranted: Boolean,
  connected: Boolean,
  onOpenAccess: () -> Unit,
  onSelect: (String, Boolean) -> Unit,
) {
  SettingsSection(
    title = "Notification Island",
    subtitle = "Optional. Only selected apps appear while the island is running.",
  ) {
    Text(
      text = "Shows app name and New only. No sender, message text, history, or network transfer.",
      style = MaterialTheme.typography.bodyMedium,
    )
    PermissionItem(
      title = "Notification access",
      description = when {
        !accessGranted -> "Android grants access to notifications; select apps below to limit what is displayed."
        connected -> "Listener connected"
        else -> "Access granted; waiting for Android to connect the listener."
      },
      granted = accessGranted,
      actionLabel = "Open settings",
      onGrant = onOpenAccess,
    )
    if (accessGranted) {
      OutlinedButton(onClick = onOpenAccess, modifier = Modifier.fillMaxWidth()) {
        Text("Manage notification access")
      }
    }
    NotificationApps.labels.forEach { (pkg, label) ->
      Row(
        modifier = Modifier.fillMaxWidth().toggleable(
          value = pkg in selected,
          role = Role.Switch,
          onValueChange = { onSelect(pkg, it) },
        ).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = pkg in selected, onCheckedChange = null)
      }
    }
    Text("Reset defaults clears the selected apps.", style = MaterialTheme.typography.bodySmall)
  }
}

@Composable
private fun MediaIslandSettings(
  enabled: Boolean,
  accessGranted: Boolean,
  connected: Boolean,
  running: Boolean,
  onEnabled: (Boolean) -> Unit,
  onShow: () -> Unit,
) {
  SettingsSection(
    title = "Media Island",
    subtitle = "Optional now-playing controls below the status bar.",
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().toggleable(
        value = enabled, role = Role.Switch, onValueChange = onEnabled,
      ).padding(vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("Show media controls", modifier = Modifier.weight(1f))
      Switch(checked = enabled, onCheckedChange = null)
    }
    Text(
      text = "Shows the current track and artist only while the island is running and unlocked. " +
        "Uses Notification Access. No playback history or network transfer.",
      style = MaterialTheme.typography.bodyMedium,
    )
    OutlinedButton(
      onClick = onShow,
      enabled = enabled && accessGranted && connected && running,
      modifier = Modifier.fillMaxWidth(),
    ) { Text("Show current media") }
    if (enabled && (!accessGranted || !connected)) {
      Text("Grant Notification Access above and wait for the listener to connect.",
        style = MaterialTheme.typography.bodySmall)
    }
  }
}

@Composable
private fun BackgroundCompatibilitySettings(
  recovery: RecoveryPreferences,
  environment: RecoveryEnvironment,
  running: Boolean,
  writeFailed: Boolean,
  onRestart: (Boolean) -> Unit,
  onBoot: (Boolean) -> Unit,
  onDisarm: () -> Unit,
  onBatterySettings: () -> Unit,
  onAppSettings: () -> Unit,
) {
  SettingsSection(
    title = "Background compatibility",
    subtitle = "Optional recovery. HyperOS may still stop background apps.",
  ) {
    fun label(value: Boolean) = if (value) "Yes" else "No"
    Text(
      text = "Service running: ${label(running)}\n" +
        "Recovery armed: ${label(recovery.armed)}\n" +
        "Android background restricted: ${label(environment.backgroundRestricted)}\n" +
        "Battery optimization exemption: ${label(environment.batteryExempt)}",
      style = MaterialTheme.typography.bodyMedium,
    )
    RecoverySwitch("Resume if Android restarts the service", recovery.processRecovery, onRestart)
    RecoverySwitch("Resume after device reboot", recovery.bootRecovery, onBoot)
    Text(
      "Both options require an explicit Start first. Stop disarms recovery. " +
        "Preview never arms it. Android or HyperOS may refuse recovery. " +
        "No watchdog or automatic battery-setting changes are used.",
      style = MaterialTheme.typography.bodySmall,
    )
    if (!running && recovery.armed) {
      OutlinedButton(onClick = onDisarm, modifier = Modifier.fillMaxWidth()) {
        Text("Disarm recovery")
      }
    }
    if (writeFailed) Text("Could not save recovery settings.", color = MaterialTheme.colorScheme.error)
    OutlinedButton(onClick = onBatterySettings, modifier = Modifier.fillMaxWidth()) {
      Text("Battery optimization settings")
    }
    OutlinedButton(onClick = onAppSettings, modifier = Modifier.fillMaxWidth()) {
      Text("App settings")
    }
    Text(
      "On HyperOS, review Battery saver and Autostart in system app settings if needed. " +
        "These are user-controlled settings; Android status does not prove PowerKeeper will keep the app alive.",
      style = MaterialTheme.typography.bodySmall,
    )
  }
}

@Composable
private fun RecoverySwitch(label: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth().toggleable(
      value = enabled, role = Role.Switch, onValueChange = onChange,
    ).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, modifier = Modifier.weight(1f))
    Switch(checked = enabled, onCheckedChange = null)
  }
}

@Composable
private fun DiagnosticsSettings(error: String?, onCopy: () -> Boolean) {
  var copied by remember { mutableStateOf<Boolean?>(null) }
  SettingsSection(
    title = "About & diagnostics",
    subtitle = "HyperOS Plus is an independent Android companion, not an official Xiaomi feature.",
  ) {
    Text(
      "Release candidate for Android 13 / Redmi K40. " +
        "No Internet permission, root, or ROM modification. Optional media and notification features use Android Notification Access.",
      style = MaterialTheme.typography.bodyMedium,
    )
    if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
    OutlinedButton(
      onClick = { copied = onCopy() },
      modifier = Modifier.fillMaxWidth(),
    ) { Text("Copy diagnostics") }
    copied?.let {
      Text(
        if (it) "Diagnostics copied. Review before sharing." else "Could not copy diagnostics.",
        color = if (it) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
      )
    }
    Text(
      "Includes version, Android API, permission flags and island settings only. " +
        "No device ID, account, app selection names, notification text, track title or logs.",
      style = MaterialTheme.typography.bodySmall,
    )
  }
}
