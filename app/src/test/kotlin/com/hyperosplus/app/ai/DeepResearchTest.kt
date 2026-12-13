package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
class DeepResearchTest{
  @Test fun planAndFallback(){
    assertTrue(DeepResearch.requested("Nghiên cứu sâu lịch sử Morphe"))
    assertFalse(DeepResearch.requested("Tìm Morphe"))
    val plan=DeepResearch.plan("""{"queries":["Morphe lịch sử","Morphe phiên bản"]}""","Nghiên cứu sâu Morphe")
    assertEquals(2,plan.size);assertEquals("Morphe lịch sử",plan[0])
    val fallback=DeepResearch.plan("""{"queries":["unrelated","other topic"]}""","Nghiên cứu sâu Morphe")
    assertEquals(2,fallback.size);assertTrue(fallback.all{it.contains("Morphe")})
  }
  @Test fun checkpointRoundTrip(){
    val job=ResearchJob("id","owner","Nghiên cứu sâu Morphe","https://example.com","model",
      listOf("Morphe lịch sử","Morphe phiên bản"),listOf(ResearchFinding("evidence",listOf("https://example.com/a"),true)),"web")
    assertEquals(job,DeepResearch.decode(DeepResearch.encode(job)))
    assertTrue(DeepResearch.sourceAppendix(job).contains("https://example.com/a"))
  }
}
