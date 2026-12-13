package com.hyperosplus.app.ai

/** Only model transport is replaceable; permissions, tool execution and journals stay native. */
internal fun interface GraphPlanner{
  suspend fun ask(cfg:AiConfig,goal:String,system:String):AiReply
}
internal object GraphPlanners{
  private val native=GraphPlanner{cfg,goal,system->DashScopeClient.chat(cfg,goal,system=system)}
  private val koog=Regex("(?i)^\\s*agent\\s+koog\\s*:")
  fun isKoog(text:String)=koog.containsMatchIn(text)
  fun select(text:String):GraphPlanner{
    if(!isKoog(text))return native
    return try{
      Class.forName("com.hyperosplus.app.ai.KoogGraphPlanner").getDeclaredConstructor().newInstance() as GraphPlanner
    }catch(_:ReflectiveOperationException){throw AiFailure("Koog chỉ có trong bản debug thử nghiệm (-PmimiKoog=true).")}
      catch(_:LinkageError){throw AiFailure("Koog chưa tương thích với bản build này. Không tự gửi lại bằng client khác.")}
  }
}
