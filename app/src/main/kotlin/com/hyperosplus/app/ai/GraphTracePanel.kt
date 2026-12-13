package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable internal fun GraphTracePanel(trace:GraphTrace){
  var expanded by remember{mutableStateOf(false)}
  AgentSettingsGroup{
    Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
      Text("Mimi · "+trace.spent+"/"+trace.budget+" ngân sách công cụ",style=MaterialTheme.typography.titleSmall)
      if(trace.pending.isNotEmpty())Text("Đang xử lý: "+trace.pending.joinToString(", "),style=MaterialTheme.typography.bodySmall)
      Text(trace.usage.label(),style=MaterialTheme.typography.bodySmall)
      if(trace.steps.isNotEmpty()){
        TextButton(onClick={expanded=!expanded}){Text(if(expanded)"Ẩn tiến độ" else "Xem "+trace.steps.size+" bước")}
        if(expanded)trace.steps.forEach{Text(it,style=MaterialTheme.typography.bodySmall)}
      }
    }
  }
}
