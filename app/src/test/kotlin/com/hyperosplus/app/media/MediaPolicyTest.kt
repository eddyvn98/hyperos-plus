package com.hyperosplus.app.media
import org.junit.Assert.*
import org.junit.Test
class MediaPolicyTest {
  @Test fun recognizesPublicLinks(){
    assertEquals("https://www.tiktok.com/@demo/video/123",MediaPolicy.fromPrompt("Xem clip https://www.tiktok.com/@demo/video/123"))
    assertNotNull(MediaPolicy.publicVideoUrl("https://x.com/demo/status/123"))
    assertNotNull(MediaPolicy.publicVideoUrl("https://www.facebook.com/reel/123"))
    assertNotNull(MediaPolicy.publicVideoUrl("https://youtu.be/abcdefgh"))
  }
  @Test fun rejectsUnsafeAndNonVideoLinks(){
    assertNull(MediaPolicy.publicVideoUrl("https://tiktok.com.evil.example/@demo/video/123"))
    assertNull(MediaPolicy.publicVideoUrl("https://user:pass@www.tiktok.com/@demo/video/123"))
    assertNull(MediaPolicy.publicVideoUrl("http://www.tiktok.com/@demo/video/123"))
    assertNull(MediaPolicy.publicVideoUrl("https://x.com/demo"))
    assertNull(MediaPolicy.publicVideoUrl("https://x.com/demo/status/123?access_token=secret"))
  }
  @Test fun boundedSampling(){
    assertEquals(1,MediaPolicy.frameTimes(500).size)
    assertEquals(75,MediaPolicy.frameTimes(600000).size)
    assertTrue(MediaPolicy.frameTimes(549000).last()<549000)
    assertEquals("09:09",MediaPolicy.clock(549000))
  }
  @Test fun notDownloadTwoLinksOrUnrelatedRequests(){
    assertNull(MediaPolicy.fromPrompt("Xem https://x.com/demo/status/123 https://x.com/demo/status/456"))
    assertNull(MediaPolicy.fromPrompt("Dịch URL https://x.com/demo/status/123"))
  }
}
