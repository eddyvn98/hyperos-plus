package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class MimiLinkPreviewTest{
  @Test fun extractsFirstSafeHttpsUrlAndStripsTrailingPunctuation(){
    val text="Xem tại https://github.com/eddyvn98/hyperos-plus. Sau đó kiểm tra nhé!"
    assertEquals("https://github.com/eddyvn98/hyperos-plus",MimiLinkPreviewParser.firstSafeUrl(text))
    assertNull(MimiLinkPreviewParser.firstSafeUrl("http://example.com không an toàn"))
    assertNull(MimiLinkPreviewParser.firstSafeUrl("https://127.0.0.1/admin"))
    assertNull(MimiLinkPreviewParser.firstSafeUrl("https://localhost:8080/test"))
  }

  @Test fun parsesOpenGraphMetadataSafely(){
    val html="""
      <html><head>
        <title>Fallback Title</title>
        <meta property="og:site_name" content="GitHub"/>
        <meta property="og:title" content="HyperOS Plus · Mimi"/>
        <meta property="og:description" content="Android native AI assistant"/>
      </head><body></body></html>
    """.trimIndent()
    val data=MimiLinkPreviewParser.parse("https://github.com/eddyvn98/hyperos-plus",html)
    assertNotNull(data)
    assertEquals("GitHub",data!!.siteName)
    assertEquals("HyperOS Plus · Mimi",data.title)
    assertEquals("Android native AI assistant",data.description)
    assertEquals("github.com",data.host)
  }

  @Test fun rejectsPrivateUrlsEvenWhenHtmlProvided(){
    assertNull(MimiLinkPreviewParser.parse("https://192.168.1.1/login","<title>Router</title>"))
  }

  @Test fun failedUrlExpiresAfterTtlWindow(){
    MimiLinkPreviewStore.clearForTest()
    val url="https://example.com/transient"
    val t0=1_000_000L
    assertFalse(MimiLinkPreviewStore.shouldSkipFailed(url,t0))
    MimiLinkPreviewStore.markFailed(url,t0)
    assertTrue(MimiLinkPreviewStore.shouldSkipFailed(url,t0+60_000L))
    assertFalse(MimiLinkPreviewStore.shouldSkipFailed(url,t0+MimiLinkPreviewStore.FAIL_TTL_MS+1L))
  }
}
