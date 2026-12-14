package com.hyperosplus.app.ai
internal data class MimiMessageFlags(val pinned:Boolean=false,val reaction:String="",val hidden:Boolean=false)
internal object MimiMessagePolicy{
  const val WINDOW=240
  const val UI_BYTES=8_000_000L
  const val ORIGINAL_MAX=8_000_000
  fun window(messages:List<TimelineMessage>,latest:Boolean):List<TimelineMessage>{
    val ordered=if(latest)messages.asReversed()else messages
    val result=ArrayList<TimelineMessage>()
    var used=0L
    for(message in ordered){
      val bytes=2L*(message.row.user.length+message.row.answer.length)+256
      if(result.isNotEmpty()&&(result.size>=WINDOW||used+bytes>UI_BYTES))break
      result.add(message);used+=bytes
    }
    return if(latest)result.asReversed()else result
  }
  const val DELETED="[Tin nhắn đã xóa]"
  val reactions=listOf("👍","❤️","😂","😮","😢","🙏")
}

internal data class MimiMedia(val kind:String,val name:String,val mime:String,val bytes:ByteArray){
  init{
    require(kind in setOf("image","text","voice","file")&&name.length in 1..160&&bytes.size in 1..(if(kind=="file")MimiMessagePolicy.ORIGINAL_MAX else 4_000_000))
    require(if(kind=="file")mime in setOf("application/pdf","application/vnd.openxmlformats-officedocument.wordprocessingml.document","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","text/plain") else mime==when(kind){"image"->"image/jpeg";"voice"->"audio/wav";else->"text/plain"})
  }
}
internal data class MimiMediaInfo(val owner:String,val position:Int,val kind:String,val name:String,val mime:String,val size:Int)
