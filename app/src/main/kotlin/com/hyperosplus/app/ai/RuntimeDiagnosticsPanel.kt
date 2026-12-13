package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable internal fun RuntimeDiagnosticsPanel(){
  val ctx=LocalContext.current
  val scope=rememberCoroutineScope()
  var samples by remember{mutableStateOf(emptyList<RuntimeSample>())}
  var enabled by remember{mutableStateOf(RuntimeDiagnostics.enabled(ctx))}
  var expanded by remember{mutableStateOf(false)}
  var notice by remember{mutableStateOf("")}
  var revision by remember{mutableIntStateOf(0)}
  LaunchedEffect(expanded,revision){
    if(expanded){
      try{samples=withContext(Dispatchers.IO){RuntimeDiagnostics.list(ctx)};notice=""}
      catch(e:CancellationException){throw e}catch(_:Exception){notice="Không đọc được thống kê."}
    }
  }
  AgentSettingsGroup{
    Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
      Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
          Text("Hiệu năng Mimi",style=MaterialTheme.typography.titleMedium)
          Text("Đo thời gian, usage và lỗi của runtime chat nền; không ghi nội dung.",style=MaterialTheme.typography.bodySmall)
        }
        Switch(enabled,{value->scope.launch{
          try{withContext(Dispatchers.IO){RuntimeDiagnostics.setEnabled(ctx,value)};enabled=value}
          catch(e:CancellationException){throw e}catch(_:Exception){notice="Chưa đổi được cài đặt."}
        }})
      }
      TextButton(onClick={expanded=!expanded}){Text(if(expanded)"Ẩn thống kê" else "Xem thống kê")}
      if(expanded){
        val ok=samples.count{it.status=="OK"}
        val first=samples.mapNotNull{it.firstTextMs}.sorted()
        val completed=samples.filter{it.status=="OK"}.map{it.elapsedMs}.sorted()
        Text("$ok/"+samples.size+" lượt hoàn thành")
        if(first.isNotEmpty())Text("Trung vị phản hồi đầu: "+(first[first.size/2]/1000.0)+" giây")
        if(completed.isNotEmpty())Text("Trung vị hoàn thành: "+(completed[completed.size/2]/1000.0)+" giây")
        Text(samples.sumOf{it.calls.toLong()}.toString()+" lượt API · "+samples.sumOf{it.tokens}.toString()+" token có usage")
        Text("Thiếu usage: "+samples.sumOf{(it.calls-it.reported).toLong()}+" lượt API. Không phải hóa đơn. Không gồm tác vụ trực tiếp Activity hoặc Worker định kỳ.",style=MaterialTheme.typography.labelSmall)
        samples.groupBy{it.route}.forEach{(route,items)->
          Text((AgentRoute.entries.firstOrNull{it.name==route}?.label?:route)+" · "+items.size+" lượt · "+items.count{it.status!="OK"}+" chưa xong",style=MaterialTheme.typography.bodySmall)
        }
        samples.takeLast(8).asReversed().forEach{s->
          Text(s.model+" · "+s.status+" · "+(s.elapsedMs/1000.0)+"s · "+s.calls+" API",style=MaterialTheme.typography.labelSmall)
        }
        Row{
          TextButton(onClick={revision++}){Text("Làm mới")}
          TextButton(onClick={scope.launch{
            try{withContext(Dispatchers.IO){RuntimeDiagnostics.clear(ctx)};revision++}
            catch(e:CancellationException){throw e}catch(_:Exception){notice="Chưa xóa được."}
          }}){Text("Xóa thống kê")}
        }
      }
      if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.labelSmall)
    }
  }
}
