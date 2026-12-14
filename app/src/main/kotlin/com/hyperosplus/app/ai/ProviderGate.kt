package com.hyperosplus.app.ai

import android.os.SystemClock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Admission is at the network-call boundary, not just at the conversation boundary.
 * A graph may spawn several requests; workers and optional learning share the same slots. */
internal class ProviderLane(val background:Boolean):AbstractCoroutineContextElement(Key){
  companion object Key:CoroutineContext.Key<ProviderLane>
}
internal object ProviderGate{
  private val all=Semaphore(4)
  private val background=Semaphore(3)
  private val maintenance=Semaphore(1)
  private val cooldown=AtomicLong()
  class Lease(private val bg:Boolean,private val aux:Boolean):AutoCloseable{
    override fun close(){
      all.release()
      if(bg)background.release()
      if(aux)maintenance.release()
    }
  }
  suspend fun acquire(auxiliary:Boolean=false):Lease{
    val bg=auxiliary||currentCoroutineContext()[ProviderLane]?.background==true
    var auxHeld=false
    var bgHeld=false
    try{
      if(auxiliary){maintenance.acquire();auxHeld=true}
      if(bg){background.acquire();bgHeld=true}
      while(true){
        val wait=cooldown.get()-SystemClock.elapsedRealtime()
        if(wait<=0)break
        delay(wait.coerceAtMost(1000L))
      }
      while(true){
        all.acquire()
        if(cooldown.get()<=SystemClock.elapsedRealtime())return Lease(bg,auxiliary)
        all.release()
        delay((cooldown.get()-SystemClock.elapsedRealtime()).coerceIn(1L,1000L))
      }
    }catch(e:Throwable){
      if(bgHeld)background.release()
      if(auxHeld)maintenance.release()
      throw e
    }
  }
  fun httpStatus(status:Int){
    if(status==429){
      val until=SystemClock.elapsedRealtime()+30_000
      cooldown.updateAndGet{old->maxOf(old,until)}
    }
  }
  suspend fun <T> call(auxiliary:Boolean=false,block:suspend()->T):T{
    val lease=acquire(auxiliary)
    try{return block()}finally{lease.close()}
  }
}
