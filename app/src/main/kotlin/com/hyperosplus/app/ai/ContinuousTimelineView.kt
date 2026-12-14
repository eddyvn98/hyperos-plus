package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One visible chat. Work IDs and old conversation IDs are internal stable keys. */
@Composable internal fun ContinuousTimelineView(
  modifier:Modifier,rows:List<TimelineRow>,runs:Map<String,ConversationRun>,revision:Int,
  store:AgentWebHistoryStore,hasMore:Boolean,loading:Boolean,query:String,unsavedOwners:Set<String>,
  onOlder:()->Unit,onCopy:(String)->Unit,onExport:(String)->Unit,onFollowUp:(String,String)->Unit,
  onStop:(String)->Unit,onActivity:()->Unit,onRetrySave:()->Unit
){
  val listState=rememberLazyListState()
  val messages=remember(rows){ContinuousTimeline.messages(rows)}
  val newest=messages.lastOrNull()?.key
  LaunchedEffect(newest){
    if(listState.firstVisibleItemIndex<=1&&!listState.isScrollInProgress)listState.scrollToItem(0)
  }
  val reversed=remember(messages){messages.asReversed()}
  if(rows.isEmpty()){
    Box(modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
      if(loading)CircularProgressIndicator(Modifier.size(24.dp))
      else if(query.isNotBlank())Text("Không tìm thấy tin nhắn.")
      else AgentWebEmptyState()
    }
    return
  }
  LazyColumn(modifier.fillMaxWidth(),state=listState,reverseLayout=true,
    contentPadding=PaddingValues(horizontal=12.dp,vertical=14.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
    items(reversed,key={it.key}){message->
      val row=message.row
      val run=revision.let{runs[row.owner]}
      val working=run!=null&&!row.complete
      val unsaved=row.owner in unsavedOwners
      var expanded by remember(row.key){mutableStateOf(false)}
      val traceMarker="\n\n---\n**Nhật ký thực thi Mimi**"
      val traceAt=row.answer.lastIndexOf(traceMarker)
      val text=if(traceAt>=0)row.answer.substring(0,traceAt).trimEnd()else row.answer
      val trace=if(traceAt>=0)row.answer.substring(traceAt+traceMarker.length)else ""
      val date=Instant.ofEpochMilli(message.at.coerceAtLeast(0)).atZone(ZoneId.systemDefault())
      val stamp=if(ContinuousTimeline.isWork(row.owner)||ContinuousTimeline.isEvent(row.owner))date.format(DateTimeFormatter.ofPattern("dd/MM · HH:mm"))else date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
      Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(5.dp)){
        if(!message.assistant){
          Text(stamp,Modifier.align(Alignment.CenterHorizontally),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
          AgentWebUserBubble(row.user)
          return@Column
        }
        if(ContinuousTimeline.isEvent(row.owner))Text(row.user.removePrefix("[Mimi chủ động] "),style=MaterialTheme.typography.titleSmall)
        else if(message.showReference)Text("↳ "+row.user.take(85),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        if(text.isNotBlank()){
          AgentWebAssistantMessage(text,onCopy,regenerate=null,onFollowUp=if(working)null else {q:String->onFollowUp(row.owner,q)},
            onExport=onExport,streaming=!row.complete,uiScope=if(row.complete&&!unsaved)UiTurnScope(store,row.owner,row.position)else null,compactActions=true,onReply={onFollowUp(row.owner,"")})
        }
        if(unsaved)TextButton(onClick=onRetrySave){Text("Chưa lưu được kết quả · Thử lưu lại")}
        if(working||!row.complete||trace.isNotBlank()||ContinuousTimeline.isWork(row.owner)){
          Row(verticalAlignment=Alignment.CenterVertically){
            if(working){
              CircularProgressIndicator(Modifier.size(13.dp),strokeWidth=2.dp)
              Spacer(Modifier.width(5.dp))
            }
            val label=when{
              working->if(run?.status=="Đang chờ kết quả liên quan")"Chờ kết quả liên quan"else "Đang làm việc"
              !row.complete->"Chưa hoàn tất"
              else->"Chi tiết công việc"
            }
            TextButton(onClick={expanded=!expanded},contentPadding=PaddingValues(horizontal=4.dp)){Text(label+(if(expanded)"  ⌃"else "  ⌄"),style=MaterialTheme.typography.labelMedium)}
          }
          if(expanded){
            Surface(color=MaterialTheme.colorScheme.surfaceVariant,shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp)){
              Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                if(run!=null){
                  Text(run.status.ifBlank{run.mascot.label},style=MaterialTheme.typography.bodySmall)
                  if(run.routeLabel.isNotBlank())Text(run.routeLabel,style=MaterialTheme.typography.labelSmall)
                  run.graphTrace?.let{GraphTracePanel(it)}
                  run.tokens?.let{Text("Usage: "+it+" token",style=MaterialTheme.typography.labelSmall)}
                }
                val stored by produceState(emptyList<WorkEvent>(),row.key,working){
                  if(!working)value=try{kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.workActivity(row.owner,row.position)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){emptyList()}
                }
                val events=if(working)run?.events.orEmpty()else stored
                events.forEach{e->Text(Instant.ofEpochMilli(e.at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm:ss"))+" · "+e.label,style=MaterialTheme.typography.bodySmall)}
                if(trace.isNotBlank())AgentWebMarkdown("**Nhật ký thực thi Mimi**"+trace)
                if(!working&&!row.complete)Text("Công việc bị gián đoạn hoặc chưa lưu kết quả. Kiểm tra Hoạt động trước khi tiếp tục.",style=MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                  TextButton(onClick={onFollowUp(row.owner,"")}){Text("Bổ sung")}
                  if(working)TextButton(enabled=run?.finishing!=true,onClick={onStop(row.owner)}){Text("Dừng")}
                  else if(!row.complete)TextButton(onClick=onActivity){Text("Hoạt động")}
                }
              }
            }
          }
        }
      }
    }
    if(hasMore)item(key="older"){TextButton(enabled=!loading,onClick=onOlder,modifier=Modifier.fillMaxWidth()){Text(if(loading)"Đang tải…"else "Xem tin nhắn trước")}}
  }
}
