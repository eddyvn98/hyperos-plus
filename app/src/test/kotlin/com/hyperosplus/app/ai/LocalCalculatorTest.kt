package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
class LocalCalculatorTest{
 @Test fun computesAndRejectsBadInput(){
   val block=RichResponse.parse("""{"type":"calculator","title":"Tổng","inputs":[{"id":"p","label":"Giá","value":12},{"id":"q","label":"SL","value":3}],"expression":["*","p","q"],"unit":"đ"}""") as RichBlock.Calculator
   assertEquals(36.0,checkNotNull(LocalCalculator.initial(block)),0.0)
   assertEquals(60.0,checkNotNull(LocalCalculator.evaluate(block.expression,mapOf("p" to 15.0,"q" to 4.0))),0.0)
   assertNull(LocalCalculator.evaluate(CalcExpr.Binary("/",CalcExpr.Constant(1.0),CalcExpr.Constant(0.0)),emptyMap()))
   assertNull(RichResponse.parse("""{"type":"calculator","title":"X","inputs":[{"id":"p","label":"Giá","value":12}],"expression":["execute","p",1]}"""))
 }
 @Test fun pieRequiresPositiveTotal(){
   assertNotNull(RichResponse.parse("""{"type":"chart","title":"Tỷ lệ","kind":"pie","points":[{"label":"A","value":1}]}"""))
   assertNull(RichResponse.parse("""{"type":"chart","title":"Tỷ lệ","kind":"pie","points":[{"label":"A","value":-1}]}"""))
 }
}
