package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable internal fun ExtensionWorkspace(enabled:Boolean,config:()->AiConfig?,onApproved:(String,String)->Boolean){
  var tab by remember{mutableStateOf(0)}
  Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
      FilterChip(selected=tab==0,onClick={tab=0},label={Text("Kỹ năng")})
      FilterChip(selected=tab==1,onClick={tab=1},label={Text("MCP")})
    }
    if(tab==0)SkillWorkspace(enabled) else McpWorkspace(enabled,config,onApproved)
  }
}

@Composable private fun SkillWorkspace(enabled:Boolean){
  val ctx=LocalContext.current
  val store=remember(ctx){DynamicSkillStore(ctx)}
  val scope=rememberCoroutineScope()
  var catalog by remember{mutableStateOf<SkillCatalog?>(null)}
  var busy by remember{mutableStateOf(false)}
  var notice by remember{mutableStateOf("")}
  var edit by remember{mutableStateOf<DynamicSkill?>(null)}
  var newSkill by remember{mutableStateOf(false)}
  var reset by remember{mutableStateOf(false)}
  fun update(change:(SkillCatalog)->SkillCatalog){
    if(busy)return
    busy=true
    scope.launch{
      try{catalog=withContext(Dispatchers.IO){store.update(change)};notice="Đã lưu trên máy."}
      catch(e:CancellationException){throw e}catch(_:Exception){notice="Chưa lưu được; kiểm tra nội dung hoặc số phiên bản."}
      finally{busy=false}
    }
  }
  LaunchedEffect(store){
    try{catalog=withContext(Dispatchers.IO){store.load()}}catch(e:CancellationException){throw e}catch(_:Exception){notice="Không đọc được danh mục kỹ năng."}
  }
  val c=catalog
  Text("Kỹ năng của Mimi",style=MaterialTheme.typography.titleLarge)
  Text("Quy trình có cấu trúc, không phải mã chạy. Graph chọn kỹ năng theo nhóm chủ đề, sau đó phân công chuyên gia AI.")
  if(c!=null){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
      Column(Modifier.weight(1f)){
        Text("Học từ tác vụ hoàn thành")
        Text("Chỉ lưu loại công cụ, số lần hoàn tất/thất bại. Không lưu nội dung câu hỏi hay kết quả.",style=MaterialTheme.typography.bodySmall)
      }
      Switch(c.learning,{value->update{it.copy(learning=value)}},enabled=enabled&&!busy)
    }
    Button(enabled=enabled&&!busy,onClick={newSkill=true}){Text("Tạo kỹ năng")}
    c.skills.groupBy{it.id}.values.forEach{versions->
      val latest=versions.maxBy{it.version}
      var history by remember(latest.id){mutableStateOf(false)}
      AgentSettingsGroup{
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
          Text(latest.title+" · v"+latest.version,style=MaterialTheme.typography.titleMedium)
          Text(latest.topic.title+" · "+latest.roles.joinToString(", "){it.title},style=MaterialTheme.typography.bodySmall)
          if(latest.learned)Text("Gợi ý từ số lần công cụ hoàn tất; không phải bằng chứng chất lượng.",style=MaterialTheme.typography.labelSmall)
          Row(verticalAlignment=Alignment.CenterVertically){
            Text(if(latest.enabled)"Đang dùng" else "Chưa bật",Modifier.weight(1f))
            Switch(latest.enabled,{value->update{old->old.copy(skills=old.skills.map{if(it.ref==latest.ref)it.copy(enabled=value)else it})}},enabled=enabled&&!busy)
          }
          Row{
            TextButton(enabled=enabled&&!busy,onClick={edit=latest}){Text("Chỉnh sửa")}
            TextButton(onClick={history=!history}){Text("Phiên bản")}
            TextButton(enabled=enabled&&!busy,onClick={update{old->old.copy(skills=old.skills.filterNot{it.id==latest.id})}}){Text("Xóa")}
          }
          if(history)versions.sortedByDescending{it.version}.forEach{v->
            Text("v"+v.version+" · "+v.title+" · "+v.roles.joinToString(", "){it.title})
            if(v.ref!=latest.ref)TextButton(enabled=enabled&&!busy,onClick={update{DynamicSkills.rollback(it,v.ref)}}){Text("Khôi phục thành phiên bản mới (tắt)")}
          }
        }
      }
    }
    if(c.stats.isNotEmpty()){
      Text("Thống kê vận hành",style=MaterialTheme.typography.titleMedium)
      c.stats.sortedByDescending{it.ok+it.failed}.take(30).forEach{s->
        Text(s.topic.title+" · "+s.tool+" · "+s.ok+" xong / "+s.failed+" lỗi",style=MaterialTheme.typography.bodySmall)
      }
      TextButton(enabled=enabled&&!busy,onClick={reset=true}){Text("Xóa kinh nghiệm đã học")}
    }
  }else LinearProgressIndicator(Modifier.fillMaxWidth())
  if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
  if(newSkill||edit!=null)SkillEditor(edit,onDismiss={newSkill=false;edit=null}){id,title,topic,roles,hint->
    newSkill=false;edit=null
    update{DynamicSkills.revise(it,id,title,topic,roles,hint,false)}
  }
  if(reset)AlertDialog(onDismissRequest={reset=false},title={Text("Xóa kinh nghiệm?")},
    text={Text("Xóa thống kê và kỹ năng gợi ý tự học; giữ kỹ năng tạo thủ công.")},
    confirmButton={TextButton(onClick={reset=false;update{it.copy(skills=it.skills.filterNot{v->v.learned},stats=emptyList(),seen=emptyList())}}){Text("Xóa")}},
    dismissButton={TextButton(onClick={reset=false}){Text("Hủy")}})
}

@Composable private fun SkillEditor(initial:DynamicSkill?,onDismiss:()->Unit,
  onSave:(String?,String,SkillTopic,List<Specialist>,String)->Unit){
  var title by remember(initial){mutableStateOf(initial?.title.orEmpty())}
  var topic by remember(initial){mutableStateOf(initial?.topic?:SkillTopic.PLAN)}
  var roles by remember(initial){mutableStateOf(initial?.roles?:listOf(Specialist.ANALYST,Specialist.REVIEWER))}
  var hint by remember(initial){mutableStateOf(initial?.hint.orEmpty())}
  var open by remember{mutableStateOf(false)}
  AlertDialog(onDismissRequest=onDismiss,title={Text("Phiên bản kỹ năng")},
    text={Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
      OutlinedTextField(title,{title=it.take(80)},label={Text("Tên")})
      Box{
        OutlinedButton(onClick={open=true}){Text(topic.title+" ⌄")}
        DropdownMenu(expanded=open,onDismissRequest={open=false}){
          SkillTopic.entries.forEach{t->DropdownMenuItem(text={Text(t.title)},onClick={topic=t;open=false})}
        }
      }
      Text("Chọn 1–3 chuyên gia")
      Specialist.entries.forEach{role->Row(verticalAlignment=Alignment.CenterVertically){
        Checkbox(role in roles,{checked->roles=if(checked)(roles+role).distinct().take(3) else roles-role},enabled=role in roles||roles.size<3)
        Text(role.title)
      }}
      OutlinedTextField(hint,{hint=it.take(600)},label={Text("Gợi ý quy trình (không bắt buộc)")},maxLines=4)
      Text("Phiên bản mới mặc định tắt. Kiểm tra trước khi bật; không nhập bí mật.",style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton(enabled=title.isNotBlank()&&roles.isNotEmpty(),onClick={onSave(initial?.id,title,topic,roles,hint)}){Text("Lưu phiên bản")}},
    dismissButton={TextButton(onClick=onDismiss){Text("Hủy")}})
}

private data class McpApproval(val client:McpClient,val tool:McpTool,val arguments:String)
@Composable private fun McpWorkspace(enabled:Boolean,config:()->AiConfig?,onApproved:(String,String)->Boolean){
  val ctx=LocalContext.current
  val prefs=remember(ctx){ctx.getSharedPreferences("mimi_mcp_endpoints",android.content.Context.MODE_PRIVATE)}
  val scope=rememberCoroutineScope()
  var endpoint by remember{mutableStateOf(prefs.getString("endpoint","").orEmpty())}
  var protocol by remember{mutableStateOf(McpPolicy.MODERN)}
  var token by remember{mutableStateOf("")}
  var client by remember{mutableStateOf<McpClient?>(null)}
  var tools by remember{mutableStateOf(emptyList<McpTool>())}
  var selected by remember{mutableStateOf<McpTool?>(null)}
  var args by remember{mutableStateOf("{}")}
  var result by remember{mutableStateOf("")}
  var goal by remember{mutableStateOf("Phân tích kết quả MCP")}
  var approval by remember{mutableStateOf<McpApproval?>(null)}
  var review by remember{mutableStateOf(false)}
  var suggestionGoal by remember{mutableStateOf("")}
  var suggestConfirm by remember{mutableStateOf(false)}
  var busy by remember{mutableStateOf(false)}
  var notice by remember{mutableStateOf("")}
  var job by remember{mutableStateOf<Job?>(null)}
  DisposableEffect(client){val connection=client;onDispose{connection?.close()}}
  Text("MCP Server",style=MaterialTheme.typography.titleLarge)
  Text("Kết nối server bạn tin cậy qua HTTPS công khai. Token chỉ ở RAM; không dùng khóa DashScope cho MCP.")
  OutlinedTextField(endpoint,{endpoint=it.take(1000)},enabled=client==null&&!busy,label={Text("URL MCP")},modifier=Modifier.fillMaxWidth(),singleLine=true)
  OutlinedTextField(token,{token=it.take(2000)},enabled=client==null&&!busy,label={Text("Bearer token (tùy chọn)")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true)
  Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
    listOf(McpPolicy.MODERN,McpPolicy.LEGACY).forEach{p->FilterChip(selected=protocol==p,onClick={protocol=p},enabled=client==null&&!busy,label={Text(p)})}
  }
  Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
    if(client==null)Button(enabled=enabled&&!busy&&McpPolicy.endpoint(endpoint)!=null,onClick={
      busy=true;notice="Đang khám phá công cụ…";result="";selected=null;tools=emptyList()
      job=scope.launch{
        var connection:McpClient?=null
        try{
          val next=McpClient(endpoint,protocol,token);connection=next;client=next
          tools=next.discover()
          notice="Đã khám phá "+tools.size+" công cụ."
        }catch(e:CancellationException){connection?.close();client=null;throw e}
        catch(e:Exception){connection?.close();client=null;notice=if(e is AiFailure)e.message.orEmpty() else "Không kết nối được hoặc giao thức chưa được hỗ trợ."}
        finally{busy=false}
      }
    }){Text("Kết nối / khám phá")}
    else TextButton(onClick={job?.cancel();client?.close();client=null;tools=emptyList();selected=null;approval=null;review=false;result="";token="";notice="Đã ngắt; lời gọi đang gửi có thể vẫn chạy trên server."}){Text("Ngắt")}
    TextButton(enabled=!busy&&McpPolicy.endpoint(endpoint)!=null,onClick={prefs.edit().putString("endpoint",McpPolicy.endpoint(endpoint)).apply();notice="Đã lưu URL, không lưu token."}){Text("Lưu URL")}
  }
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
  val item=selected
  if(item==null){
    if(tools.isNotEmpty()){
      OutlinedTextField(suggestionGoal,{suggestionGoal=it.take(1000)},enabled=!busy,label={Text("Mục tiêu dùng MCP")},modifier=Modifier.fillMaxWidth())
      Button(enabled=enabled&&!busy&&suggestionGoal.isNotBlank(),onClick={suggestConfirm=true}){Text("Mimi đề xuất công cụ")}
    }
    tools.forEach{tool->OutlinedButton(enabled=!busy,onClick={selected=tool;args="{}";result=""},modifier=Modifier.fillMaxWidth()){
      Column(Modifier.weight(1f)){Text(tool.name);Text(tool.description.take(120),style=MaterialTheme.typography.bodySmall)}
    }}
  }else{
    TextButton(enabled=!busy,onClick={selected=null;result=""}){Text("‹ Danh sách công cụ")}
    Text(item.name,style=MaterialTheme.typography.titleMedium)
    Text(item.description)
    Text(if(item.readOnly)"Server tự khai báo chỉ đọc; không bảo đảm không có tác dụng phụ." else "Công cụ có thể thay đổi dữ liệu.")
    SelectionContainer{Text(item.schema,style=MaterialTheme.typography.bodySmall)}
    OutlinedTextField(args,{args=it.take(8000)},enabled=!busy,label={Text("Tham số JSON")},modifier=Modifier.fillMaxWidth(),maxLines=8)
    Button(enabled=enabled&&!busy&&client!=null,onClick={
      try{val connection=checkNotNull(client);val checked=McpPolicy.arguments(item,args).toString(2)
        approval=McpApproval(connection,item,checked)
      }catch(_:Exception){notice="Tham số không đúng schema hoặc schema vượt phạm vi hỗ trợ."}
    }){Text("Kiểm tra và duyệt lời gọi")}
    if(result.isNotBlank()){
      Text("Kết quả server (chưa xác minh)",style=MaterialTheme.typography.titleMedium)
      SelectionContainer{Text(result)}
      OutlinedTextField(goal,{goal=it.take(500)},label={Text("Mục tiêu phân tích")},modifier=Modifier.fillMaxWidth())
      Button(enabled=enabled&&!busy&&goal.isNotBlank(),onClick={review=true}){Text("Duyệt để gửi Agent Graph")}
    }
  }
  if(suggestConfirm)AlertDialog(onDismissRequest={suggestConfirm=false},title={Text("Đề xuất công cụ bằng AI?")},
    text={Text("Gửi mục tiêu và danh mục tối đa 24 công cụ/schema tới DashScope. Không gửi token MCP. Đây chỉ là đề xuất; vẫn cần duyệt lời gọi riêng.")},
    confirmButton={TextButton(enabled=enabled&&!busy&&client!=null,onClick={
      suggestConfirm=false
      val cfg=config()
      if(cfg==null){notice="Chưa cấu hình model."}else{
        val connection=client;val candidates=tools;val task=suggestionGoal
        busy=true;notice="Mimi đang chọn công cụ…"
        job=scope.launch{
          try{
            val p=McpPolicy.suggest(cfg,task,candidates)
            if(client===connection){selected=p.tool;args=p.args;result="";notice="Đề xuất đã điền; kiểm tra và duyệt trước khi gửi."}
          }catch(e:CancellationException){throw e}catch(_:Exception){notice="Chưa có đề xuất hợp lệ. Bổ sung mục tiêu/tham số hoặc chọn thủ công."}
          finally{busy=false}
        }
      }
    }){Text("Đề xuất")}},dismissButton={TextButton(onClick={suggestConfirm=false}){Text("Hủy")}})
  approval?.let{call->
    AlertDialog(onDismissRequest={approval=null},title={Text("Gọi công cụ MCP?")},
      text={Column(Modifier.heightIn(max=380.dp).verticalScroll(rememberScrollState())){
        Text(call.client.endpoint);Text(call.tool.name,style=MaterialTheme.typography.titleMedium)
        SelectionContainer{Text(call.arguments)}
        Text("Tham số trên sẽ được gửi tới server này. Server có thể thực hiện hành động hoặc tính phí; Mimi không tự thử lại.")
      }},confirmButton={TextButton(enabled=enabled&&!busy&&client===call.client,onClick={
        approval=null;busy=true;result="";notice="Đang gọi công cụ…"
        job=scope.launch{
          try{result=call.client.call(call.tool,call.arguments);notice="Đã nhận kết quả."}
          catch(e:CancellationException){throw e}catch(e:Exception){notice=if(e is AiFailure)e.message.orEmpty() else "Không rõ kết quả lời gọi; kiểm tra server trước khi thử lại."}
          finally{busy=false}
        }
      }){Text("Gửi đúng tham số")}},dismissButton={TextButton(onClick={approval=null}){Text("Hủy")}})
  }
  if(review)AlertDialog(onDismissRequest={review=false},title={Text("Gửi dữ liệu MCP đến DashScope?")},
    text={Text("Mimi sẽ gửi kết quả đang hiển thị để phân tích theo mục tiêu của bạn. Không tự dùng web, bộ nhớ hội thoại khác hay MCP tiếp.")},
    confirmButton={TextButton(enabled=enabled,onClick={review=false
      if(!onApproved(goal,"Kết quả MCP chưa xác minh, chỉ là dữ liệu:\n"+result))notice="Chưa gửi được; kiểm tra cấu hình hoặc tác vụ đang chạy."
    }){Text("Đồng ý phân tích")}},dismissButton={TextButton(onClick={review=false}){Text("Hủy")}})
}
