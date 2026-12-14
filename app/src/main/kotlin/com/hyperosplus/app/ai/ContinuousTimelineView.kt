package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch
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
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun ContinuousTimelineView(
  modifier:Modifier,messages:List<TimelineMessage>,runs:Map<String,ConversationRun>,revision:Int,
  store:AgentWebHistoryStore,hasMore:Boolean,loading:Boolean,query:String,unsavedOwners:Set<String>,
  onOlder:()->Unit,onCopy:(String)->Unit,onExport:(String)->Unit,onFollowUp:(TimelineMessage,String)->Unit,
  onStop:(String)->Unit,onActivity:()->Unit,onRetrySave:()->Unit,onShare:(String)->Unit,onReuse:(String)->Unit,onDelete:(TimelineMessage)->Unit,
  durableKeys:Set<String>,durableRevision:Long,jumpTarget:MimiMessageRef?,jumpRequest:Int
){
  val listState=rememberLazyListState()
  val scope=rememberCoroutineScope()
  val newest=messages.lastOrNull()?.key
  val newestLength=messages.lastOrNull()?.row?.answer?.length?:0
  val reversed=remember(messages){messages.asReversed()}
  val atLatest by remember(listState){derivedStateOf{listState.firstVisibleItemIndex==0&&listState.firstVisibleItemScrollOffset<96}}
  val nearOlder by remember(listState){derivedStateOf{
    val info=listState.layoutInfo
    listState.firstVisibleItemIndex>0&&(info.visibleItemsInfo.maxOfOrNull{it.index}?:0)>=info.totalItemsCount-4
  }}
  var followLatest by remember(query){mutableStateOf(true)}
  var newWhileReading by remember(query){mutableStateOf(false)}
  var previousNewest by remember(query){mutableStateOf<String?>(null)}
  var missingQuote by remember{mutableStateOf<MimiMessageQuote?>(null)}
  var quoteUnavailable by remember{mutableStateOf(false)}
  LaunchedEffect(listState.isScrollInProgress,atLatest){
    if(listState.isScrollInProgress)followLatest=atLatest
    else if(atLatest){followLatest=true;newWhileReading=false}
  }
  LaunchedEffect(newest,newestLength,query){
    if(newest!=null){
      if(followLatest&&!listState.isScrollInProgress)listState.scrollToItem(0)
      else if(previousNewest!=null&&previousNewest!=newest)newWhileReading=true
    }
    previousNewest=newest
  }
  LaunchedEffect(nearOlder,hasMore,loading,messages.size,query){
    if(nearOlder&&hasMore&&!loading)onOlder()
  }
  suspend fun jump(ref:MimiMessageRef){
    val index=reversed.indexOfFirst{it.key==ref.key}
    if(index>=0){followLatest=false;listState.scrollToItem(index)}
    else {
      missingQuote=try{kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.messageQuote(ref)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){null}
      quoteUnavailable=missingQuote==null
    }
  }
  LaunchedEffect(jumpRequest){if(jumpRequest>0)jumpTarget?.let{jump(it)}}
  if(messages.isEmpty()){
    Box(modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
      if(loading)CircularProgressIndicator(Modifier.size(24.dp))
      else if(query.isNotBlank())Text("Không tìm thấy tin nhắn.")
      else AgentWebEmptyState()
    }
    return
  }
  Box(modifier.fillMaxWidth()){
  LazyColumn(Modifier.fillMaxSize(),state=listState,reverseLayout=true,
    contentPadding=PaddingValues(horizontal=12.dp,vertical=14.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
    items(reversed,key={it.key}){message->
      val row=message.row
      val run=revision.let{runs[row.owner]}
      val working=run!=null&&!row.complete
      val unsaved=row.owner in unsavedOwners
      var expanded by remember(message.key){mutableStateOf(false)}
      var menu by remember(message.key){mutableStateOf(false)}
      val currentReply by rememberUpdatedState(onFollowUp)
      val currentMessage by rememberUpdatedState(message)
      val swipe=Modifier.pointerInput(message.key){
        var distance=0f
        detectHorizontalDragGestures(onDragStart={distance=0f},onDragCancel={distance=0f},onDragEnd={if(kotlin.math.abs(distance)>64.dp.toPx())currentReply(currentMessage,"");distance=0f}){_,delta->distance+=delta}
      }
      val traceMarker="\n\n---\n**Nhật ký thực thi Mimi**"
      val traceAt=row.answer.lastIndexOf(traceMarker)
      val text=if(traceAt>=0)row.answer.substring(0,traceAt).trimEnd()else row.answer
      val trace=if(traceAt>=0)row.answer.substring(traceAt+traceMarker.length)else ""
      val date=Instant.ofEpochMilli(message.at.coerceAtLeast(0)).atZone(ZoneId.systemDefault())
      val stamp=if(ContinuousTimeline.isWork(row.owner)||ContinuousTimeline.isEvent(row.owner))date.format(DateTimeFormatter.ofPattern("dd/MM · HH:mm"))else date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
      Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(5.dp)){
        if(!message.assistant){
          val quote by produceState<MimiMessageQuote?>(null,row.owner,durableRevision,durableKeys.contains(message.key)){
            value=try{kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.replyQuote(row.owner)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){null}
          }
          quote?.let{q->TextButton(onClick={scope.launch{jump(q.ref)}},modifier=Modifier.align(Alignment.End)){
            Text("↳ "+q.preview,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelMedium)
          }}
          AgentWebUserBubble(row.user,swipe)
        }else{
        if(ContinuousTimeline.isEvent(row.owner))Text(row.user.removePrefix("[Mimi chủ động] "),style=MaterialTheme.typography.titleSmall)
        else if(message.showReference)TextButton(onClick={scope.launch{jump(MimiMessageRef(row.owner,row.position,false))}},contentPadding=PaddingValues(0.dp)){Text("↳ "+row.user.take(85),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
        if(text.isNotBlank()){
          AgentWebAssistantMessage(text,onCopy,regenerate=null,onFollowUp=if(working)null else {q:String->onFollowUp(message,q)},
            onExport=onExport,streaming=!row.complete,uiScope=if(row.complete&&!unsaved)UiTurnScope(store,row.owner,row.position)else null,compactActions=true,showActions=false)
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
                  TextButton(onClick={onFollowUp(message,"")}){Text("Bổ sung")}
                  if(working)TextButton(enabled=run?.finishing!=true,onClick={onStop(row.owner)}){Text("Dừng")}
                  else if(!row.complete)TextButton(onClick=onActivity){Text("Hoạt động")}
                }
              }
            }
          }
        }
        }
        val body=if(!menu)"" else if(message.assistant)RichResponse.plain(text)else row.user
        Row(Modifier.align(if(message.assistant)Alignment.Start else Alignment.End),verticalAlignment=Alignment.CenterVertically){
          val delivery=when{
            message.assistant->""
            unsaved->" · Chưa lưu"
            row.complete->" · Đã trả lời"
            working&&message.key !in durableKeys->" · Đang lưu"
            working&&run?.current==null->" · Đang chờ"
            working->" · Đã tiếp nhận"
            else->" · Chưa hoàn tất"
          }
          Text(stamp+delivery,Modifier.combinedClickable(onClick={menu=true},onLongClick={menu=true}).padding(vertical=8.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
          Box{
            IconButton(onClick={menu=true},modifier=Modifier.size(48.dp)){Icon(Icons.Default.MoreVert,"Thao tác tin nhắn",Modifier.size(18.dp))}
            DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
              DropdownMenuItem(text={Text("Trả lời")},onClick={menu=false;onFollowUp(message,"")})
              if(body.isNotBlank()){
                DropdownMenuItem(text={Text("Sao chép")},onClick={menu=false;onCopy(body)})
                DropdownMenuItem(text={Text("Chia sẻ")},onClick={menu=false;onShare(body)})
                if(message.assistant&&row.complete)DropdownMenuItem(text={Text("Xuất PDF")},onClick={menu=false;onExport(body)})
              }
              if(!message.assistant&&!row.user.startsWith("[Đính kèm]")&&!working)
                DropdownMenuItem(text={Text("Dùng lại nội dung")},onClick={menu=false;onReuse(row.user)})
              if(row.complete&&!unsaved&&run==null&&ContinuousTimeline.isWork(row.owner)&&row.position==0)
                DropdownMenuItem(text={Text("Xóa lượt chat")},onClick={menu=false;onDelete(message)})
            }
          }
        }
      }
    }
    if(hasMore)item(key="older"){TextButton(enabled=!loading,onClick=onOlder,modifier=Modifier.fillMaxWidth()){Text(if(loading)"Đang tải…"else "Xem tin nhắn trước")}}
  }
  if(!atLatest&&query.isBlank())FilledTonalButton(onClick={scope.launch{followLatest=true;newWhileReading=false;listState.animateScrollToItem(0)}},modifier=Modifier.align(Alignment.BottomEnd).padding(12.dp)){
    Icon(Icons.Default.ArrowDownward,null);Spacer(Modifier.width(4.dp));Text(if(newWhileReading)"Tin mới" else "Mới nhất")
  }
  }
  if(quoteUnavailable)AlertDialog(onDismissRequest={quoteUnavailable=false},title={Text("Tin nhắn không còn khả dụng")},text={Text("Tin nhắn gốc có thể chưa được lưu hoặc đã bị xóa.")},confirmButton={TextButton(onClick={quoteUnavailable=false}){Text("Đóng")}})
  missingQuote?.let{q->AlertDialog(onDismissRequest={missingQuote=null},title={Text("Tin nhắn được trích dẫn")},text={Column(Modifier.heightIn(max=320.dp).verticalScroll(rememberScrollState())){Text(q.text.take(4000))}},confirmButton={TextButton(onClick={missingQuote=null}){Text("Đóng")}})}
}
