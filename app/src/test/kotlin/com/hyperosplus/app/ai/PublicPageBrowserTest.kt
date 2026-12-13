package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
class PublicPageBrowserTest{
 @Test fun rejectsLocalAndNonHttps(){
   assertNull(PublicPageBrowser.validated("http://example.com"))
   assertNull(PublicPageBrowser.validated("https://localhost"))
   assertNull(PublicPageBrowser.validated("https://user@example.com"))
   for(ip in listOf("127.0.0.1","10.1.2.3","169.254.169.254","192.168.1.1","172.16.0.1","100.64.0.1","::1")){
     assertFalse(ip,PublicPageBrowser.publicAddress(InetAddress.getByName(ip)))
   }
   assertTrue(PublicPageBrowser.publicAddress(InetAddress.getByName("8.8.8.8")))
 }
 @Test fun extractsVisibleTextAndLinks(){
   val page=PublicPageBrowser.extract("https://example.com/","<title>T</title><body>hello<script>hidden</script><a href='/two'>next</a></body>")
   assertEquals("T",page.title)
   assertFalse(page.text.contains("hidden"))
   assertEquals("https://example.com/two",page.links.single().second)
 }
}
