package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
class ConversationQueueTest{
 @Test fun restoresUnsentInOrder(){assertEquals("A\n\nB\n\nDraft",ConversationQueue.restoredDraft("Draft",listOf("A","B")))}
}
