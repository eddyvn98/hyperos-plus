package com.hyperosplus.app.memory

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.hyperosplus.app.ai.AgentSettingsGroup
import com.hyperosplus.app.ai.AgentSettingsRow
import com.hyperosplus.app.ai.SettingsDivider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun MemorySettings() {
  val ctx = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  var state by remember { mutableStateOf<MemoryState?>(null) }
  var error by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  var filter by remember { mutableStateOf<MemoryKind?>(null) }
  var visible by remember(query,filter){mutableStateOf(40)}
  var filterMenu by remember { mutableStateOf(false) }
  var kindMenu by remember { mutableStateOf(false) }
  var advanced by remember { mutableStateOf(false) }
  var edit by remember { mutableStateOf(false) }
  var editing by remember { mutableStateOf<MemoryEntry?>(null) }
  var kind by remember { mutableStateOf(MemoryKind.PERSONAL) }
  var topic by remember { mutableStateOf("") }
  var body by remember { mutableStateOf("") }
  var remove by remember { mutableStateOf<MemoryEntry?>(null) }
  var clear by remember { mutableStateOf(false) }
  fun perform(block: suspend () -> MemoryState) {
    if (busy) return
    busy=true; error=""
    scope.launch {
      try { state=block() }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { error="Không đọc/lưu được bộ nhớ hoặc nội dung không phù hợp. Dữ liệu cũ không bị ghi đè." }
      finally { busy=false }
    }
  }
  val changes by MemoryEngine.changes.collectAsState()
  LaunchedEffect(changes) {
    try { state=MemoryEngine.load(ctx) }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { error="Không mở được kho ký ức mã hóa. Không tự tạo kho thay thế." }
  }
  val current=state
  if (current==null) { Text(error.ifBlank { "Đang mở bộ nhớ…" }); return }
  AgentSettingsGroup {
    Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
      Text("Dùng bộ nhớ",Modifier.weight(1f))
      Switch(current.enabled,{ value -> perform { MemoryEngine.settings(ctx,value,current.automatic) } },enabled=!busy)
    }
    SettingsDivider()
    Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text("Tự ghi nhớ")
        Text("Ghi nhớ theo hàng đợi sau câu trả lời; có thể thêm lời gọi DashScope và phát sinh phí.",style=MaterialTheme.typography.bodySmall)
      }
      Switch(current.automatic,{ value -> perform { MemoryEngine.settings(ctx,current.enabled,value) } },enabled=current.enabled&&!busy)
    }
    SettingsDivider()
    AgentSettingsRow("Nâng cao",if(advanced)"Thu gọn" else "Kiến thức AI, tìm theo ngữ nghĩa",onClick={advanced=!advanced})
    if(advanced){
    SettingsDivider()
    Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) { Text("Tích lũy kiến thức AI"); Text("Ghi chú từ câu trả lời, luôn đánh dấu chưa kiểm chứng.",style=MaterialTheme.typography.bodySmall) }
      Switch(current.learnKnowledge,{ value -> perform { MemoryEngine.settings(ctx,current.enabled,current.automatic,value) } },enabled=current.enabled&&current.automatic&&!busy)
    }
    SettingsDivider()
    Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) { Text("Tìm theo ngữ nghĩa"); Text("Gửi truy vấn và tối đa 9 ký ức chưa lập chỉ mục tới DashScope để tạo vector. Có thể tính phí.",style=MaterialTheme.typography.bodySmall) }
      Switch(current.semantic,{ value -> perform { MemoryEngine.settings(ctx,current.enabled,current.automatic,semantic=value) } },enabled=current.enabled&&!busy)
    }
    }
  }
  Text("Ký ức được mã hóa trên máy. Khi bật, phần liên quan có thể gửi tới DashScope trong yêu cầu mới. Tắt không xóa ký ức. Không tự nhập hội thoại cũ, email hay màn hình.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
    Text("Ký ức · "+current.entries.size,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
    TextButton(enabled=current.enabled&&!busy,onClick={ editing=null; kind=MemoryKind.PERSONAL;topic="";body="";edit=true }) { Text("Thêm") }
  }
  OutlinedTextField(query,{query=it.take(120)},placeholder={Text("Tìm ký ức")},singleLine=true,modifier=Modifier.fillMaxWidth())
  Box {
    TextButton(onClick={filterMenu=true}){Text((filter?.label?:"Tất cả loại")+" ▾")}
    DropdownMenu(expanded=filterMenu,onDismissRequest={filterMenu=false}){
      DropdownMenuItem(text={Text("Tất cả loại")},onClick={filter=null;filterMenu=false})
      MemoryKind.entries.forEach{k->DropdownMenuItem(text={Text(k.label)},onClick={filter=k;filterMenu=false})}
    }
  }
  val matches=current.entries.filter { (filter==null || it.kind==filter) &&
    MemoryPolicy.normalize(it.topic+" "+it.text).contains(MemoryPolicy.normalize(query)) }
  if(matches.isEmpty()) Text("Chưa có ký ức phù hợp.",color=MaterialTheme.colorScheme.onSurfaceVariant)
  else AgentSettingsGroup {
    matches.take(visible).forEachIndexed { index,e ->
      if(index>0) SettingsDivider()
      AgentSettingsRow(e.topic,e.kind.label+(if(e.source.startsWith("ai:"))" · Chưa kiểm chứng" else "")+" · "+e.text,enabled=!busy,onClick={
        editing=e;kind=e.kind;topic=e.topic;body=e.text;edit=true
      })
    }
  }
  if(matches.size>visible)TextButton(onClick={visible+=40}){Text("Xem thêm ký ức")}
  TextButton(enabled=!busy&&current.entries.isNotEmpty(),onClick={clear=true}) {
    Text("Xóa toàn bộ ký ức",color=MaterialTheme.colorScheme.error)
  }
  if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
  if(edit) AlertDialog(onDismissRequest={edit=false},title={Text(if(editing==null)"Thêm ký ức" else "Xem / sửa ký ức")},
    text={
      Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Box {
          TextButton(onClick={kindMenu=true}){Text("Loại: "+kind.label+" ▾")}
          DropdownMenu(expanded=kindMenu,onDismissRequest={kindMenu=false}){MemoryKind.entries.forEach{k->DropdownMenuItem(text={Text(k.label)},onClick={kind=k;kindMenu=false})}}
        }
        OutlinedTextField(topic,{topic=it.take(80)},label={Text("Chủ đề")})
        OutlinedTextField(body,{body=it.take(600)},label={Text("Nội dung")},minLines=3)
        editing?.let { Text(if(it.manual)"Nguồn: bạn đã lưu" else if(it.source.startsWith("ai:"))"Nguồn: câu trả lời AI, chưa kiểm chứng" else "Nguồn: "+it.source.substringBefore(':')+
          " · "+if(it.evidence.isBlank())"thao tác đã ghi nhận" else "phát biểu của bạn",style=MaterialTheme.typography.bodySmall) }
        if(editing!=null) TextButton(onClick={remove=editing;edit=false}) { Text("Xóa ký ức này",color=MaterialTheme.colorScheme.error) }
      }
    },confirmButton={TextButton(enabled=current.enabled&&!busy&&topic.isNotBlank()&&body.isNotBlank(),onClick={
      val id=editing?.id;val k=kind;val t=topic;val b=body;edit=false
      perform { MemoryEngine.add(ctx,k,t,b,id) }
    }){Text("Lưu")}},dismissButton={TextButton(onClick={edit=false}){Text("Đóng")}})
  remove?.let { target -> AlertDialog(onDismissRequest={remove=null},title={Text("Xóa ký ức?")},
    text={Text(target.topic)},confirmButton={TextButton(onClick={remove=null;perform{MemoryEngine.remove(ctx,target.id)}}){Text("Xóa")}},
    dismissButton={TextButton(onClick={remove=null}){Text("Hủy")}}) }
  if(clear) AlertDialog(onDismissRequest={clear=false},title={Text("Xóa toàn bộ ký ức?")},
    text={Text("Không xóa lịch sử chat. Các lượt trích xuất đang chạy không thể khôi phục ký ức đã xóa.")},
    confirmButton={TextButton(onClick={clear=false;perform{MemoryEngine.clear(ctx)}}){Text("Xóa")}},
    dismissButton={TextButton(onClick={clear=false}){Text("Hủy")}})
}
