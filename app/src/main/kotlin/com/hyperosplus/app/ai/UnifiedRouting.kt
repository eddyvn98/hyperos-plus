package com.hyperosplus.app.ai

/** Deterministic, zero-extra-model-call route selection shared by executor and task journal. */
internal enum class AgentRoute(val label:String){
  ATTACHMENT("Dữ liệu đính kèm"),VIDEO("Video"),BROWSER_AGENT("Duyệt nhiều trang"),
  BROWSER("Đọc trang"),SKILL("Kỹ năng"),RESEARCH("Nghiên cứu sâu"),DOCUMENT("Tài liệu"),
  IMAGE("Hình ảnh"),GRAPH("Agent Graph"),WEB("Nghiên cứu web"),CHAT("Chat")
}
internal object UnifiedRouting{
  private val complex=Regex("\\b(phan tich|so sanh|lap ke hoach|nghien cuu|danh gia|tinh toan|debug|sua loi|roadmap|compare|analyze)\\b")
  private val depth=Regex("\\b(chi tiet|toan dien|nhieu buoc|nhieu nguon|tung buoc|kiem chung|kiem tra|phuong an|chuyen gia|chi phi|rui ro|trade.off|detailed|comprehensive)\\b")
  private val fast=Regex("^(?:xin chao|chao mimi|cam on|thanks|thank you|hello|hi)[.! ]*$")
  private val translate=Regex("^(?:dich (?:sang )?(?:tieng anh|tieng viet|tieng trung)|translate (?:to )?(?:english|vietnamese|chinese))\\s*:")
  private val webRead=Regex("(?iu)^\\s*(?:đọc|tóm tắt|phân tích|kiểm tra nội dung|read|summarize)\\s+(?:trang(?: web)?\\s+)?(https://[^\\s<>\\[\\]()]+)(?:\\s+.*)?$")
  private val schedule=Regex("^(?:hay |giup toi )?(?:moi (?:ngay|tuan|thang|gio)|hang (?:ngay|tuan|thang|gio)|theo doi .{1,160} (?:va bao|bao toi|thong bao)|kiem tra .{1,160} (?:moi |hang )|every (?:day|week|hour)|monitor .{1,160} and (?:notify|alert))\\b")
  fun isSimple(text:String):Boolean{
    val q=SessionRecall.normalize(text.trim())
    return q.length<=240&&(fast.matches(q)||translate.containsMatchIn(q))&&!SessionRecall.explicit(text)&&!WebResearchPolicy.requested(text)
  }
  fun scheduleSuggestion(text:String):Boolean{
    if(text.length !in 8..1000)return false
    val q=SessionRecall.normalize(text.trim())
    if(q.endsWith("?")||Regex("\\b(bao nhieu|tai sao|la gi|nen khong|how much|how many|why)\\b").containsMatchIn(q))return false
    return schedule.containsMatchIn(q)
  }
  fun graph(text:String):Boolean{
    if(AgentGraph.requested(text))return true
    if(UnifiedIntelligence.continuation(text))return false
    if(text.length !in 1..6000||isSimple(text)||SessionRecall.explicit(text))return false
    val q=SessionRecall.normalize(text)
    return complex.containsMatchIn(q)&&(depth.containsMatchIn(q)||q.length>=220)
  }
  fun naturalPage(text:String):BrowserQuery?{
    if(!WebResearchPolicy.allowed(text)||SessionRecall.explicit(text))return null
    val m=webRead.matchEntire(text)?:return null
    val url=PublicPageBrowser.validated(m.groupValues[1].trimEnd('.',',',';',':'))?:return null
    return BrowserQuery(url.toString(),text)
  }
  fun route(r:QueuedChat):AgentRoute=when{
    r.appReadParts.isNotEmpty()||r.image!=null&&r.creative==null||r.documentText.isNotBlank()&&r.creative==null||r.input!=r.user->AgentRoute.ATTACHMENT
    r.recovery!=null||r.creative?.kind==CreativeKind.VIDEO->AgentRoute.VIDEO
    r.creative?.kind?.document==true->AgentRoute.DOCUMENT
    r.creative?.kind==CreativeKind.IMAGE->AgentRoute.IMAGE
    r.researchRecovery!=null->AgentRoute.RESEARCH
    r.restoredRoute!=null->r.restoredRoute
    r.plain&&BrowserAgent.requested(r.user)->AgentRoute.BROWSER_AGENT
    r.plain&&(PublicPageBrowser.requested(r.user)||r.web&&naturalPage(r.user)!=null)->AgentRoute.BROWSER
    r.plain&&GeneralSkillEngine.requested(r.user)->AgentRoute.SKILL
    r.plain&&DeepResearch.requested(r.user)->AgentRoute.RESEARCH
    r.plain&&r.web&&ContextualWeb.requiresPublic(r.user)&&!Regex("(?iu)^\\s*(?:agent(?:\\s+koog)?|mimi|tự xử lý)\\s*:").containsMatchIn(r.user)->AgentRoute.CHAT
    r.plain&&graph(r.user)->AgentRoute.GRAPH
    else->AgentRoute.CHAT
  }
  fun config(cfg:AiConfig,text:String,auto:Boolean):AiConfig{
    // Opt-in fast model ONLY on narrow standalone, low-risk prompts. Never silently switch on failure.
    if(!auto||!isSimple(text)||cfg.effort in setOf("high","max"))return cfg
    return cfg.copy(textModel="qwen3.8-flash",effort="low")
  }
  fun recallNeeded(text:String)=!isSimple(text)
  fun learnNeeded(text:String)=!isSimple(text)
}
