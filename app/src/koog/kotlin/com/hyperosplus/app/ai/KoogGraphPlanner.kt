package com.hyperosplus.app.ai

import ai.koog.http.client.KoogHttpClient
import ai.koog.http.client.okhttp.fromOkHttpClient
import ai.koog.prompt.Prompt
import ai.koog.prompt.executor.clients.dashscope.DashscopeClientSettings
import ai.koog.prompt.executor.clients.dashscope.DashscopeLLMClient
import ai.koog.prompt.executor.clients.dashscope.DashscopeModels
import ai.koog.prompt.executor.clients.dashscope.DashscopeParams
import io.github.oshai.kotlinlogging.KotlinLogging
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Experimental Koog 1.3 planner/reviewer transport. Only the validated DashScope endpoint. */
internal class KoogGraphPlanner:GraphPlanner{
  override suspend fun ask(cfg:AiConfig,goal:String,system:String):AiReply{
    val endpoint=AiPolicy.endpoint(cfg.endpoint)?:throw AiFailure("Endpoint Koog không hợp lệ.")
    require(AiPolicy.validKey(cfg.key)&&AiPolicy.validModel(cfg.textModel)&&cfg.textModel.startsWith("qwen"))
    val ok=OkHttpClient.Builder()
      .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
      .callTimeout(90,TimeUnit.SECONDS).connectTimeout(15,TimeUnit.SECONDS).readTimeout(90,TimeUnit.SECONDS)
      .addInterceptor{chain->
        val request=chain.request()
        if(request.url.toString()!=endpoint||request.method!="POST")throw java.io.IOException("Endpoint bị chặn")
        chain.proceed(request.newBuilder().header("Authorization","Bearer "+cfg.key).build())
      }.build()
    val transport=KoogHttpClient.fromOkHttpClient("MimiKoog",KotlinLogging.logger{},ok)
    val client=DashscopeLLMClient(settings=DashscopeClientSettings(
      baseUrl=endpoint.substringBefore("/compatible-mode"),chatCompletionsPath=endpoint),httpClient=transport)
    try{
      val model=DashscopeModels.QWEN_PLUS.copy(id=cfg.textModel)
      val instruction=system
      val prompt=Prompt.build("mimi-planner",DashscopeParams(maxTokens=1800,enableSearch=false,
        parallelToolCalls=false)){
        system(instruction);user(goal)
      }
      return GraphMeter.track({reply:AiReply->reply.tokens}){
        val response=client.execute(prompt,model,emptyList())
        if(response.finishReason!=null&&response.finishReason!="stop")throw AiFailure("Koog trả phản hồi chưa hoàn tất.")
        val text=response.textContent()
        if(text.isBlank())throw AiFailure("Koog chưa trả kế hoạch.")
        AiReply(text,response.metaInfo.totalTokensCount?.takeIf{it>0})
      }
    }finally{
      client.close();ok.dispatcher.cancelAll();ok.connectionPool.evictAll()
    }
  }
}
