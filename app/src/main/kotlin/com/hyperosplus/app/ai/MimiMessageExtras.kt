package com.hyperosplus.app.ai
internal data class MimiMessageFlags(val pinned:Boolean=false,val reaction:String="",val hidden:Boolean=false)
internal object MimiMessagePolicy{
  const val WINDOW=240
  const val DELETED="[Tin nhắn đã xóa]"
  val reactions=listOf("👍","❤️","😂","😮","😢","🙏")
}

internal data class MimiMedia(val kind:String,val name:String,val mime:String,val bytes:ByteArray){
  init{
    require(kind in setOf("image","text","voice")&&name.length in 1..160&&bytes.size in 1..4_000_000)
    require(mime==when(kind){"image"->"image/jpeg";"voice"->"audio/wav";else->"text/plain"})
  }
}
internal data class MimiMediaInfo(val owner:String,val position:Int,val kind:String,val name:String,val mime:String,val size:Int)
