package com.hyperosplus.app.ai

import org.json.JSONObject

/** Single policy registry for planning, execution budgets and checkpoint validation. */
internal object GraphToolRegistry{
  internal data class Tool(val id:String,val label:String,val cost:Int,val parallel:Boolean,val description:String)
  val tools=listOf(
    Tool("memory","Bộ nhớ",1,true,"arg rỗng hoặc từ khóa mở rộng liên quan trực tiếp mục tiêu; chỉ tìm trong hội thoại cục bộ."),
    Tool("calculate","Tính toán",1,true,"arg là object {title,inputs:[{id,label,value,unit}],expression,unit}; expression là số, id, hoặc [op,left,right]; op +,-,*,/,pow,min,max."),
    Tool("page","Đọc trang",1,true,"arg là URL đã được người dùng cung cấp."),
    Tool("search","Tìm web",2,false,"arg là chuỗi rỗng, tìm công khai bằng chính yêu cầu hiện tại."),
    Tool("browser","Duyệt nhiều trang",3,false,"arg là URL đã được người dùng cung cấp; đọc tối đa 3 trang cùng host."),
    Tool("skill","Kỹ năng",2,false,"arg là một trong ANALYSIS, WRITING, DEBUG, PLAN, COMPARE."),
    Tool("device","Dữ liệu đã duyệt",2,false,"arg rỗng; chỉ dùng dữ liệu người dùng vừa duyệt, không điều khiển thêm ứng dụng."),
    Tool("team","Nhóm chuyên gia",3,false,"arg là 2–3 vai trò khác nhau, phân cách dấu phẩy: ANALYST,RESEARCHER,WRITER,ENGINEER,REVIEWER. Chỉ phân tích dữ liệu hiện có."),
    Tool("dynamic","Kỹ năng đã duyệt",3,false,"arg là mã kỹ năng@phiên bản trong danh sách được cấp."),
    Tool("finish","Hoàn thành",0,false,"arg là kế hoạch tổng hợp ngắn, tối đa 1200 ký tự.")
  )
  fun definition(id:String)=tools.firstOrNull{it.id==id}
  fun cost(id:String)=definition(id)?.cost?.coerceAtLeast(1)?:1
  fun available(id:String,scope:AgentGraph.Scope)=when(id){
    "page","browser"->scope.web&&scope.urls.isNotEmpty()
    "search"->scope.search
    "memory"->!scope.device
    "device"->scope.device
    "team"->!scope.device
    "dynamic"->!scope.device&&scope.skills.isNotEmpty()
    else->definition(id)!=null
  }
  fun permitted(a:AgentGraph.Action,scope:AgentGraph.Scope):Boolean{
    if(!available(a.tool,scope))return false
    return when(a.tool){
      "memory"->a.arg.isEmpty()||(a.arg.length<=240&&com.hyperosplus.app.memory.MemoryPolicy.safe(a.arg)&&SessionRecall.terms(a.arg).intersect(SessionRecall.terms(scope.question)).isNotEmpty())
      "search","device"->a.arg.isEmpty()
      "page","browser"->a.arg in scope.urls
      "skill"->GeneralSkill.entries.any{it.name==a.arg}
      "team"->a.arg.split(",").let{roles->roles.size in 2..3&&roles.distinct().size==roles.size&&roles.all{r->Specialist.entries.any{it.name==r}}}
      "dynamic"->scope.skills.any{it.ref==a.arg}
      "calculate"->try{a.arg.length<=4000&&LocalCalculator.parse(JSONObject(a.arg)).inputs.isNotEmpty()}catch(_:Exception){false}
      "finish"->a.arg.length in 1..1200
      else->false
    }
  }
  fun describe(scope:AgentGraph.Scope)=tools.filter{available(it.id,scope)}.joinToString("\n"){
    it.id+" (ngân sách "+it.cost+"): "+it.description+(if(it.id in setOf("page","browser"))" URL: "+scope.urls.joinToString(", ") else "")+(if(it.id=="dynamic")"\n"+scope.skills.joinToString("\n"){s->s.ref+" · "+s.title+" · "+s.roles.joinToString(","){r->r.name}} else "")
  }
  fun budget(effort:String,question:String):Int=when(effort){
    "max"->8
    "high"->6
    "low"->4
    else->if(question.length>350||Regex("\\b(sau do|dong thoi|nhieu nguon)\\b").containsMatchIn(SessionRecall.normalize(question)))6 else 4
  }
}
