package com.hyperosplus.app.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.BitmapFactory
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun AgentWebTopBar(
  title: String, enabled: Boolean, onMenu: () -> Unit,onSearch:(()->Unit)?=null,onLibrary:(()->Unit)?=null,onCall:(()->Unit)?=null,onProfile:(()->Unit)?=null,avatar:ByteArray?=null,
) {
  Surface(color = MaterialTheme.colorScheme.background) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically) {
      Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
        IconButton(enabled = enabled, onClick = onMenu) { Icon(Icons.Default.Menu, "Menu Mimi") }
      }
      if(onProfile!=null){Row(Modifier.weight(1f).clickable(onClick=onProfile).padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically){MimiAvatar(avatar,title,Modifier.size(38.dp));Text(title,Modifier.weight(1f).padding(start=8.dp),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleMedium)}}
      else if (title != "New chat") Text(title, Modifier.weight(1f), maxLines = 1,
        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
      else Spacer(Modifier.weight(1f))
      onLibrary?.let{IconButton(onClick=it){Icon(Icons.Default.FolderOpen,"Thư viện")}}
      onCall?.let{IconButton(enabled=enabled,onClick=it){Icon(Icons.Default.Call,"Gọi Mimi")}}
      if(onSearch!=null)IconButton(onClick=onSearch){Icon(Icons.Default.Search,"Tìm tin nhắn")}else Spacer(Modifier.size(48.dp))
    }
  }
}

@Composable
internal fun AgentWebEmptyState() {
  Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp)) {
    AgentMascot(MascotState.IDLE,96.dp)
    Text("Tôi có thể giúp gì?", fontSize = 26.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
  }
}

@Composable
internal fun AgentWebMessageList(
  history: List<ChatTurn>, lastUser: String, answer: String, busy: Boolean,
  onCopy: (String) -> Unit, onRegenerate: () -> Unit, canRegenerate:Boolean=true,
  mascotState:MascotState=MascotState.IDLE,
  onFollowUp:((String)->Unit)?=null,
  onExport:((String)->Unit)?=null,
  uiStore:AgentWebHistoryStore?=null,uiOwner:String="",historyOffset:Int=0,
) {
  val latestCompleted = answer.isNotBlank() && history.lastOrNull()?.assistant == answer &&
    history.lastOrNull()?.user == lastUser
  val previous = if (latestCompleted) history.dropLast(1) else history
  previous.forEachIndexed { i,turn ->
    key(uiOwner,historyOffset+i){
      AgentWebUserBubble(turn.user)
      AgentWebAssistantMessage(turn.assistant, onCopy, regenerate = null,
        onFollowUp=if(busy)null else onFollowUp,uiScope=uiStore?.let{UiTurnScope(it,uiOwner,historyOffset+i)})
    }
  }
  if (lastUser.isNotBlank()) AgentWebUserBubble(lastUser)
  if(mascotState!=MascotState.IDLE) {
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
      AgentMascot(mascotState,44.dp)
      Text(mascotState.label,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
    }
  }
  if (answer.isNotBlank()) {
    AgentWebAssistantMessage(answer, onCopy, regenerate = if (busy || !canRegenerate) null else onRegenerate,
      onFollowUp=if(busy)null else onFollowUp,onExport=if(busy)null else onExport,streaming=busy,
      uiScope=if(latestCompleted&&!busy)uiStore?.let{UiTurnScope(it,uiOwner,historyOffset+history.lastIndex)} else null)
  }
}

@Composable
internal fun AgentWebUserBubble(text: String,modifier:Modifier=Modifier) {
  BoxWithConstraints(modifier.fillMaxWidth().padding(top = 4.dp)) {
    Box(Modifier.align(Alignment.CenterEnd).widthIn(max = maxWidth * 0.9f)) {
      Surface(shape = RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp),
        color = if (MaterialTheme.colorScheme.background.luminance() < 0.2f)
          MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.secondaryContainer) {
        SelectionContainer {
          Text(text, Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            fontSize = 15.sp, lineHeight = 28.sp)
        }
      }
    }
  }
}

@Composable
internal fun AgentWebAssistantMessage(
  text: String, onCopy: (String) -> Unit, regenerate: (() -> Unit)?,
  onFollowUp:((String)->Unit)?=null,onExport:((String)->Unit)?=null,streaming:Boolean=false,uiScope:UiTurnScope?=null,compactActions:Boolean=false,onReply:(()->Unit)?=null,showActions:Boolean=true,
) {
  // The live mascot belongs to the status row, not to every historical answer.
  // Keep the entire content width available to Markdown, tables and rich blocks.
  Column(Modifier.fillMaxWidth().padding(top = 4.dp).testTag("agent-assistant-response"),
    verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Box(Modifier.fillMaxWidth().testTag("agent-assistant-content")) {
      AgentWebMarkdown(text,onFollowUp=onFollowUp,streaming=streaming,uiScope=uiScope)
    }
    if(!showActions){ /* timeline owns the message actions */ }
    else if(compactActions){
      if(!streaming){
        var menu by remember{mutableStateOf(false)}
        Box(Modifier.align(Alignment.End)){
          IconButton(onClick={menu=true},modifier=Modifier.size(32.dp)){Icon(Icons.Default.MoreVert,"Tùy chọn",Modifier.size(16.dp))}
          DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
            onReply?.let{reply->DropdownMenuItem(text={Text("Trả lời")},onClick={menu=false;reply()})}
            DropdownMenuItem(text={Text("Sao chép")},onClick={menu=false;onCopy(RichResponse.plain(text))})
            onExport?.let{save->DropdownMenuItem(text={Text("Xuất PDF")},onClick={menu=false;save(RichResponse.plain(text))})}
          }
        }
      }
    }else Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
      IconButton(onClick = { onCopy(RichResponse.plain(text)) }) { Icon(Icons.Default.ContentCopy, "Copy response", Modifier.size(18.dp)) }
      onExport?.let{save->IconButton(onClick={save(RichResponse.plain(text))}){Icon(Icons.Default.Share,"Xuất phản hồi",Modifier.size(18.dp))}}
      regenerate?.let {
        IconButton(onClick = it) { Icon(Icons.Default.Refresh, "Regenerate response", Modifier.size(19.dp)) }
      }
    }
  }
}

@Composable
internal fun AgentWebComposer(
  value: String, model: String, effort: String, enabled: Boolean, micEnabled: Boolean, busy: Boolean,
  status: String, tokens: Int?, onValueChange: (String) -> Unit,
  onModel: (String) -> Unit, onEffort: (String) -> Unit,
  onTools: () -> Unit, onMic: () -> Unit, onSend: () -> Unit, onStop: () -> Unit,
  recording:Boolean=false,attachment:String="",attachmentReady:Boolean=false,onAttachmentPreview:()->Unit={},onRemoveAttachment:()->Unit={},
  queueAllowed:Boolean=false,toolsEnabled:Boolean=enabled,queued:Int=0,minimal:Boolean=false,
  replyQuote:MimiMessageQuote?=null,onCancelReply:()->Unit={},onJumpReply:()->Unit={},focusRequest:Int=0,voiceReady:Boolean=false,onRemoveVoice:()->Unit={},
  photoDrafts:List<ByteArray> = emptyList(),onRemovePhoto:(Int)->Unit={},
  dictating:Boolean=false,dictationFinishing:Boolean=false,onCamera:(()->Unit)?=null,cameraEnabled:Boolean=toolsEnabled,
) {
  val focus = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  var modelMenu by remember { mutableStateOf(false) }
  var effortMenu by remember { mutableStateOf(false) }
  val requester=remember{FocusRequester()}
  LaunchedEffect(focusRequest){if(focusRequest>0&&enabled){requester.requestFocus();keyboard?.show()}}
  Surface(modifier = Modifier.fillMaxWidth().testTag("agent-composer"), color = MaterialTheme.colorScheme.background) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
        if(queued>0)Text("Đang chờ: "+queued+" yêu cầu",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        if (status.isNotBlank()) Text(
          status,
          Modifier.padding(start = 12.dp, end = 12.dp, bottom = 4.dp), maxLines = 2,
          style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
      Surface(modifier=Modifier.fillMaxWidth().testTag("agent-input-shell"),shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shadowElevation = 2.dp) {
        Column(Modifier.fillMaxWidth().animateContentSize().padding(6.dp)) {
          replyQuote?.let{quote->Row(Modifier.fillMaxWidth().padding(start=6.dp),verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick=onJumpReply,modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=4.dp)){
              Column(Modifier.fillMaxWidth()){
                Text(if(quote.ref.assistant)"Trả lời Mimi" else "Trả lời bạn",color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelMedium)
                Text(quote.preview,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
              }
            }
            IconButton(onClick=onCancelReply){Icon(Icons.Default.Close,"Bỏ trả lời")}
          }}
          if(voiceReady)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("Bản ghi âm sẽ gửi kèm",Modifier.weight(1f).padding(start=8.dp),style=MaterialTheme.typography.labelMedium);IconButton(onClick=onRemoveVoice){Icon(Icons.Default.Close,"Bỏ bản ghi âm")}}
          if(photoDrafts.isNotEmpty())MimiPhotoDraftStrip(photoDrafts,enabled&&toolsEnabled,onRemovePhoto)
          if(attachment.isNotBlank()) Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
            TextButton(enabled=enabled,onClick=onAttachmentPreview,modifier=Modifier.weight(1f)){Icon(Icons.Default.Description,null);Text(attachment,maxLines=1,overflow=TextOverflow.Ellipsis)}
            IconButton(enabled=enabled&&toolsEnabled,onClick=onRemoveAttachment){Icon(Icons.Default.Close,"Bỏ đính kèm")}
          }
          if(minimal){
            Row(Modifier.fillMaxWidth().testTag("agent-actions"),verticalAlignment=Alignment.Bottom){
              IconButton(enabled=toolsEnabled,onClick=onTools,modifier=Modifier.size(48.dp).testTag("agent-add")){Icon(Icons.Default.Add,"Thêm đính kèm")}
              BasicTextField(value,onValueChange,enabled=enabled,readOnly=dictating,minLines=1,maxLines=5,
                textStyle=TextStyle(color=MaterialTheme.colorScheme.onSurface,fontSize=16.sp,lineHeight=23.sp),
                cursorBrush=SolidColor(MaterialTheme.colorScheme.primary),modifier=Modifier.weight(1f).heightIn(min=48.dp).focusRequester(requester).testTag("agent-input"),
                decorationBox={inner->Box(Modifier.padding(vertical=12.dp)){if(value.isEmpty())Text("Nhắn tin...",color=MaterialTheme.colorScheme.onSurfaceVariant);inner()}})
              IconButton(enabled=micEnabled&&!busy&&!dictationFinishing&&(enabled||recording),onClick=onMic,modifier=Modifier.size(44.dp).testTag("agent-mic")){
                val micIcon=if(recording)Icons.Default.Stop else Icons.Default.Mic
                Icon(micIcon,if(recording)"Dừng ghi âm" else "Ghi âm")
              }
        val showSend=value.isNotBlank()||attachmentReady||attachment.isNotBlank()||photoDrafts.isNotEmpty()||dictating||voiceReady||onCamera==null
        val canSend=enabled&&!dictationFinishing&&(value.isNotBlank()||attachmentReady||dictating||voiceReady)&&(!busy||queueAllowed)
        val actionEnabled=if(showSend)canSend else cameraEnabled&&enabled
        IconButton(enabled=actionEnabled,onClick={if(showSend)onSend()else onCamera?.invoke()},modifier=Modifier.size(48.dp).testTag(if(showSend)"agent-send" else "agent-camera")){
          Surface(Modifier.size(40.dp),shape=CircleShape,color=if(actionEnabled)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant){Box(contentAlignment=Alignment.Center){Icon(if(showSend)Icons.Default.ArrowUpward else Icons.Default.CameraAlt,if(showSend)"Gửi tin nhắn" else "Chụp ảnh",tint=if(actionEnabled)MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)}}
        }
            }
          }else{
          BasicTextField(value, onValueChange, enabled = enabled, minLines = 1, maxLines = 4,
            textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, lineHeight = 25.sp),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRequester(requester).testTag("agent-input"),
            decorationBox = { inner ->
              Box(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                if (value.isEmpty()){
                  val hint=if(minimal)
                    "Nhắn tin cho Mimi..."
                  else
                    "Hỏi bất kỳ điều gì"
                  Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                inner()
              }
            })
          Row(Modifier.fillMaxWidth().testTag("agent-actions"), verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = toolsEnabled, onClick = onTools, modifier = Modifier.size(48.dp)) {
              Icon(Icons.Default.Add, "Đính kèm")
            }
            if(!minimal){
            TextButton(enabled = enabled, onClick = { focus.clearFocus(); keyboard?.hide(); modelMenu = true },
              modifier = Modifier.weight(1.45f).heightIn(min = 48.dp).testTag("agent-model"),
              contentPadding = PaddingValues(horizontal = 2.dp)) {
              Text(model, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge)
              Icon(Icons.Default.ArrowDropDown, "Choose model", Modifier.size(16.dp))
            }
            TextButton(enabled = enabled && AgentModelPolicy.effortLevels(model).isNotEmpty(),
              onClick = { focus.clearFocus(); keyboard?.hide(); effortMenu = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("agent-effort"),
              contentPadding = PaddingValues(horizontal = 2.dp)) {
              Text(effort, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge)
              Icon(Icons.Default.ArrowDropDown, "Choose effort", Modifier.size(16.dp))
            }
            }else Spacer(Modifier.weight(1f))
            // Separate stable targets. Typing cannot turn a microphone tap into a send.
            IconButton(enabled = micEnabled && !busy && (enabled || recording), onClick = onMic,
              modifier = Modifier.size(48.dp).testTag("agent-mic")) {
              Icon(if(recording) Icons.Default.Stop else Icons.Default.Mic, if(recording)"Dừng ghi âm" else "Nhập giọng nói")
            }
            val canSend = enabled && (value.isNotBlank() || attachmentReady) && (!busy||queueAllowed)
            val stop=busy&&!canSend
            IconButton(enabled = busy || canSend, onClick = if (stop) onStop else onSend,
              modifier = Modifier.size(48.dp).testTag("agent-send")) {
              Surface(Modifier.size(36.dp), shape = CircleShape,
                color = if (busy || canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(if (stop) Icons.Default.Stop else Icons.Default.ArrowUpward,
                    if (stop) "Stop response" else "Send message", Modifier.size(22.dp),
                    tint = if (busy || canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
            }
          }
          }
        }

      }
    }
    if (modelMenu) AgentSelectionSheet("Mô hình", AgentModelPolicy.options.map { it.id }, model,
      onSelect = { onModel(it); modelMenu = false }, onDismiss = { modelMenu = false })
    if (effortMenu) AgentSelectionSheet("Mức độ lập luận", AgentModelPolicy.effortLevels(model), effort,
      onSelect = { onEffort(it); effortMenu = false }, onDismiss = { effortMenu = false })
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentSelectionSheet(
  title: String, options: List<String>, selected: String,
  onSelect: (String) -> Unit, onDismiss: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
    Text(title, Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
      style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    options.forEach { option ->
      Surface(onClick = { onSelect(option) }, color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
          verticalAlignment = Alignment.CenterVertically) {
          Text(option, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
          if (option == selected) Icon(Icons.Default.Check, "Selected")
        }
      }
    }
    Spacer(Modifier.height(24.dp))
    }
  }
}

@Composable
internal fun AgentWebSidebar(
  conversations: List<AgentWebConversation>, activeId: String,
  onSelect: (String) -> Unit, onNew: () -> Unit,
  onPin: (String, Boolean) -> Unit, onRename: (String, String) -> Unit, onDelete: (String) -> Unit,
  onAutomation: () -> Unit, onSettings: () -> Unit, enabled:Boolean=true,
  searchHistory: suspend (String) -> Set<String> = { emptySet() },
  runningIds:Set<String> = emptySet(),
  onArtifacts:(()->Unit)?=null,
  onExtensions:(()->Unit)?=null,continuous:Boolean=false,buildLabel:String="",profileName:String="Mimi",
) {
  if(continuous){
    Column(Modifier.fillMaxSize().padding(12.dp)){
      Text(profileName,Modifier.padding(12.dp),style=MaterialTheme.typography.titleLarge)
      SidebarAction(Icons.Default.Schedule,"Hoạt động",onAutomation)
      onArtifacts?.let{SidebarAction(Icons.Default.FolderOpen,"Thư viện",it)}
      onExtensions?.let{SidebarAction(Icons.Default.Settings,"MCP và kỹ năng",it)}
      Spacer(Modifier.weight(1f))
      SidebarAction(Icons.Default.Settings,"Cài đặt",onSettings)
      if(buildLabel.isNotBlank())Text(buildLabel,Modifier.padding(start=16.dp,bottom=8.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
    return
  }
  var query by remember { mutableStateOf("") }
  var searching by remember { mutableStateOf(false) }
  var renameTarget by remember { mutableStateOf<AgentWebConversation?>(null) }
  var deleteTarget by remember { mutableStateOf<AgentWebConversation?>(null) }
  var matched by remember{mutableStateOf<Set<String>>(emptySet())}
  LaunchedEffect(query,conversations){matched=emptySet();if(query.isNotBlank()){kotlinx.coroutines.delay(200);matched=try{searchHistory(query)}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){emptySet()}}}
  val filtered = conversations.filter { query.isBlank()||it.title.contains(query.trim(),true)||it.id in matched }
  Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
    SidebarAction(Icons.Default.Schedule, "Tác vụ", onAutomation)
    onArtifacts?.let{SidebarAction(Icons.Default.AttachFile, "Tệp Mimi", it)}
    onExtensions?.let{SidebarAction(Icons.Default.Settings, "MCP và kỹ năng", it)}
    if (searching) OutlinedTextField(query, { query = it.take(100) }, singleLine = true,
      placeholder = { Text("Tìm hội thoại") }, leadingIcon = { Icon(Icons.Default.Search, null) },
      shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
      val renameDialog: (String, String) -> Unit = { id, _ -> renameTarget = conversations.find { it.id == id } }
      val deleteDialog: (String) -> Unit = { id -> deleteTarget = conversations.find { it.id == id } }
      ConversationGroup("Đã ghim", filtered.filter { it.pinned }, activeId, onSelect, onPin, renameDialog, deleteDialog,enabled,runningIds)
      ConversationGroup("Gần đây", filtered.filterNot { it.pinned }, activeId, onSelect, onPin, renameDialog, deleteDialog,enabled,runningIds)
      if (filtered.isEmpty()) Text("Không có hội thoại", Modifier.padding(12.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      Button(onClick = onNew, enabled=enabled, shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00A6F0), contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        Icon(Icons.Default.Edit, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Mới")
      }
      Spacer(Modifier.weight(1f))
      IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
        Icon(Icons.Default.Search, "Search chats")
      }
      IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
    }
    Spacer(Modifier.height(8.dp))
  }
  renameTarget?.let { target ->
    var title by remember(target.id) { mutableStateOf(target.title) }
    AlertDialog(onDismissRequest = { renameTarget = null }, title = { Text("Đổi tên hội thoại") },
      text = { OutlinedTextField(title, { title = it.take(80) }, singleLine = true) },
      confirmButton = { TextButton(enabled = title.isNotBlank(), onClick = {
        onRename(target.id, title); renameTarget = null
      }) { Text("Lưu") } },
      dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Hủy") } })
  }
  deleteTarget?.let { target ->
    AlertDialog(onDismissRequest = { deleteTarget = null }, title = { Text("Xóa hội thoại?") },
      text = { Text("“${target.title}” và ký ức tự học liên quan sẽ bị xóa. Tệp video được quản lý riêng trong Tác vụ.") },
      confirmButton = { TextButton(onClick = { onDelete(target.id); deleteTarget = null }) { Text("Xóa") } },
      dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Hủy") } })
  }
}

@Composable
private fun ConversationGroup(
  label: String, items: List<AgentWebConversation>, activeId: String,
  onSelect: (String) -> Unit, onPin: (String, Boolean) -> Unit,
  onRename: (String, String) -> Unit, onDelete: (String) -> Unit,enabled:Boolean,runningIds:Set<String>,
) {
  if (items.isEmpty()) return
  Text(label, Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
  items.forEach { item ->
    var menu by remember(item.id) { mutableStateOf(false) }
    Surface(onClick = { onSelect(item.id) }, enabled=enabled,shape = RoundedCornerShape(10.dp),
      color = if (item.id == activeId) MaterialTheme.colorScheme.secondaryContainer
      else MaterialTheme.colorScheme.surface) {
      Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if(item.id in runningIds){CircularProgressIndicator(Modifier.size(12.dp),strokeWidth=2.dp);Spacer(Modifier.width(8.dp))}
        Text(item.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
          fontWeight = if (item.id == activeId) FontWeight.SemiBold else FontWeight.Normal)
        Box {
          IconButton(enabled=enabled,onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Chat actions") }
          DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(if (item.pinned) "Bỏ ghim" else "Ghim") }, onClick = {
              onPin(item.id, !item.pinned); menu = false
            })
            DropdownMenuItem(text = { Text("Đổi tên") }, onClick = { onRename(item.id, item.title); menu = false })
            DropdownMenuItem(text = { Text("Xóa") }, onClick = { onDelete(item.id); menu = false })
          }
        }
      }
    }
  }
}

@Composable
private fun SidebarAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
  TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().height(48.dp),
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)) {
    Icon(icon, null); Spacer(Modifier.width(12.dp)); Text(label); Spacer(Modifier.weight(1f))
  }
}

internal sealed interface MarkdownBlock {
  data class Heading(val level: Int, val text: String) : MarkdownBlock
  data class Paragraph(val text: String) : MarkdownBlock
  data class Bullet(val text: String, val number: String? = null) : MarkdownBlock
  data class Quote(val text: String) : MarkdownBlock
  data class Code(val text: String) : MarkdownBlock
  data class Table(val headers:List<String>,val rows:List<List<String>>):MarkdownBlock
  data class Rich(val data:RichBlock):MarkdownBlock
  data object Rule:MarkdownBlock
}

@Composable
internal fun AgentWebMarkdown(text: String,onFollowUp:((String)->Unit)?=null,streaming:Boolean=false,uiScope:UiTurnScope?=null) {
  val blocks = remember(text,streaming) { parseAgentWebMarkdown(text,streaming) }
  SelectionContainer {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      blocks.forEachIndexed { index,block ->
        when (block) {
          is MarkdownBlock.Code -> Surface(shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant) {
            Text(block.text, Modifier.fillMaxWidth().padding(12.dp),
              fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 20.sp)
          }
          is MarkdownBlock.Heading -> MarkdownInline(block.text,
            style = when (block.level) {
              1 -> MaterialTheme.typography.headlineSmall
              2 -> MaterialTheme.typography.titleLarge
              else -> MaterialTheme.typography.titleMedium
            }, fontWeight = FontWeight.SemiBold)
          is MarkdownBlock.Bullet -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(block.number ?: "•", modifier = Modifier.widthIn(min = 18.dp))
            Box(Modifier.weight(1f)) { MarkdownInline(block.text) }
          }
          is MarkdownBlock.Quote -> Surface(color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(4.dp, 12.dp, 12.dp, 4.dp)) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) { MarkdownInline(block.text, fontStyle = FontStyle.Italic) }
          }
          is MarkdownBlock.Paragraph -> MarkdownInline(block.text)
          is MarkdownBlock.Table -> RichTable(block.headers,block.rows){MarkdownInline(it,style=MaterialTheme.typography.bodySmall)}
          is MarkdownBlock.Rich -> {
            val state=if(streaming)null else uiScope?.let{UiBlockScope(it,InteractiveStateCodec.key(index,block.data.toString()))}
            CompositionLocalProvider(LocalUiBlockScope provides state,LocalUiStreaming provides streaming){
              key(state?.key?:index,block.data){DisableSelection{RichResponseView(block.data,onFollowUp)}}
            }
          }
          MarkdownBlock.Rule -> HorizontalDivider()
        }
      }
    }
  }
}

@Composable
private fun MarkdownInline(
  text: String, style: TextStyle = MaterialTheme.typography.bodyLarge,
  fontWeight: FontWeight? = null, fontStyle: FontStyle? = null,
) {
  val linkColor = MaterialTheme.colorScheme.primary
  val codeColor = MaterialTheme.colorScheme.surfaceVariant
  val content = remember(text, style, fontWeight, fontStyle, linkColor, codeColor) {
    buildAnnotatedString {
      var cursor = 0
      AGENTWEB_INLINE.findAll(text).forEach { match ->
        appendInline(text.substring(cursor, match.range.first), fontWeight, fontStyle)
        val token = match.value
        when {
          token.startsWith("**") -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(token.removeSurrounding("**")) }
          token.startsWith("`") -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeColor)) {
            append(token.removeSurrounding("`"))
          }
          token.startsWith("[") -> {
            val parts = AGENTWEB_LINK.matchEntire(token)
            val url = parts?.groups?.get(2)?.value
            if (url != null && RichResponse.linksafe(url)) withLink(LinkAnnotation.Url(url)) {
              withStyle(SpanStyle(color = linkColor, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)) {
                append(parts.groups[1]?.value.orEmpty())
              }
            } else append(token)
          }
          token.startsWith("https://") -> {
            val clean = token.trimEnd('.', ',', ';', ':', '!', '?', ')', ']')
            val trail = token.removePrefix(clean)
            if (RichResponse.linksafe(clean)) withLink(LinkAnnotation.Url(clean)) {
              withStyle(SpanStyle(color = linkColor, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)) {
                append(clean)
              }
            } else append(clean)
            if (trail.isNotEmpty()) appendInline(trail, fontWeight, fontStyle)
          }
          token.startsWith("*") -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(token.removeSurrounding("*")) }
          else -> append(token)
        }
        cursor = match.range.last + 1
      }
      appendInline(text.substring(cursor), fontWeight, fontStyle)
    }
  }
  Text(content, style = style)
}

private fun AnnotatedString.Builder.appendInline(text: String, weight: FontWeight?, style: FontStyle?) {
  withStyle(SpanStyle(fontWeight = weight, fontStyle = style)) { append(text) }
}

private val AGENTWEB_INLINE = Regex("(\\*\\*[^*]+\\*\\*|\\*[^*\\n]+\\*|`[^`\\n]+`|\\[[^]\\n]+]\\(https://[^)\\s]+\\)|https://[^\\s<>]+)")
private val AGENTWEB_LINK = Regex("\\[([^]]+)]\\((https://[^)\\s]+)\\)")
private val BARE_URL_REGEX = Regex("https://[^\\s<>]+")

internal fun linkifiedText(text: String, linkColor: androidx.compose.ui.graphics.Color): AnnotatedString = buildAnnotatedString {
  var cursor = 0
  BARE_URL_REGEX.findAll(text).forEach { match ->
    append(text.substring(cursor, match.range.first))
    val token = match.value
    val clean = token.trimEnd('.', ',', ';', ':', '!', '?', ')', ']')
    val trail = token.removePrefix(clean)
    if (RichResponse.linksafe(clean)) withLink(LinkAnnotation.Url(clean)) {
      withStyle(SpanStyle(color = linkColor, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)) {
        append(clean)
      }
    } else append(clean)
    if (trail.isNotEmpty()) append(trail)
    cursor = match.range.last + 1
  }
  append(text.substring(cursor))
}

internal fun parseAgentWebMarkdown(text: String,streaming:Boolean=false): List<MarkdownBlock> {
  val result = mutableListOf<MarkdownBlock>()
  val lines = text.replace("\r\n", "\n").split("\n")
  var index = 0
  while (index < lines.size) {
    val line = lines[index]
    if (line.trimStart().startsWith("```")) {
      val language=line.trim().removePrefix("```").trim()
      val code = StringBuilder()
      index++
      while (index < lines.size && lines[index].trim()!="```") {
        if (code.isNotEmpty()) code.append('\n')
        code.append(lines[index]); index++
      }
      val closed=index<lines.size
      if(closed)index++
      if(language=="ong-ui"){
        if(closed){val block=RichResponse.parse(code.toString());if(block!=null)result.add(MarkdownBlock.Rich(block))else result.add(MarkdownBlock.Code(code.toString()))}
        else if(!streaming)result.add(MarkdownBlock.Code(code.toString()))
      }else result.add(MarkdownBlock.Code(code.toString()))
      continue
    }
    val content = line.trim()
    val legacySources=SourcePresentation.legacy(lines,index)
    if(legacySources!=null){
      result.add(MarkdownBlock.Rich(RichBlock.Sources(legacySources.first)))
      index=legacySources.second
      continue
    }
    fun cells(value:String)=value.trim().trim('|').split('|').map{it.trim()}
    if(content.contains("|")&&index+1<lines.size){
      val headers=cells(content);val delimiter=cells(lines[index+1])
      if(headers.size in 2..12&&delimiter.size==headers.size&&delimiter.all{Regex("^:?-{3,}:?$").matches(it)}){
        index+=2;val rows=mutableListOf<List<String>>()
        while(index<lines.size&&lines[index].contains("|")&&cells(lines[index]).size==headers.size&&rows.size<200){rows.add(cells(lines[index]));index++}
        result.add(MarkdownBlock.Table(headers,rows));continue
      }
    }
    when {
      content.isEmpty() -> Unit
      content in setOf("---","***","___")->result.add(MarkdownBlock.Rule)
      content.startsWith("### ") -> result.add(MarkdownBlock.Heading(3, content.drop(4)))
      content.startsWith("## ") -> result.add(MarkdownBlock.Heading(2, content.drop(3)))
      content.startsWith("# ") -> result.add(MarkdownBlock.Heading(1, content.drop(2)))
      content.startsWith("> ") -> result.add(MarkdownBlock.Quote(content.drop(2)))
      content.startsWith("- ") || content.startsWith("* ") -> result.add(MarkdownBlock.Bullet(content.drop(2)))
      ORDERED_LIST.containsMatchIn(content) -> {
        val match = ORDERED_LIST.find(content)!!
        result.add(MarkdownBlock.Bullet(match.groupValues[2], match.groupValues[1] + "."))
      }
      else -> result.add(MarkdownBlock.Paragraph(content))
    }
    index++
  }
  return result
}

private val ORDERED_LIST = Regex("^(\\d+)\\.\\s+(.+)$")

@Composable private fun MimiPhotoDraftStrip(photos:List<ByteArray>,enabled:Boolean,onRemove:(Int)->Unit){
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(6.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
    photos.forEachIndexed{index,bytes->
      key(bytes){
        val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,bytes){value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=4})?.asImageBitmap()}}
        Box(Modifier.size(92.dp).clip(RoundedCornerShape(12.dp))){
          Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.surfaceVariant){
            val t=thumb
            if(t!=null)Image(t,"Ảnh "+(index+1),Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
          }
          Surface(modifier=Modifier.align(Alignment.TopEnd).padding(2.dp),shape=CircleShape,color=MaterialTheme.colorScheme.surface){
            IconButton(enabled=enabled,onClick={onRemove(index)},modifier=Modifier.size(40.dp).testTag("remove-photo-"+index)){
              Icon(Icons.Default.Close,"Bỏ ảnh "+(index+1),Modifier.size(20.dp))
            }
          }
        }
      }
    }
  }
}
