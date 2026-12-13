package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

internal data class GoalHandoff(val goalId:String,val stepId:String,val engine:GoalEngine,val instruction:String)

@Composable internal fun GoalWorkspace(enabled:Boolean,webEnabled:Boolean,draft:String="",onDraftConsumed:()->Unit={},
  onHandoff:(GoalHandoff)->Unit,onUse:(String)->Unit){
  val ctx=LocalContext.current
  val scope=rememberCoroutineScope()
  var goals by remember{mutableStateOf(emptyList<GoalRecord>())}
  var loaded by remember{mutableStateOf(false)}
  var editing by remember{mutableStateOf(false)}
  var initial by remember{mutableStateOf("")}
  var expanded by remember{mutableStateOf<String?>(null)}
  var busy by remember{mutableStateOf(false)}
  var notice by remember{mutableStateOf("")}
  var confirm by remember{mutableStateOf<Pair<GoalRecord,String>?>(null)}
  var evidence by remember{mutableStateOf<Pair<GoalRecord,GoalStep>?>(null)}
  var result by remember{mutableStateOf<GoalStep?>(null)}
  suspend fun reload(){
    try{goals=withContext(Dispatchers.IO){GoalStore(ctx).use{it.list()}};loaded=true}
    catch(e:CancellationException){throw e}catch(_:Exception){notice="Không đọc được mục tiêu; dữ liệu được giữ."}
  }
  LaunchedEffect(Unit){while(isActive){reload();delay(if(goals.any{g->g.steps.any{it.phase==GoalStepPhase.RUNNING}})3000 else 15000)}}
  LaunchedEffect(draft,enabled,loaded){if(draft.isNotBlank()&&enabled&&loaded){initial=draft;editing=true;onDraftConsumed()}}
  fun mutate(action:suspend()->String){
    if(busy)return
    busy=true
    scope.launch{
      try{notice=action();reload()}
      catch(e:CancellationException){throw e}catch(_:Exception){notice="Chưa cập nhật được; kiểm tra lại trạng thái đã lưu."}
      finally{busy=false}
    }
  }
  AgentSettingsGroup{
    Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
      Text("Mục tiêu dài hạn",style=MaterialTheme.typography.titleLarge)
      Text("Kế hoạch có phụ thuộc, lưu độc lập với chat. Các bước AI/Browser đã duyệt có thể chạy nền; MCP và điện thoại luôn cần bàn giao.",style=MaterialTheme.typography.bodySmall)
      Row{
        Button(enabled=enabled&&loaded&&!busy,onClick={initial="";editing=true}){Text("Tạo mục tiêu")}
        TextButton(enabled=loaded&&!busy,onClick={mutate{GoalWorker.kick(ctx);"Đã yêu cầu xử lý các bước đến lượt."}}){Text("Kiểm tra")}
      }
      if(!loaded||busy)LinearProgressIndicator(Modifier.fillMaxWidth())
      if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
      goals.forEach{g->key(g.id){
        HorizontalDivider()
        Text(g.objective.take(120),style=MaterialTheme.typography.titleMedium)
        val done=g.steps.count{it.phase==GoalStepPhase.DONE}
        Text(done.toString()+"/"+g.steps.size+" bước · "+g.attempts+"/"+g.maxAttempts+" lượt đã dùng · "+when{
          g.complete->"Đã thực thi kế hoạch"
          g.steps.any{it.phase==GoalStepPhase.WAITING}->"Cần bàn giao"
          g.attempts>=g.maxAttempts->"Hết lượt"
          g.paused->"Tạm dừng"
          else->"Đang chờ/chạy"
        })
        LinearProgressIndicator(progress={done.toFloat()/g.steps.size},modifier=Modifier.fillMaxWidth())
        Row{
          if(!g.complete&&!g.paused)TextButton(enabled=!busy,onClick={confirm=g to "pause"}){Text("Dừng")}
          if(g.paused&&!g.complete&&g.attempts<g.maxAttempts&&g.steps.none{it.phase==GoalStepPhase.WAITING})
            TextButton(enabled=enabled&&!busy,onClick={confirm=g to "resume"}){Text("Tiếp tục")}
          TextButton(onClick={expanded=if(expanded==g.id)null else g.id}){Text("Chi tiết")}
          TextButton(enabled=!busy,onClick={confirm=g to "delete"}){Text("Xóa")}
        }
        if(expanded==g.id){
          g.steps.forEach{s->
            Text(s.id+" · "+s.engine.label+" · "+when(s.phase){
              GoalStepPhase.PENDING->"Chờ";GoalStepPhase.RUNNING->"Đang chạy";GoalStepPhase.WAITING->"Cần dữ liệu"
              GoalStepPhase.BLOCKED->"Chưa hoàn tất";GoalStepPhase.DONE->"Đã có kết quả"
            },style=MaterialTheme.typography.titleSmall)
            Text(s.instruction,style=MaterialTheme.typography.bodySmall)
            if(s.dependencies.isNotEmpty())Text("Phụ thuộc: "+s.dependencies.joinToString(),style=MaterialTheme.typography.labelSmall)
            if(s.arg.isNotBlank())Text(s.arg,style=MaterialTheme.typography.labelSmall)
            if(s.phase==GoalStepPhase.WAITING)Row{
              TextButton(enabled=enabled&&!busy,onClick={onHandoff(GoalHandoff(g.id,s.id,s.engine,s.instruction))}){Text("Mở công cụ")}
              TextButton(enabled=enabled&&!busy,onClick={evidence=g to s}){Text("Nhập kết quả")}
            }
            if(s.phase==GoalStepPhase.BLOCKED&&s.engine!=GoalEngine.REVIEW)TextButton(enabled=enabled&&!busy,onClick={evidence=g to s}){Text("Duyệt dữ liệu thay thế")}
            if(s.result.isNotBlank())TextButton(onClick={result=s}){Text("Xem kết quả bước")}
          }
        }
      }}
    }
  }
  if(editing)GoalEditor(initial,webEnabled,onDismiss={editing=false;initial=""}){g->
    editing=false;initial=""
    mutate{withContext(Dispatchers.IO){GoalStore(ctx).use{it.add(g)}};GoalWorker.kick(ctx);"Đã lưu mục tiêu và đăng ký xử lý."}
  }
  confirm?.let{(g,action)->AlertDialog(onDismissRequest={confirm=null},title={Text(when(action){"pause"->"Dừng mục tiêu?";"resume"->"Tiếp tục mục tiêu?";else->"Xóa mục tiêu?"})},
    text={Text(when(action){"resume"->"Duyệt lượt mới cho bước chưa hoàn tất; giữ checkpoint đã có. Lượt trước có thể đã phát sinh phí.";"pause"->"Dừng các bước tiếp theo; lời gọi đang gửi có thể vẫn hoàn tất.";else->"Xóa kế hoạch, checkpoint và kết quả riêng của mục tiêu, không xóa chat."})},
    confirmButton={TextButton(onClick={confirm=null;mutate{
      val ok=withContext(Dispatchers.IO){GoalStore(ctx).use{it.change(g.id,action)}}
      if(ok&&action=="resume")GoalWorker.kick(ctx)
      if(ok) "Đã cập nhật." else "Không cập nhật được."
    }}){Text("Xác nhận")}},dismissButton={TextButton(onClick={confirm=null}){Text("Hủy")}})}
  evidence?.let{(g,s)->
    var data by remember(g.id,s.id){mutableStateOf("")}
    AlertDialog(onDismissRequest={evidence=null},title={Text("Bàn giao dữ liệu đã kiểm tra")},
      text={Column(Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState())){
        Text("Dán kết quả thực tế hoặc dữ liệu thay thế đã kiểm tra. Dữ liệu sẽ lưu vào mục tiêu và được gửi tới model ở bước phụ thuộc; không nhập mật khẩu/token. Không coi đây là bằng chứng đã xác minh độc lập.")
        OutlinedTextField(data,{data=it.take(GoalPolicy.MAX_RESULT)},label={Text("Kết quả")},modifier=Modifier.fillMaxWidth(),maxLines=8)
      }},confirmButton={TextButton(enabled=data.isNotBlank(),onClick={
        val approved=data;evidence=null
        mutate{val ok=withContext(Dispatchers.IO){GoalStore(ctx).use{it.supply(g.id,s.id,approved)}}
          if(ok){GoalWorker.kick(ctx);"Đã bàn giao."}else "Bước không còn chờ dữ liệu."
        }
      }){Text("Duyệt và tiếp tục")}},dismissButton={TextButton(onClick={evidence=null}){Text("Hủy")}})
  }
  result?.let{s->AlertDialog(onDismissRequest={result=null},title={Text(s.engine.label)},
    text={Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState())){SelectionContainer{Text(s.result)}}},
    confirmButton={TextButton(enabled=enabled,onClick={onUse(s.result);result=null}){Text("Đưa vào ô chat")}},
    dismissButton={TextButton(onClick={result=null}){Text("Đóng")}})}
}

@Composable private fun GoalEditor(initial:String,webEnabled:Boolean,onDismiss:()->Unit,onSave:(GoalRecord)->Unit){
  val ctx=LocalContext.current
  val scope=rememberCoroutineScope()
  var objective by remember(initial){mutableStateOf(initial.take(3000))}
  var web by remember{mutableStateOf(false)}
  var candidate by remember{mutableStateOf<GoalRecord?>(null)}
  var busy by remember{mutableStateOf(false)}
  var notice by remember{mutableStateOf("")}
  var approved by remember{mutableStateOf(false)}
  var extra by remember{mutableStateOf(2)}
  AlertDialog(onDismissRequest=onDismiss,title={Text("Kế hoạch tự chủ")},
    text={Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
      OutlinedTextField(objective,{objective=it.take(3000);candidate=null;approved=false},enabled=!busy,label={Text("Mục tiêu")},modifier=Modifier.fillMaxWidth(),maxLines=5)
      Row{Checkbox(web,{web=it;candidate=null;approved=false},enabled=webEnabled&&!busy);Text("Cho đọc URL công khai đã cung cấp trong mục tiêu")}
      Text("Tạo kế hoạch gửi mục tiêu tới model đã lưu, có thể tính phí; chưa khởi chạy bước nào. Không tự lấy lịch sử chat.")
      Button(enabled=!busy&&GoalPolicy.validObjective(objective),onClick={
        val text=objective;val allow=web;candidate=null;approved=false;busy=true
        scope.launch{
          try{
            candidate=withContext(Dispatchers.IO){
              val bound=CredentialVault(ctx).loadBound()?:throw AiFailure("Cần lưu cấu hình AI mã hóa trước.")
              GoalPolicy.plan(bound.second,bound.first,text,allow)
            };notice=""
          }catch(e:CancellationException){throw e}catch(e:Exception){notice=if(e is AiFailure)e.message.orEmpty()else "Kế hoạch chưa hợp lệ; chưa chạy tác vụ."}
          finally{busy=false}
        }
      }){Text("Tạo kế hoạch AI")}
      if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
      if(notice.isNotBlank())Text(notice)
      candidate?.let{g->
        Text("Model: "+g.model,style=MaterialTheme.typography.labelSmall)
        g.steps.forEach{s->
          Text(s.id+" · "+s.engine.label,style=MaterialTheme.typography.titleSmall)
          Text(s.instruction)
          if(s.arg.isNotBlank())Text(s.arg)
          if(s.dependencies.isNotEmpty())Text("Phụ thuộc: "+s.dependencies.joinToString())
        }
        Text("Lượt dự phòng (thử lại thủ công): "+extra)
        Slider(extra.toFloat(),{extra=it.toInt();approved=false},valueRange=0f..8f,steps=7)
        Text("Một bước Graph/Skill có thể gọi model nhiều lần. Đây là giới hạn lượt bước, không phải giới hạn token/tiền. Dữ liệu mục tiêu và kết quả lưu cục bộ riêng với chat.")
        Row{Checkbox(approved,{approved=it});Text("Tôi duyệt kế hoạch, dữ liệu, quyền đọc URL và ngân sách lượt bước. Có thể chạy khi đóng app.")}
      }
    }},confirmButton={TextButton(enabled=candidate!=null&&approved&&!busy,onClick={candidate?.let{onSave(it.copy(maxAttempts=it.steps.size+extra))}}){Text("Duyệt và chạy")}},
    dismissButton={TextButton(onClick=onDismiss){Text("Hủy")}})
}
