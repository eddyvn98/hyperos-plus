package com.hyperosplus.app.ai

/** Conservative per-request budget, not a promise of provider maximum or measured tokenization. */
internal object ModelCapabilities{
  private val wide=setOf("qwen4-max","qwen3.8-flash","kimi-k3.1-pro")
  fun contextBytes(model:String,hasImage:Boolean,effort:String="medium"):Int{
    if(hasImage)return 48_000
    if(model !in wide)return 100_000
    return when(effort){
      "high","max"->1_200_000 // ~400k estimated tokens, within wide-window model input limits
      "low"->240_000
      else->600_000
    }
  }
  fun outputTokens(model:String,hasImage:Boolean):Int{
    if(hasImage)return 4096
    return if(model in wide)16_384 else 8192
  }
}
