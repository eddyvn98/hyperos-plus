package com.hyperosplus.app.research
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class ResearchPolicyTest {
 @Test fun sourcesMustComeFromToolOutput() {
   val response = JSONObject("""{"status":"completed","output":[{"type":"web_search_call","action":{"sources":[{"url":"https://example.com/a","title":"Example"}]}},{"type":"message","content":[{"type":"output_text","text":"Plan"}]}]}""")
   val parsed = ResearchPolicy.parse(response)
   assertEquals("Plan", parsed.text)
   assertEquals("https://example.com/a", parsed.sources.single().url)
 }
 @Test(expected = IllegalArgumentException::class)
 fun rejectsAnswerWithoutToolSources() {
   ResearchPolicy.parse(JSONObject("""{"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":"https://example.com"}]}]}"""))
 }
 @Test fun onlyHttpsSourceLinks() {
   assertTrue(ResearchPolicy.validUrl("https://example.com/test"))
   assertFalse(ResearchPolicy.validUrl("intent://example.com"))
   assertFalse(ResearchPolicy.validUrl("https://user@example.com"))
 }
}
