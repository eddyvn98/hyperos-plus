package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test
import org.jsoup.Jsoup

class OfflineDomBrowserTest {
  @Test fun removesExternalExecutablesAndInstallsPolicy(){
    val doc=Jsoup.parse(OfflineDomBrowser.isolatedHtml("<script src='https://example.com/x.js'></script><iframe src='https://example.com'></iframe><script>document.body.innerText='ok'</script>"))
    assertTrue(doc.select("script[src],iframe").isEmpty())
    assertEquals(1,doc.select("script").size)
    assertTrue(doc.select("meta[http-equiv]").first()!!.attr("content").contains("connect-src 'none'"))
  }
  @Test fun optsIntoJsExplicitly(){
    assertEquals(true,PublicPageBrowser.query("browser js: https://example.com đọc")?.renderJs)
    assertEquals(false,PublicPageBrowser.query("browser: https://example.com đọc")?.renderJs)
  }
}
