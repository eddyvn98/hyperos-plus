package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
class RichResponseTest {
 @Test fun validChartAndRejectInvalid(){
   assertTrue(RichResponse.parse("""{"type":"chart","title":"Test","points":[{"label":"A","value":-3}]}""") is RichBlock.Chart)
   assertNull(RichResponse.parse("""{"type":"script","code":"alert(1)"}"""))
   assertNull(RichResponse.parse("""{"type":"chart","title":"X","points":[]}"""))
 }
 @Test fun followupsAndSafeLinks(){
   assertTrue(RichResponse.parse("""{"type":"followups","items":["Tiếp tục"]}""") is RichBlock.FollowUps)
   assertFalse(RichResponse.linksafe("file:///data/private"))
   assertTrue(RichResponse.linksafe("https://example.com"))
 }
}
