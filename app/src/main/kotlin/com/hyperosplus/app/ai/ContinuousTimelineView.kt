package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A single bubble renderer for incoming and outgoing messages. */
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun MimiChatBubble(
  assistant:Boolean, modifier:Modifier=Modifier, onMenu:()->Unit, content:@Composable ColumnScope.()->Unit
){
  val colors=MaterialTheme.colorScheme
  Surface(
    modifier=modifier.testTag(if(assistant)"mimi-bubble-incoming" else "mimi-bubble-outgoing")
      .combinedClickable(onClick={},onLongClickLabel="Thao tác tin nhắn",onLongClick=onMenu),
    shape=RoundedCornerShape(17.dp),
    color=if(assistant)colors.surfaceVariant else colors.primaryContainer,
    contentColor=if(assistant)colors.onSurfaceVariant else colors.onPrimaryContainer
  ){
    Column(Modifier.padding(horizontal=12.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp),content=content)
  }
}

/** Only completed long answers are folded. Streaming and rich actions remain unchanged. */
@Composable internal fun MimiFoldableAnswer(
  stableKey:String, text:String, complete:Boolean, content:@Composable ()->Unit
){
  val preview=remember(text,complete){
    if(!complete||text.length<=700) "" else {
      val plain=RichResponse.plain(text).trim()
      if(plain.length<=620) "" else plain.take(560).substringBeforeLast(' ').ifBlank{plain.take(560)}+"…"
    }
  }
  var fullAnswer by remember(stableKey){mutableStateOf(false)}
  if(preview.isNotBlank()&&!fullAnswer)Text(preview,style=MaterialTheme.typography.bodyLarge)
  else content()
  if(preview.isNotBlank())TextButton(onClick={fullAnswer=!fullAnswer},contentPadding=PaddingValues(horizontal=4.dp)){
    Text(if(fullAnswer)"Thu gọn" else "Đọc tiếp")
  }
}

/** One visible chat. Work IDs and old conversation IDs are internal stable keys. */
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun ContinuousTimelineView(
  modifier:Modifier,messages:List<TimelineMessage>,runs:Map<String,ConversationRun>,revision:Int,
  store:AgentWebHistoryStore,hasMore:Boolean,loading:Boolean,query:String,unsavedOwners:Set<String>,
  onOlder:()->Unit,onCopy:(String)->Unit,onExport:(String)->Unit,onFollowUp:(TimelineMessage,String)->Unit,
  onStop:(String)->Unit,onActivity:()->Unit,onRetrySave:()->Unit,onShare:(String)->Unit,onReuse:(String)->Unit,onDelete:(TimelineMessage)->Unit,
  durableKeys:Set<String>,durableRevision:Long,jumpTarget:MimiMessageRef?,jumpRequest:Int,
  historicalWindow:Boolean,onLatest:()->Unit,onJumpHistory:(MimiMessageRef)->Unit,onHide:(List<MimiMessageRef>)->Unit,onMedia:(MimiMediaInfo)->Unit,onRedact:(List<MimiMessageRef>)->Unit,linkPreviewEnabled:Boolean=false,showArchived:Boolean=false,foregroundWorkOwner:String?=null
){
  val listState=rememberLazyListState()
  val scope=rememberCoroutineScope()
  val runningOwners=revision.let{runs.values.filter{!it.stopped&&!it.finishing&&(it.current!=null||it.pending.isNotEmpty())}.map{it.owner}.toSet()+listOfNotNull(foregroundWorkOwner)}
  var nowMs by remember{mutableStateOf(System.currentTimeMillis())}
  val noticeEnds=remember(messages){messages.asSequence().filter{it.assistant&&ContinuousTimeline.unexecutedDeviceReply(it.row)}
    .map{maxOf(it.row.at,it.row.answeredAt)+ContinuousTimeline.FAILED_NOTICE_MS}.distinct().sorted().toList()}
  LaunchedEffect(noticeEnds,showArchived){
    if(!showArchived){
      nowMs=System.currentTimeMillis()
      noticeEnds.forEach{deadline->
        if(deadline>nowMs){kotlinx.coroutines.delay((deadline-System.currentTimeMillis()).coerceAtLeast(0));nowMs=System.currentTimeMillis()}
      }
    }
  }
  val reversed=remember(messages,runningOwners,unsavedOwners,showArchived,nowMs){
    ContinuousTimeline.chatMessages(messages,runningOwners,unsavedOwners,archiveInactive=!showArchived,nowMs=nowMs).asReversed()
  }
  val newest=reversed.firstOrNull()?.key
  val newestLength=reversed.firstOrNull()?.row?.answer?.length?:0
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
  var selected by remember(query,historicalWindow){mutableStateOf<Set<MimiMessageRef>>(emptySet())}
  var selectionMode by remember(query,historicalWindow){mutableStateOf(false)}
  LaunchedEffect(messages){val visible=messages.map{it.ref}.toSet();selected=selected.intersect(visible)}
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
  LaunchedEffect(jumpRequest){if(jumpRequest>0&&!historicalWindow)jumpTarget?.let{jump(it)}}
  LaunchedEffect(jumpRequest,reversed.firstOrNull()?.key){val target=jumpTarget;if(jumpRequest>0&&target!=null&&historicalWindow&&reversed.any{it.key==target.key})jump(target)}
  if(reversed.isEmpty()){
    Box(modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
      if(loading)CircularProgressIndicator(Modifier.size(24.dp))
      else if(historicalWindow)Column(horizontalAlignment=Alignment.CenterHorizontally){Text("Không có tin nhắn trong trang này.");TextButton(onClick=onLatest){Text("Về mới nhất")}}
      else if(query.isNotBlank())Text("Không tìm thấy tin nhắn.")
      else AgentWebEmptyState()
    }
    return
  }
  val pinnedMessages by produceState(emptyList<TimelineMessage>(),durableRevision){
    value=try{kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.timelineMessagesPage(pinnedOnly=true,limit=20)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){emptyList()}
  }
  var showPinnedList by remember{mutableStateOf(false)}
  Column(modifier.fillMaxWidth()){
  if(pinnedMessages.isNotEmpty()&&!selectionMode){
    val topPinned=pinnedMessages.last()
    val pinPreview=(if(topPinned.assistant)RichResponse.plain(topPinned.row.answer)else topPinned.row.user).replace("\n"," ").trim().take(80).ifBlank{"Tin nhắn đã ghim"}
    Surface(
      color=MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.78f),
      modifier=Modifier.fillMaxWidth().testTag("pinned-banner").clickable{scope.launch{jump(topPinned.ref)}}
    ){
      Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Icon(Icons.Default.PushPin,contentDescription="Tin nhắn đã ghim",tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(18.dp))
        Column(Modifier.weight(1f)){
          Text(if(pinnedMessages.size>1)"Tin nhắn đã ghim ("+pinnedMessages.size+")" else "Tin nhắn đã ghim",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
          Text(pinPreview,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick={showPinnedList=true},contentPadding=PaddingValues(horizontal=6.dp)){Text("Xem")}
      }
    }
    HorizontalDivider()
  }
  if(selectionMode)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
    Text("Đã chọn "+selected.size,Modifier.weight(1f).padding(8.dp))
    TextButton(enabled=selected.isNotEmpty(),onClick={val text=messages.filter{it.ref in selected}.joinToString("\n\n"){if(it.assistant)RichResponse.plain(it.row.answer)else it.row.user};onCopy(text);selectionMode=false;selected=emptySet()}){Text("Chép")}
    TextButton(enabled=selected.isNotEmpty(),onClick={onRedact(selected.toList());selectionMode=false;selected=emptySet()}){Text("Xóa")}
    TextButton(onClick={selectionMode=false;selected=emptySet()}){Text("Hủy")}
  }
  BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()){
  val bubbleLimit=maxWidth*0.88f
  LazyColumn(Modifier.fillMaxSize(),state=listState,reverseLayout=true,
    contentPadding=PaddingValues(horizontal=12.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
    itemsIndexed(reversed,key={_,message->message.key}) item@{index,message->
      val row=message.row
      val run=revision.let{runs[row.owner]}
      val working=row.owner in runningOwners&&!row.complete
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
      val rawText=if(traceAt>=0)row.answer.substring(0,traceAt).trimEnd()else row.answer
      val text=if(message.assistant)PhoneReplyPresentation.visible(row.user,rawText)else rawText
      val trace=if(traceAt>=0)row.answer.substring(traceAt+traceMarker.length)else ""
      val date=Instant.ofEpochMilli(message.at.coerceAtLeast(0)).atZone(ZoneId.systemDefault())
      val stamp=date.format(DateTimeFormatter.ofPattern("HH:mm"))
      val olderDay=reversed.getOrNull(index+1)?.let{Instant.ofEpochMilli(it.at.coerceAtLeast(0)).atZone(date.zone).toLocalDate()}
      val flags by produceState(MimiMessageFlags(),message.key,durableRevision){value=try{kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.messageFlags(message.ref)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){MimiMessageFlags()}}
      fun flag(pinned:Boolean?=null,reaction:String?=null){scope.launch{try{kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.setMessageFlags(listOf(message.ref),pinned,reaction)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){}}}
      if(flags.hidden)return@item
      Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(5.dp)){
        if(date.toLocalDate()!=olderDay)Surface(
          modifier=Modifier.align(Alignment.CenterHorizontally).padding(vertical=6.dp),
          color=MaterialTheme.colorScheme.surfaceVariant,shape=RoundedCornerShape(14.dp)
        ){
          Text(date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),Modifier.padding(horizontal=10.dp,vertical=4.dp),style=MaterialTheme.typography.labelSmall)
        }
        if(selectionMode&&row.complete)Checkbox(checked=message.ref in selected,onCheckedChange={checked->selected=if(checked)selected+message.ref else selected-message.ref})
        MimiChatBubble(message.assistant,Modifier.align(if(message.assistant)Alignment.Start else Alignment.End)
          .widthIn(max=bubbleLimit).then(swipe),onMenu={menu=true}){
        if(!message.assistant){
          val quote by produceState<MimiMessageQuote?>(null,row.owner,durableRevision,durableKeys.contains(message.key)){
            value=try{kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.replyQuote(row.owner)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){null}
          }
          quote?.let{q->TextButton(onClick={scope.launch{jump(q.ref)}},modifier=Modifier.align(Alignment.End)){
            Text("↳ "+q.preview,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelMedium)
          }}
          val caption=row.user.removePrefix("[Đính kèm]").trim()
          if(caption.isNotBlank()){
            Text(linkifiedText(caption,MaterialTheme.colorScheme.primary),style=MaterialTheme.typography.bodyLarge)
            val linkUrl=remember(caption){MimiLinkPreviewParser.firstSafeUrl(caption)}
            if(linkUrl!=null)MimiLinkPreviewCard(linkUrl,fetchMetadata=linkPreviewEnabled)
          }
          val media by produceState(emptyList<MimiMediaInfo>(),row.owner,row.position,durableRevision){value=try{kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.mediaInfo(row.owner,row.position)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){emptyList()}}
          media.forEach{info->MimiMediaTile(info,store,onOpen={onMedia(info)})}
          if(media.isEmpty()&&caption.isBlank()&&row.user.startsWith("[Đính kèm]"))Text("Tệp đính kèm")
        }else{
        if(ContinuousTimeline.isEvent(row.owner))Text(row.user.removePrefix("[Mimi chủ động] "),style=MaterialTheme.typography.titleSmall)
        else if(message.showReference)TextButton(onClick={scope.launch{jump(MimiMessageRef(row.owner,row.position,false))}},contentPadding=PaddingValues(0.dp)){Text("↳ "+row.user.take(85),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
        if(text.isNotBlank()){
          MimiFoldableAnswer(message.key,text,row.complete){
            AgentWebAssistantMessage(text,onCopy,regenerate=null,onFollowUp=if(working)null else {q:String->onFollowUp(message,q)},
              onExport=onExport,streaming=!row.complete,uiScope=if(row.complete&&!unsaved)UiTurnScope(store,row.owner,row.position)else null,compactActions=true,showActions=false)
          }
          val asstLink=remember(text,row.complete){if(row.complete)MimiLinkPreviewParser.firstSafeUrl(text) else null}
          if(asstLink!=null)MimiLinkPreviewCard(asstLink,fetchMetadata=linkPreviewEnabled)
        }
        if(unsaved)TextButton(onClick=onRetrySave){Text("Chưa lưu được kết quả · Thử lưu lại")}
        if(working||!row.complete||trace.isNotBlank()||run?.graphTrace!=null||expanded){
          Row(verticalAlignment=Alignment.CenterVertically){
            if(working&&run?.status!="Đang chờ bạn xác nhận thao tác điện thoại."){
              CircularProgressIndicator(Modifier.size(13.dp),strokeWidth=2.dp)
              Spacer(Modifier.width(5.dp))
            }
            val label=when{
              working->when(run?.status){
                "Đang chờ kết quả liên quan"->"Chờ kết quả liên quan"
                "Đang chờ bạn xác nhận thao tác điện thoại."->"Chờ xác nhận"
                "Đang dừng phản hồi…"->"Đang dừng"
                else->"Đang làm việc"
              }
              !row.complete->"Đã gián đoạn"
              else->"Chi tiết công việc"
            }
            val arrow=if(expanded)
                "  ⌃"
              else
                "  ⌄"
            TextButton(onClick={expanded=!expanded},contentPadding=PaddingValues(horizontal=4.dp)){Text(label+arrow,style=MaterialTheme.typography.labelMedium)}
          }
          if(expanded){
            Surface(color=MaterialTheme.colorScheme.surfaceVariant,shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp)){
              Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                run?.let { current ->
                  Text(current.status.ifBlank { current.mascot.label }, style = MaterialTheme.typography.bodySmall)
                  if(current.routeLabel.isNotBlank()) {
                    Text(current.routeLabel, style = MaterialTheme.typography.labelSmall)
                  }
                  current.graphTrace?.let { GraphTracePanel(it) }
                  current.tokens?.let { Text("Usage: "+it+" token",style=MaterialTheme.typography.labelSmall) }
                }
                val stored by produceState(emptyList<WorkEvent>(),row.key,working){
                  if(!working)value=try{kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.workActivity(row.owner,row.position)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){emptyList()}
                }
                val events=if(working)run?.events.orEmpty()else stored
                events.forEach{e->Text(Instant.ofEpochMilli(e.at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm:ss"))+" · "+e.label,style=MaterialTheme.typography.bodySmall)}
                if(trace.isNotBlank())AgentWebMarkdown("**Nhật ký thực thi Mimi**"+trace)
                if(!working&&!row.complete)Text("Đang lưu bản trả lời dở, không còn chạy. Có thể xem tiến độ đã lưu trong Hoạt động.",style=MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                  TextButton(onClick={onFollowUp(message,"")}){Text("Bổ sung")}
                  if(working)TextButton(enabled=run?.finishing!=true,onClick={onStop(row.owner)}){Text("Dừng")}
                  else if(!row.complete){TextButton(onClick=onActivity){Text("Hoạt động")}}
                }
              }
            }
          }
        }
        }
        val body=if(!menu)"" else if(message.assistant)RichResponse.plain(text)else row.user
        Row(Modifier.align(Alignment.End),verticalAlignment=Alignment.CenterVertically){
          val delivery=if(!message.assistant&&unsaved)" · Chưa lưu" else ""
          if(flags.pinned)Text("📌 ",style=MaterialTheme.typography.labelSmall)
          if(flags.reaction.isNotBlank())Text(flags.reaction)
          Box{
            Text(stamp+delivery,Modifier.combinedClickable(onClick={menu=true},onLongClick={menu=true}),style=MaterialTheme.typography.labelSmall)
            DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
              if(row.complete&&!unsaved){
                Row(Modifier.padding(horizontal=8.dp,vertical=4.dp),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically){
                  MimiMessagePolicy.reactions.forEach{emoji->
                    val active=flags.reaction==emoji
                    Box(
                      Modifier.size(34.dp).background(if(active)MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent,CircleShape)
                        .clickable{menu=false;flag(reaction=if(active)"" else emoji)},
                      contentAlignment=Alignment.Center
                    ){Text(emoji,style=MaterialTheme.typography.titleMedium)}
                  }
                }
                HorizontalDivider()
              }
              DropdownMenuItem(text={Text("Trả lời")},onClick={menu=false;onFollowUp(message,"")})
              if(message.assistant&&row.complete&&ContinuousTimeline.isWork(row.owner))
                DropdownMenuItem(text={Text("Chi tiết công việc")},onClick={menu=false;expanded=true})
              if(body.isNotBlank()){
                DropdownMenuItem(text={Text("Sao chép")},onClick={menu=false;onCopy(body)})
                DropdownMenuItem(text={Text("Chia sẻ")},onClick={menu=false;onShare(body)})
                if(message.assistant&&row.complete)DropdownMenuItem(text={Text("Xuất PDF")},onClick={menu=false;onExport(body)})
              }
              if(!message.assistant&&!row.user.startsWith("[Đính kèm]")&&!working)
                DropdownMenuItem(text={Text("Dùng lại nội dung")},onClick={menu=false;onReuse(row.user)})
              if(query.isNotBlank()||historicalWindow)DropdownMenuItem(text={Text("Mở trong lịch sử")},onClick={menu=false;onJumpHistory(message.ref)})
              if(row.complete&&!unsaved){
                val pinLabel=if(flags.pinned)
                    "Bỏ ghim"
                  else
                    "Ghim"
                DropdownMenuItem(text={Text(pinLabel)},onClick={menu=false;flag(pinned=!flags.pinned)})

                DropdownMenuItem(text={Text("Chọn nhiều")},onClick={menu=false;selectionMode=true;selected=setOf(message.ref)})
                DropdownMenuItem(text={Text("Ẩn tin này")},onClick={menu=false;onHide(listOf(message.ref))})
                DropdownMenuItem(text={Text("Xóa tin này")},onClick={menu=false;onRedact(listOf(message.ref))})
              }
              if(row.complete&&!unsaved&&ContinuousTimeline.isWork(row.owner)&&row.position==0)
                DropdownMenuItem(text={Text("Xóa lượt chat")},onClick={menu=false;onDelete(message)})
            }
          }
        }
        }
      }
    }
    val olderLabel=if(loading)
        "Đang tải…"
      else
        "Xem tin nhắn trước"
    if(hasMore)item(key="older"){TextButton(enabled=!loading,onClick=onOlder,modifier=Modifier.fillMaxWidth()){Text(olderLabel)}}
  }
  if(historicalWindow||!atLatest&&query.isBlank())FilledTonalButton(onClick={if(historicalWindow)onLatest()else scope.launch{followLatest=true;newWhileReading=false;listState.animateScrollToItem(0)}},modifier=Modifier.align(Alignment.BottomEnd).padding(12.dp)){
    Icon(Icons.Default.ArrowDownward,null);Spacer(Modifier.width(4.dp));Text(if(newWhileReading)"Tin mới" else "Mới nhất")
  }
  }
  if(quoteUnavailable)AlertDialog(onDismissRequest={quoteUnavailable=false},title={Text("Tin nhắn không còn khả dụng")},text={Text("Tin nhắn gốc có thể chưa được lưu hoặc đã bị xóa.")},confirmButton={TextButton(onClick={quoteUnavailable=false}){Text("Đóng")}})
  }
  missingQuote?.let{q->AlertDialog(onDismissRequest={missingQuote=null},title={Text("Tin nhắn được trích dẫn")},text={Column(Modifier.heightIn(max=320.dp).verticalScroll(rememberScrollState())){Text(q.text.take(4000))}},confirmButton={TextButton(onClick={missingQuote=null;onJumpHistory(q.ref)}){Text("Mở trong lịch sử")}},dismissButton={TextButton(onClick={missingQuote=null}){Text("Đóng")}})}
  if(showPinnedList)AlertDialog(
    onDismissRequest={showPinnedList=false},
    title={Text(pinnedMessages.size.toString()+" tin nhắn đã ghim")},
    text={
      Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        pinnedMessages.asReversed().forEach{pm->
          val txt=(if(pm.assistant)RichResponse.plain(pm.row.answer)else pm.row.user).trim().take(160)
          Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.fillMaxWidth().clickable{showPinnedList=false;scope.launch{jump(pm.ref)}}){
            Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
              Text(if(pm.assistant)"Mimi" else "Bạn",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
              Text(txt.ifBlank{"Tin nhắn đã ghim"},maxLines=3,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
            }
          }
        }
      }
    },
    confirmButton={TextButton(onClick={showPinnedList=false}){Text("Đóng")}},
    dismissButton={if(pinnedMessages.isNotEmpty())TextButton(onClick={
      val refs=pinnedMessages.map{it.ref}
      showPinnedList=false
      scope.launch{try{kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.setMessageFlags(refs,pinned=false)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){}}
    }){Text("Bỏ ghim tất cả")}}
  )
}
