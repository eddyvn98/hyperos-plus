package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal enum class AgentSettingsSection(val title: String) {
  ROOT("Cài đặt"),
  GENERAL("Cài đặt chung"),
  CONNECTION("Kết nối DashScope"),
  NOTIFICATIONS("Thông báo"),
  SECURITY("Bảo mật và quyền"),
  STORAGE("Lưu trữ và riêng tư"),
}

@Composable
internal fun AgentSettingsHome(
  model: String, effort: String, theme: String, credentialSaved: Boolean, conversationCount: Int,
  onSelect: (AgentSettingsSection) -> Unit,
) {
  val appearance = when (theme) { "light" -> "Sáng"; "dark" -> "Tối"; else -> "Hệ thống" }
  Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
      AgentSettingsRow(AgentSettingsSection.GENERAL.title, "$appearance · $model · $effort", Icons.Default.Tune,
        onClick = { onSelect(AgentSettingsSection.GENERAL) })
      SettingsDivider()
      AgentSettingsRow(AgentSettingsSection.CONNECTION.title, if (credentialSaved) "Đã lưu cấu hình mã hóa" else "API key và model ảnh",
        Icons.Default.CloudQueue, onClick = { onSelect(AgentSettingsSection.CONNECTION) })
      SettingsDivider()
      AgentSettingsRow(AgentSettingsSection.NOTIFICATIONS.title, "Hộp thư AI, nhắc việc và cảnh báo", Icons.Default.Notifications,
        onClick = { onSelect(AgentSettingsSection.NOTIFICATIONS) })
      SettingsDivider()
      AgentSettingsRow(AgentSettingsSection.SECURITY.title, "Trợ lý, Accessibility và quyền Android", Icons.Default.Security,
        onClick = { onSelect(AgentSettingsSection.SECURITY) })
      SettingsDivider()
      AgentSettingsRow(AgentSettingsSection.STORAGE.title, "$conversationCount/50 hội thoại trên máy", Icons.Default.Storage,
        onClick = { onSelect(AgentSettingsSection.STORAGE) })
    }
  }
}

@Composable
private fun SettingsDivider() {
  HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun AgentSettingsRow(
  title: String, subtitle: String, icon: ImageVector? = null,
  enabled: Boolean = true, onClick: () -> Unit,
) {
  Surface(onClick = onClick, enabled = enabled, color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(12.dp)) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      icon?.let { Icon(it, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
      Icon(Icons.Default.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

@Composable
internal fun AgentSettingsChoice(label: String, selected: Boolean, onClick: () -> Unit) {
  Surface(onClick = onClick, shape = RoundedCornerShape(12.dp),
    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically) {
      Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
      if (selected) Icon(Icons.Default.Check, "Selected") else Spacer(Modifier.size(24.dp))
    }
  }
}

@Composable
internal fun AgentSettingsTopBar(title: String, onBack: () -> Unit) {
  Surface(color = MaterialTheme.colorScheme.background) {
    Column {
      Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") }
        Text(title, Modifier.weight(1f).padding(start = 8.dp),
          style = MaterialTheme.typography.titleLarge)
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
  }
}
