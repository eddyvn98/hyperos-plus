package com.hyperosplus.app.ai
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MimiDictationTest{
  @Test fun partialTextIsReplacedAndFinalIsNotDuplicated(){
    val text=MimiDictationText()
    fun event(type:String,id:String)=JSONObject().put("type",type).put("item_id",id)
    val partial="conversation.item.input_audio_transcription.text"
    val final="conversation.item.input_audio_transcription.completed"
    assertEquals("xin",text.accept(event(partial,"a").put("stash","xin")))
    assertEquals("xin chào",text.accept(event(partial,"a").put("text","xin ").put("stash","chào")))
    assertEquals("Xin chào.",text.accept(event(final,"a").put("transcript","Xin chào.")))
    assertNull(text.accept(event(partial,"a").put("stash","old")))
    assertNull(text.accept(event("response.text.text","b").put("text","translation")))
    assertEquals("Xin chào. Mimi",text.accept(event(partial,"c").put("stash","Mimi")))
    assertEquals("Xin chào. Mimi",text.snapshot())
  }
  @Test fun imageKindsAreDistinctAndBackwardCompatible(){
    val kinds=List(8){MimiMessagePolicy.imageKind(it)}
    assertEquals(8,kinds.distinct().size)
    assertEquals("image",kinds.first())
    assertTrue(kinds.all{MimiMessagePolicy.isImageKind(it)})
    assertFalse(MimiMessagePolicy.isImageKind("image_9"))
    assertTrue(MimiMessagePolicy.canAppendImage(emptyList(),byteArrayOf(1)))
    assertFalse(MimiMessagePolicy.canAppendImage(List(8){byteArrayOf(1)},byteArrayOf(2)))
  }
}
