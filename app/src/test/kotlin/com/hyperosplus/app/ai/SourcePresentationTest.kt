package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class SourcePresentationTest{
  @Test fun newSourcesDeduplicateAndKeepExactUrls(){
    val urls=listOf("https://www.example.com/Policy?Code=AbC","https://example.org/terms","https://www.example.com/Policy?Code=AbC")
    val text="Answer"+SourcePresentation.fence(urls)
    val source=parseAgentWebMarkdown(text).filterIsInstance<MarkdownBlock.Rich>().single().data as RichBlock.Sources
    assertEquals(2,source.items.size)
    assertEquals("example.com",source.items[0].site)
    assertEquals("/Policy",source.items[0].path)
    assertEquals(urls[0],source.items[0].url)
    assertTrue(RichResponse.plain(text).contains(urls[0]))
    assertFalse(RichResponse.plain(text).contains("ong-ui"))
  }
  @Test fun existingNumberedAppendixRendersOneCompactBlock(){
    val text="## Nguồn do DashScope trả về\n- [Nguồn 1](https://example.com/a)\n- [Nguồn 2](https://example.com/b)\n\nTiếp theo"
    val blocks=parseAgentWebMarkdown(text)
    val sources=blocks.filterIsInstance<MarkdownBlock.Rich>().single().data as RichBlock.Sources
    assertEquals(2,sources.items.size)
    assertEquals("example.com",sources.items[1].site)
    assertTrue(blocks.last() is MarkdownBlock.Paragraph)
  }
  @Test fun unsafeUrlsAndOrdinaryLists(){
    assertNull(RichResponse.parse("""{"type":"sources","urls":["https://user:pass@example.com/"]}"""))
    assertTrue(SourcePresentation.entries(listOf("file:///private","https://127.0.0.1/")).isEmpty())
    val blocks=parseAgentWebMarkdown("## Nội dung\n- [Nguồn 1](https://example.com/a)")
    assertTrue(blocks.none{it is MarkdownBlock.Rich})
  }
}
