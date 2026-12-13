package com.hyperosplus.app.ai

/** Persist only the same user-visible question already stored in chat; never API keys or attachment bytes. */
internal data class TaskCheckpoint(
  val id:String,val owner:String,val question:String,val kind:String,val stage:String,
  val model:String,val endpoint:String,val web:Boolean,val notified:Boolean=false
){
  val canRetry get()=kind in setOf("chat","browser","browser-agent","skill","graph","document","image")
  fun restore(cfg:AiConfig):QueuedChat?{
    if(!canRetry||cfg.textModel!=model||AiPolicy.endpoint(cfg.endpoint)!=endpoint)return null
    val creative=if(kind in setOf("document","image"))CreativeArtifacts.route(question,false)?:return null else null
    if(creative!=null&&(creative.kind==CreativeKind.VIDEO||creative.edit))return null
    return QueuedChat(id,question,cfg,web,creative=creative)
  }
  companion object{
    fun of(owner:String,r:QueuedChat,stage:String):TaskCheckpoint{
      val kind=when{
        r.appReadParts.isNotEmpty()||r.image!=null||r.documentText.isNotBlank()||r.input!=r.user->"attachment"
        r.recovery!=null||r.creative?.kind==CreativeKind.VIDEO->"video"
        r.plain&&BrowserAgent.requested(r.user)->"browser-agent"
        r.plain&&PublicPageBrowser.requested(r.user)->"browser"
        r.plain&&GeneralSkillEngine.requested(r.user)->"skill"
        r.researchRecovery!=null||(r.plain&&DeepResearch.requested(r.user))->"research"
        r.creative?.kind?.document==true->"document"
        r.creative?.kind==CreativeKind.IMAGE->"image"
        r.plain&&AgentGraph.requested(r.user)->"graph"
        else->"chat"
      }
      return TaskCheckpoint(r.id,owner,r.user,kind,stage,r.config.textModel,AiPolicy.endpoint(r.config.endpoint).orEmpty(),r.web)
    }
  }
}
