package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class AdaptiveUiTest{
  private fun parse(body:String)=RichResponse.parse("""{"type":"adaptive","version":1,"body":$body}""")
  private val form="""{"type":"form","title":"Chi phí","submit":"Tính tổng","fields":[{"id":"qty","label":"Số lượng","kind":"slider","initial":5,"min":1,"max":9,"step":2},{"id":"note","label":"Ghi chú","kind":"text","initial":"","required":true},{"id":"choice","label":"Loại","kind":"select","initial":"A","options":["A","B"]},{"id":"extra","label":"Thêm","kind":"checkbox","initial":false}]}"""
  @Test fun validatesFormAndDraft(){
    val block=(parse(form) as RichBlock.Adaptive).value as AdaptiveBlock.Form
    assertNull(AdaptiveUi.draft(block,emptyMap()))
    val result=AdaptiveUi.draft(block,mapOf("qty" to "6.8","note" to "thử","extra" to "true"))
    assertNotNull(result);assertTrue(result!!.contains("7.0"));assertTrue(result.contains("Có"))
    assertNull(AdaptiveUi.draft(block,mapOf("note" to "ok","choice" to "C")))
  }
  @Test fun rejectsUnknownActionsAndInvalidSliders(){
    assertNull(parse(form.replace("\"submit\":\"Tính tổng\"","\"submit\":\"Tính tổng\",\"action\":\"send_email\"")))
    assertNull(parse(form.replace("\"step\":2","\"step\":0")))
    assertNull(parse(form.replace("\"initial\":5","\"initial\":4")))
    assertNull(parse(form.replace("\"id\":\"note\"","\"id\":\"qty\"")))
    assertNull(parse("""{"type":"links","title":"Bad","items":[{"label":"X","url":"file:///data/private"}]}"""))
    assertNull(RichResponse.parse("""{"type":"adaptive","version":2,"body":$form}"""))
  }
  @Test fun plotPreservesNumericXAndRejectsUnsortedLine(){
    val body="""{"type":"plot","title":"Plot","kind":"line","series":[{"label":"A","points":[{"x":2,"y":-1},{"x":9,"y":3}]},{"label":"B","points":[{"x":2,"y":0},{"x":7,"y":2}]}]}"""
    val plot=(parse(body) as RichBlock.Adaptive).value as AdaptiveBlock.Plot
    assertEquals(9.0,plot.series.first().points.last().x,0.0)
    assertNull(parse(body.replace("\"x\":9","\"x\":1")))
    val bounds=PlotBounds.of(plot)
    assertEquals(0f,bounds.x(2.0),0.001f);assertEquals(1f,bounds.x(9.0),0.001f)
  }
  @Test fun layoutDepthAndMediaIdsAreBounded(){
    val metrics="""{"type":"metrics","title":"Stats","items":[{"label":"A","value":"1"}]}"""
    val layout="""{"type":"layout","title":"Summary","columns":2,"children":[$metrics,$metrics]}"""
    assertTrue((parse(layout) as RichBlock.Adaptive).value is AdaptiveBlock.Layout)
    assertNull(parse("""{"type":"layout","title":"Nested","columns":1,"children":[$layout]}"""))
    assertNull(parse("""{"type":"gallery","title":"Bad","items":[{"id":"../file","kind":"IMAGE"}]}"""))
  }
  @Test fun persistentStateKeysSeparateBlocks(){
    val a=InteractiveStateCodec.key(0,form)
    val b=InteractiveStateCodec.key(1,form)
    assertNotEquals(a,b);assertTrue(InteractiveStateCodec.validKey(a))
    val values=mapOf("qty" to "3","extra" to "true","note" to "thử")
    assertEquals(values,InteractiveStateCodec.decode(InteractiveStateCodec.encode(values)))
    assertTrue(runCatching{InteractiveStateCodec.encode(mapOf("../" to "bad"))}.isFailure)
  }
  @Test fun streamingOnlyRendersClosedBlocks(){
    val raw="{\"type\":\"adaptive\",\"version\":1,\"body\":"+form+"}"
    val fence="\u0060\u0060\u0060"
    val open="Nội dung\n"+fence+"ong-ui\n"+raw
    assertFalse(parseAgentWebMarkdown(open,true).any{it is MarkdownBlock.Rich})
    assertTrue(parseAgentWebMarkdown(open+"\n"+fence,true).any{it is MarkdownBlock.Rich})
    assertFalse(parseAgentWebMarkdown(open+"\n"+fence+"other",true).any{it is MarkdownBlock.Rich})
    assertTrue(RichResponse.plain(open+"\n"+fence).contains("Số lượng"))
  }
}
