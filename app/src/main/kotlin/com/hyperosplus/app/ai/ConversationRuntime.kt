package com.hyperosplus.app.ai

import kotlinx.coroutines.Job

internal data class QueuedChat(val id:String,val user:String,val config:AiConfig,val web:Boolean,
  val input:String=user,val image:ByteArray?=null,val creative:CreativeRequest?=null,val documentText:String="",val recovery:VideoJob?=null,val researchRecovery:String?=null,val appReadParts:List<String> = emptyList(),val restoredRoute:AgentRoute?=null,val parentOwner:String?=null,val steer:Boolean=false,val acceptedAt:Long=System.currentTimeMillis(),val replyRef:MimiMessageRef?=null,val media:List<MimiMedia> = emptyList(),val extraImages:List<ByteArray> = emptyList()){
  val plain get()=image==null&&extraImages.isEmpty()&&input==user&&documentText.isBlank()&&creative==null&&recovery==null&&researchRecovery==null&&appReadParts.isEmpty()
}
internal class ConversationRun(val owner:String,initial:AgentWebConversation){
  val pending=ArrayDeque<QueuedChat>()
  var job:Job?=null
  var history=initial.turns
  var digest=initial.digest
  var user=initial.activeUser
  var answer=initial.activeAnswer
  var draft=initial.draft
  var status="Đang chuẩn bị"
  var tokens:Int?=null
  var graphTrace:GraphTrace?=null
  var routeLabel:String=""
  var mascot=MascotState.RECEIVE
  var stopped=false
  var finishing=false
  var current:QueuedChat?=null
  var finishedRequestId:String?=null
  var interrupted:List<TaskCheckpoint> = emptyList()
  var lastSaved:AgentWebConversation?=null
  var parentOwner:String?=null
  var replyRef:MimiMessageRef?=null
  var pendingMedia:List<MimiMedia> = emptyList()
  var mediaPosition:Int=initial.turns.size
  var steer=false
  var deliveredInputs:List<String> = emptyList()
  var replyAt=0L
  var activityPosition=initial.turns.size
  var events:List<WorkEvent> = emptyList()
  var contextHistory:List<ChatTurn> = emptyList()
  val modelHistory get()=contextHistory+history
  val metadata=initial.copy(turns=emptyList(),activeUser="",activeAnswer="",draft="",digest=SessionDigest(),queued=emptyList())
  fun snapshot(base:AgentWebConversation):AgentWebConversation{
    val title=if(base.titleLocked)base.title else (history.firstOrNull()?.user?:user).replace(Regex("\\s+")," ").trim().take(64).ifBlank{"New chat"}
    return base.copy(title=title,updatedAt=System.currentTimeMillis(),draft=draft,turns=history,activeUser=user,activeAnswer=answer,digest=digest,queued=emptyList())
  }
}
internal object ConversationQueue {
  fun completed(user:String,answer:String,history:List<ChatTurn>):Boolean=answer.isNotBlank()&&history.lastOrNull()?.let{it.user==user&&it.assistant==answer}==true
  fun restoredDraft(draft:String,pending:List<String>):String =
    (pending+listOf(draft)).filter{it.isNotBlank()}.joinToString("\n\n")
}
