package com.hyperosplus.app.context

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.hyperosplus.app.ai.AssistantActivity
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme

class ContextSettingsActivity : ComponentActivity() {
  private lateinit var prefs: ContextPrefs
  private var selected by mutableStateOf<Set<String>>(emptySet())
  private var screenshot by mutableStateOf(false)
  private var status by mutableStateOf("")
  private var consent by mutableStateOf<String?>(null)
  private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
    status = if (mediaAllowed()) "Đã cấp quyền ảnh. Bật gợi ý nếu muốn." else "Chưa cấp quyền ảnh."
    refresh()
  }
  private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null && uri.scheme == "content") {
      val share = Intent(this, AssistantActivity::class.java).setAction(Intent.ACTION_SEND).setType("image/*")
        .putExtra(Intent.EXTRA_STREAM, uri).putExtra("image_task", intent.getStringExtra("image_task").orEmpty()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .setClipData(android.content.ClipData.newRawUri("Ảnh đã chọn", uri))
      runCatching { startActivity(share); finish() }.onFailure { status = "Không mở được ảnh." }
    }
  }
  private fun mediaAllowed() = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
  private fun refresh() { selected = prefs.apps(); screenshot = prefs.screenshots() }
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    prefs = ContextPrefs(this); refresh(); enableEdgeToEdge()
    setContent { HyperOSPlusTheme { Screen() } }
    if (savedInstanceState == null && intent.getBooleanExtra("choose_image", false)) picker.launch("image/*")
  }
  override fun onResume() { super.onResume(); refresh() }
  @Composable private fun Screen() {
    val connected by ContextSession.connected.collectAsState()
    Scaffold { padding ->
      Column(Modifier.fillMaxSize().padding(padding).padding(20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TextButton(onClick = { finish() }) { Text("Quay lại") }
        Text("Trợ lý theo ngữ cảnh", style = MaterialTheme.typography.headlineMedium)
        Text("Nút AI xuất hiện trong app bạn chọn. Chỉ đọc nội dung khi bấm công cụ và xem trước khi gửi DashScope.")
        Text(if (connected) "Context Assistant đã kết nối" else "Chưa bật Context Assistant")
        OutlinedButton(onClick = { runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }) { Text("Bật Context Assistant") }
        ContextPolicy.apps.forEach { (pkg, label) ->
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label)
            Switch(checked = pkg in selected, onCheckedChange = {
              if (it) consent = pkg else { if (!prefs.setApp(pkg, false)) status = "Không lưu được quyền."; refresh() }
            })
          }
        }
        HorizontalDivider()
        Text("Gợi ý sau khi chụp màn hình", style = MaterialTheme.typography.titleLarge)
        Text("Chỉ quan sát metadata ảnh mới trong thư mục Screenshots khi app đã chọn đang hoạt động. Không tự đọc ảnh. HyperOS có thể không báo thay đổi MediaStore.")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("Bật gợi ý")
          Switch(checked = screenshot, onCheckedChange = {
            if (it && !mediaAllowed()) permissions.launch(arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.POST_NOTIFICATIONS))
            else { if (!prefs.setScreenshots(it)) status = "Không lưu được quyền."; refresh() }
          })
        }
        OutlinedButton(onClick = { permissions.launch(arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.POST_NOTIFICATIONS)) }) { Text("Quyền ảnh và thông báo") }
        Button(onClick = { picker.launch("image/*") }) { Text("Chọn ảnh để xử lý") }
        Text("Không đọc app ngân hàng, crypto hoặc ứng dụng chưa được chọn. Với nội dung công việc, chỉ gửi dữ liệu được tổ chức cho phép.", style = MaterialTheme.typography.bodySmall)
        if (status.isNotBlank()) Text(status)
      }
    }
    consent?.let { pkg ->
      AlertDialog(onDismissRequest = { consent = null }, title = { Text("Cho phép trợ lý trong ${ContextPolicy.apps[pkg]}?") },
        text = { Text("Ghi nhớ quyền hiển thị nút hỗ trợ và đọc văn bản hiển thị sau khi bạn bấm. Không tự gửi nội dung lên mạng. Có thể tắt bất cứ lúc nào.") },
        confirmButton = { TextButton(onClick = {
          if (!prefs.setApp(pkg, true)) status = "Không lưu được quyền."
          refresh(); consent = null
        }) { Text("Cho phép và nhớ") } },
        dismissButton = { TextButton(onClick = { consent = null }) { Text("Hủy") } })
    }
  }
}
