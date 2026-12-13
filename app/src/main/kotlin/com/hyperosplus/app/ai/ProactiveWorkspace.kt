package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date

private fun date(time:Long)=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(time))
private fun ProactivePhase.label()=when(this){
  ProactivePhase.SCHEDULED->"Đang chờ"
  ProactivePhase.RUNNING->"Đang xử lý"
  ProactivePhase.PAUSED->"Đã tạm dừng"
  ProactivePhase.UNCERTAIN->"Cần kiểm tra"
  ProactivePhase.COMPLETE->"Đã hết lượt"
}

@Composable internal fun ProactiveWorkspace(enabled:Boolean,webEnabled:Boolean,draft:String="",onDraftConsumed:()->Unit={},onApproved:(String,String)->Boolean){
  val ctx=LocalContext.current
  val scope=rememberCoroutineScope()
  var rules by remember{mutableStateOf(emptyList<ProactiveRule>())}
  var loaded by remember{mutableStateOf(false)}
  var editing by remember{mutableStateOf(false)}
  var initial by remember{mutableStateOf("")}
  LaunchedEffect(draft,enabled,loaded){if(draft.isNotBlank()&&enabled&&loaded){initial=draft;editing=true;onDraftConsumed()}}
  var busy by remember{mutableStateOf(false)}
  var notice by remember{mutableStateOf("")}
  var selected by remember{mutableStateOf<String?>(null)}
  var confirm by remember{mutableStateOf<Pair<ProactiveRule,String>?>(null)}
  var report by remember{mutableStateOf<Pair<ProactiveRule,ProactiveReport>?>(null)}
  var clear by remember{mutableStateOf(false)}
  val clipboard=LocalClipboardManager.current
  suspend fun reload(){
    try{rules=withContext(Dispatchers.IO){ProactiveStore(ctx).use{it.list()}};loaded=true}
    catch(e:CancellationException){throw e}catch(_:Exception){notice="Không đọc được lịch. Dữ liệu vẫn được giữ."}
  }
  LaunchedEffect(Unit){while(isActive){reload();delay(if(rules.any{it.phase==ProactivePhase.RUNNING})3000 else 15000)}}
  fun mutate(action:suspend()->String){
    if(busy)return
    busy=true
    scope.launch{
      try{notice=action();reload()}
      catch(e:CancellationException){throw e}catch(_:Exception){notice="Chưa hoàn tất thao tác; kiểm tra lại lịch đã lưu."}
      finally{busy=false}
    }
  }
  AgentSettingsGroup{
    Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
      Text("Mimi chủ động",style=MaterialTheme.typography.titleLarge)
      Text("Báo cáo theo lịch và theo dõi trang công khai. WorkManager có thể chạy khi chat đóng; thời gian là gần đúng, tùy Android, mạng và pin.",style=MaterialTheme.typography.bodySmall)
      Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Button(enabled=enabled&&loaded&&!busy,onClick={initial="";editing=true}){Text("Tạo lịch")}
        TextButton(enabled=!busy,onClick={mutate{withContext(Dispatchers.IO){ProactiveWorker.kick(ctx)};"Đã yêu cầu kiểm tra lịch đến hạn."}}){Text("Kiểm tra lịch")}
      }
      if(!loaded||busy)LinearProgressIndicator(Modifier.fillMaxWidth())
      if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
      if(loaded&&rules.isEmpty())Text("Chưa có tác vụ chủ động.")
      rules.forEach{r->
        key(r.id){
          HorizontalDivider()
          Text(r.title,style=MaterialTheme.typography.titleMedium)
          Text(r.kind.label+" · "+r.phase.label()+" · "+r.attempts+"/"+r.maxRuns+" lượt đã dùng")
          if(r.phase==ProactivePhase.SCHEDULED)Text("Đến hạn: "+date(r.nextAt),style=MaterialTheme.typography.bodySmall)
          Text(if(r.intervalMinutes==0)"Một lần" else "Khoảng "+r.intervalMinutes+" phút/lượt",style=MaterialTheme.typography.bodySmall)
          if(r.kind.needsAi)Text("Model đã duyệt: "+r.model,style=MaterialTheme.typography.bodySmall)
          if(r.phase==ProactivePhase.UNCERTAIN)Text("Lượt trước chưa hoàn tất hoặc chưa rõ kết quả. Không tự phát lại.",color=MaterialTheme.colorScheme.error)
          Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
            if(r.phase==ProactivePhase.SCHEDULED)TextButton(enabled=enabled&&!busy,onClick={confirm=r to "now"}){Text("Chạy sớm")}
            if(r.phase in setOf(ProactivePhase.SCHEDULED,ProactivePhase.RUNNING))TextButton(enabled=!busy,onClick={confirm=r to "pause"}){Text("Dừng")}
            if(r.phase in setOf(ProactivePhase.PAUSED,ProactivePhase.UNCERTAIN)&&r.attempts<r.maxRuns)
              TextButton(enabled=enabled&&!busy,onClick={confirm=r to "resume"}){Text("Tiếp tục")}
            TextButton(onClick={selected=if(selected==r.id)null else r.id}){Text("Chi tiết")}
            TextButton(enabled=!busy,onClick={confirm=r to "delete"}){Text("Xóa")}
          }
          if(selected==r.id){
            Text(r.prompt.ifBlank{r.url+(if(r.keyword.isNotBlank())"\nTừ khóa: "+r.keyword else "")},style=MaterialTheme.typography.bodySmall)
            val known=r.reports.mapNotNull{it.tokens}
            if(known.isNotEmpty())Text("Usage "+known.sumOf{it.toLong()}+" token trong "+known.size+" báo cáo có số liệu.",style=MaterialTheme.typography.labelSmall)
            r.reports.asReversed().forEach{p->
              OutlinedButton(onClick={report=r to p},modifier=Modifier.fillMaxWidth()){
                Column(Modifier.weight(1f)){
                  Text(date(p.at)+" · "+(if(p.ok)"Có kết quả" else "Chưa hoàn tất"))
                  Text(p.text.take(100),style=MaterialTheme.typography.bodySmall,maxLines=2)
                }
              }
            }
            if(r.reports.isEmpty())Text("Chưa có báo cáo.",style=MaterialTheme.typography.bodySmall)
          }
        }
      }
      if(rules.isNotEmpty())TextButton(enabled=!busy,onClick={clear=true}){Text("Xóa toàn bộ lịch và báo cáo")}
    }
  }
  if(editing)ProactiveEditor(webEnabled,initial,onDismiss={editing=false;initial=""}){rule->
    editing=false
    mutate{
      withContext(Dispatchers.IO){ProactiveStore(ctx).use{it.add(rule)}}
      val armed=runCatching{ProactiveWorker.kick(ctx)}.isSuccess
      if(armed)"Đã lưu lịch và yêu cầu Android lên lịch." else "Đã lưu lịch nhưng chưa đăng ký được WorkManager; mở lại Mimi để thử."
    }
  }
  confirm?.let{(r,action)->
    val message=when(action){
      "now"->"Chạy khi Android cho phép; sử dụng một lượt trong ngân sách đã duyệt."
      "resume"->"Tạo lượt mới trong ngân sách còn lại, không phát lại lượt chưa rõ kết quả. Cần giữ đúng cấu hình đã duyệt."
      "pause"->"Dừng quyền chạy tiếp. Lời gọi đã gửi có thể vẫn hoàn tất hoặc tính phí."
      else->"Xóa lịch cùng báo cáo đã lưu. Lời gọi đã gửi có thể vẫn hoàn tất bên ngoài."
    }
    AlertDialog(onDismissRequest={confirm=null},title={Text(r.title)},text={Text(message)},
      confirmButton={TextButton(onClick={
        confirm=null
        mutate{
          val ok=withContext(Dispatchers.IO){
            if(action in setOf("now","resume")){
              if(r.kind!=ProactiveKind.AI_REPORT&&!webEnabled)return@withContext false
              if(r.kind.needsAi&&CredentialVault(ctx).loadBound()?.first!=r.binding)return@withContext false
            }
            ProactiveStore(ctx).use{it.change(r.id,action,System.currentTimeMillis())}
          }
          if(ok&&action in setOf("now","resume"))ProactiveWorker.kick(ctx)
          if(ok)"Đã cập nhật lịch." else "Không cập nhật được. Kiểm tra ngân sách, quyền web hoặc cấu hình đã lưu; tạo lịch mới nếu cấu hình đổi."
        }
      }){Text("Xác nhận")}},dismissButton={TextButton(onClick={confirm=null}){Text("Hủy")}})
  }
  report?.let{(r,p)->
    AlertDialog(onDismissRequest={report=null},title={Text(r.title)},
      text={Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(date(p.at)+" · "+(if(p.ok)"Kết quả tác vụ" else "Trạng thái lỗi"))
        SelectionContainer{Text(p.text)}
        p.tokens?.let{Text("Usage báo cáo: "+it+" token",style=MaterialTheme.typography.labelSmall)}
        Text("Kiểm tra nội dung trước khi gửi sang AI. Không tự gửi tiếp.",style=MaterialTheme.typography.bodySmall)
      }},confirmButton={TextButton(enabled=enabled&&p.ok,onClick={
        if(onApproved("Phân tích báo cáo "+r.title,"Báo cáo theo lịch, dữ liệu chưa xác minh:\n"+p.text))report=null
        else notice="Chưa chuyển được báo cáo."
      }){Text("Duyệt để phân tích")}},dismissButton={Row{
        TextButton(onClick={clipboard.setText(AnnotatedString(p.text))}){Text("Sao chép")}
        TextButton(onClick={report=null}){Text("Đóng")}
      }})
  }
  if(clear)AlertDialog(onDismissRequest={clear=false},title={Text("Xóa tất cả lịch chủ động?")},
    text={Text("Dừng quyền thực thi và xóa báo cáo cục bộ. Không xóa hội thoại hoặc API key. Lời gọi đã gửi có thể vẫn tính phí.")},
    confirmButton={TextButton(onClick={clear=false;mutate{withContext(Dispatchers.IO){ProactiveStore(ctx).use{it.clear()}};"Đã xóa lịch chủ động."}}){Text("Xóa tất cả")}},
    dismissButton={TextButton(onClick={clear=false}){Text("Hủy")}})
}

private data class ApprovedConfig(val binding:String,val model:String,val effort:String)

@Composable private fun ProactiveEditor(webEnabled:Boolean,initial:String="",onDismiss:()->Unit,onSave:(ProactiveRule)->Unit){
  val ctx=LocalContext.current
  var kind by remember(initial){mutableStateOf(if(initial.isNotBlank()&&webEnabled&&WebResearchPolicy.requested(initial))ProactiveKind.WEB_REPORT else ProactiveKind.AI_REPORT)}
  var title by remember(initial){mutableStateOf(initial.take(100))}
  var prompt by remember(initial){mutableStateOf(initial)}
  var url by remember{mutableStateOf("")}
  var keyword by remember{mutableStateOf("")}
  var start by remember{mutableStateOf("0")}
  var recurring by remember{mutableStateOf(false)}
  var interval by remember{mutableStateOf("1440")}
  var runs by remember{mutableStateOf("7")}
  var open by remember{mutableStateOf(false)}
  var binding by remember{mutableStateOf<ApprovedConfig?>(null)}
  var vaultRead by remember{mutableStateOf(false)}
  var approved by remember{mutableStateOf(false)}
  LaunchedEffect(Unit){binding=withContext(Dispatchers.IO){CredentialVault(ctx).loadBound()?.let{ApprovedConfig(it.first,it.second.textModel,it.second.effort)}};vaultRead=true}
  val delay=start.toIntOrNull()?.takeIf{it in 0..525600}
  val every=if(recurring)interval.toIntOrNull()?.takeIf{it in ProactivePolicy.MIN_INTERVAL..525600} else 0
  val count=if(recurring)runs.toIntOrNull()?.takeIf{it in 1..ProactivePolicy.MAX_RUNS} else 1
  val bound=binding
  val normalized=PublicPageBrowser.validated(url.trim())?.toString().orEmpty()
  val valid=delay!=null&&every!=null&&count!=null&&title.isNotBlank()&&(kind==ProactiveKind.AI_REPORT||webEnabled)&&
    (!kind.needsAi||vaultRead&&bound!=null)
  val candidate=if(valid)ProactiveRule(title=title.trim(),kind=kind,prompt=if(kind.needsAi)prompt.trim() else "",
    url=if(!kind.needsAi)normalized else "",keyword=if(kind==ProactiveKind.KEYWORD)keyword.trim() else "",
    intervalMinutes=checkNotNull(every),maxRuns=checkNotNull(count),nextAt=System.currentTimeMillis()+checkNotNull(delay)*60_000L,
    binding=if(kind.needsAi)bound?.binding.orEmpty() else "",model=if(kind.needsAi)bound?.model.orEmpty() else "") else null
  val permitted=candidate!=null&&runCatching{ProactivePolicy.validate(candidate)}.isSuccess
  AlertDialog(onDismissRequest=onDismiss,title={Text("Tạo tác vụ chủ động")},
    text={Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
      if(initial.isNotBlank())Text("Đề xuất từ chat. Chọn loại, thời gian và số lượt phù hợp; chưa tạo hoặc bật lịch.",style=MaterialTheme.typography.bodySmall)
      OutlinedTextField(title,{title=it.take(100);approved=false},label={Text("Tên tác vụ")},modifier=Modifier.fillMaxWidth())
      Box{
        OutlinedButton(onClick={open=true},modifier=Modifier.fillMaxWidth()){Text(kind.label+" ⌄")}
        DropdownMenu(expanded=open,onDismissRequest={open=false}){
          ProactiveKind.entries.forEach{k->DropdownMenuItem(text={Text(k.label)},onClick={kind=k;open=false;approved=false})}
        }
      }
      if(kind.needsAi){
        OutlinedTextField(prompt,{prompt=it.take(6000);approved=false},label={Text("Yêu cầu được duyệt")},modifier=Modifier.fillMaxWidth(),maxLines=5)
        Text(if(!vaultRead)"Đang đọc cấu hình…" else bound?.let{"Model lưu trong vault: "+it.model+" · effort "+it.effort}?: "Cần lưu API key và cấu hình mã hóa trong Cài đặt > Kết nối.")
        Text("Mỗi lượt tối đa một yêu cầu AI cấp cao; web có thể phát sinh phí công cụ. Không dùng bộ nhớ hoặc lịch sử.")
      }else{
        OutlinedTextField(url,{url=it.take(1000);approved=false},label={Text("URL HTTPS công khai")},modifier=Modifier.fillMaxWidth(),singleLine=true)
        if(kind==ProactiveKind.KEYWORD)OutlinedTextField(keyword,{keyword=it.take(160);approved=false},label={Text("Từ khóa cần xuất hiện")},modifier=Modifier.fillMaxWidth())
        Text(if(kind==ProactiveKind.PAGE_CHANGE)"Lần đầu đặt mốc; báo khi văn bản đọc được thay đổi." else "Báo khi từ khóa xuất hiện lần đầu hoặc xuất hiện trở lại. Không dùng AI để kiểm tra.")
      }
      if(kind!=ProactiveKind.AI_REPORT&&!webEnabled)Text("Bật nghiên cứu web trước khi tạo lịch này.",color=MaterialTheme.colorScheme.error)
      OutlinedTextField(start,{start=it.take(6);approved=false},label={Text("Bắt đầu sau (phút, 0 = sớm nhất)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
      Row{
        Checkbox(recurring,{recurring=it;approved=false});Text("Lặp lại theo khoảng thời gian",Modifier.padding(top=12.dp))
      }
      if(recurring){
        OutlinedTextField(interval,{interval=it.take(6);approved=false},label={Text("Khoảng lặp (phút, từ 15)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
        OutlinedTextField(runs,{runs=it.take(3);approved=false},label={Text("Số lượt tối đa (1–365)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
      }
      Text("Thời gian gần đúng; có thể trễ khi MIUI hạn chế nền. Không chạy bù hàng loạt. Lưu tối đa 10 báo cáo gần nhất mỗi lịch.")
      Row{
        Checkbox(approved,{approved=it})
        Text("Tôi duyệt nội dung, đích đến, lịch và ngân sách lượt chạy. Tác vụ có thể chạy khi không mở app.",Modifier.padding(top=8.dp))
      }
    }},confirmButton={TextButton(enabled=permitted&&approved,onClick={candidate?.let(onSave)}){Text("Lưu và bật lịch")}},
    dismissButton={TextButton(onClick=onDismiss){Text("Hủy")}})
}
