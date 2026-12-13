package com.hyperosplus.app.ai

import androidx.compose.foundation.BorderStroke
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
  MEMORY("Bộ nhớ"),
  STORAGE("Lưu trữ và riêng tư"),
}

@Composable
internal fun AgentSettingsHome(
  model: String, effort: String, theme: String, credentialSaved: Boolean, conversationCount: Int,
  onSelect: (AgentSettingsSection) -> Unit,
) {
  AgentSettingsGroup {
    AgentSettingsRow(AgentSettingsSection.GENERAL.title, "", Icons.Default.Settings,
      onClick = { onSelect(AgentSettingsSection.GENERAL) })
    SettingsDivider()
    AgentSettingsRow(AgentSettingsSection.CONNECTION.title, "", Icons.Default.CloudQueue,
      onClick = { onSelect(AgentSettingsSection.CONNECTION) })
    SettingsDivider()
    AgentSettingsRow(AgentSettingsSection.NOTIFICATIONS.title, "", Icons.Default.Notifications,
      onClick = { onSelect(AgentSettingsSection.NOTIFICATIONS) })
    SettingsDivider()
    AgentSettingsRow(AgentSettingsSection.SECURITY.title, "", Icons.Default.Security,
      onClick = { onSelect(AgentSettingsSection.SECURITY) })
    SettingsDivider()
    AgentSettingsRow(AgentSettingsSection.MEMORY.title, "", Icons.Default.Psychology,
      onClick = { onSelect(AgentSettingsSection.MEMORY) })
    SettingsDivider()
    AgentSettingsRow(AgentSettingsSection.STORAGE.title, "", Icons.Default.Storage,
      onClick = { onSelect(AgentSettingsSection.STORAGE) })
  }
}

@Composable
internal fun AgentSettingsGroup(content: @Composable ColumnScope.() -> Unit) {
  Surface(shape = RoundedCornerShape(24.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    color = MaterialTheme.colorScheme.surface) {
    Column(Modifier.fillMaxWidth(), content = content)
  }
}

@Composable
internal fun SettingsDivider() {
  HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun AgentSettingsRow(
  title: String, subtitle: String, icon: ImageVector? = null,
  enabled: Boolean = true, onClick: () -> Unit,
) {
  Surface(onClick = onClick, enabled = enabled, color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(12.dp)) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      icon?.let { Icon(it, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        Text(title, Modifier.weight(1f),textAlign=androidx.compose.ui.text.style.TextAlign.Center,
          style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.size(48.dp))
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
  }
}

@Composable
internal fun AgentSettingValue(title: String, value: String, enabled: Boolean = true, onClick: () -> Unit) {
  Surface(onClick = onClick, enabled = enabled, color = MaterialTheme.colorScheme.surface) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(title, Modifier.weight(1.15f), style = MaterialTheme.typography.bodyLarge)
      Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
        textAlign = androidx.compose.ui.text.style.TextAlign.End,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
