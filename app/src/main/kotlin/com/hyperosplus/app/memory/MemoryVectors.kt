package com.hyperosplus.app.memory

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 128-d signed 8-bit quantized vector, stored inside the encrypted memory record. */
internal object MemoryVectors {
  const val DIMENSIONS = 128
  fun valid(value:String) = value.length==DIMENSIONS*2 && value.all { it in '0'..'9'||it in 'a'..'f' }
  fun encode(values:List<Double>):String {
    require(values.size==DIMENSIONS && values.all { it.isFinite() })
    val scale=values.maxOf { abs(it) }
    require(scale>0.0)
    return values.joinToString("") { ((it/scale*127).roundToInt().coerceIn(-127,127) and 255).toString(16).padStart(2,'0') }
  }
  fun cosine(a:String,b:String):Double {
    if(!valid(a)||!valid(b)) return 0.0
    var dot=0.0;var aa=0.0;var bb=0.0
    for(i in 0 until DIMENSIONS) {
      val x=a.substring(i*2,i*2+2).toInt(16).toByte().toDouble()
      val y=b.substring(i*2,i*2+2).toInt(16).toByte().toDouble()
      dot+=x*y;aa+=x*x;bb+=y*y
    }
    return if(aa==0.0||bb==0.0) 0.0 else (dot/sqrt(aa*bb)).coerceIn(-1.0,1.0)
  }
}
