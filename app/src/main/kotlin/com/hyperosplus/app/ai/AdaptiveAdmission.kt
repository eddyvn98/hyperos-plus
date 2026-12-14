package com.hyperosplus.app.ai

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** Called only by the main-confined chat runtime. Waiting never consumes an execution slot. */
internal class AdaptiveAdmission{
  private var active=0
  private var longActive=0
  private var lastSample=0L
  private var cachedLimit=2
  private var cooldownUntil=0L
  companion object{
    fun capacity(heapHeadroom:Long,lowMemory:Boolean,cores:Int):Int{
      if(lowMemory||heapHeadroom<32L*1024*1024)return 1
      if(heapHeadroom<96L*1024*1024)return 2
      if(heapHeadroom<192L*1024*1024)return 3
      return (cores/2).coerceIn(3,6)
    }
    fun longCapacity(capacity:Int)=(capacity-1).coerceAtLeast(1)
  }
  private fun target(ctx:Context):Int{
    val now=SystemClock.elapsedRealtime()
    if(now-lastSample>=2000||lastSample==0L){
      val runtime=Runtime.getRuntime()
      val used=runtime.totalMemory()-runtime.freeMemory()
      val available=runtime.maxMemory()-used
      val info=ActivityManager.MemoryInfo()
      val low=runCatching{ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(info);info.lowMemory}.getOrDefault(false)
      cachedLimit=capacity(available,low,runtime.availableProcessors())
      lastSample=now
    }
    return if(now<cooldownUntil)1 else cachedLimit
  }
  suspend fun acquire(ctx:Context,longWork:Boolean){
    while(true){
      currentCoroutineContext().ensureActive()
      val limit=target(ctx)
      if(active<limit&&(!longWork||longActive<longCapacity(limit))){
        active++
        if(longWork)longActive++
        return
      }
      delay(150)
    }
  }
  fun release(longWork:Boolean){
    check(active>0)
    active--
    if(longWork){check(longActive>0);longActive--}
  }
  fun providerFailure(message:String){
    if(Regex("\\b429\\b").containsMatchIn(message))cooldownUntil=SystemClock.elapsedRealtime()+60_000
  }
}
