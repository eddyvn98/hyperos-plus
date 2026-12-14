package com.hyperosplus.app.ai
internal data class MimiMessageFlags(val pinned:Boolean=false,val reaction:String="",val hidden:Boolean=false)
internal object MimiMessagePolicy{
  const val WINDOW=240
  val reactions=listOf("👍","❤️","😂","😮","😢","🙏")
}
