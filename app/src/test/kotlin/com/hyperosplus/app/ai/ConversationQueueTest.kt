package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
class ConversationQueueTest{
 @Test fun restoresUnsentInOrder(){assertEquals("A\n\nB\n\nDraft",ConversationQueue.restoredDraft("Draft",listOf("A","B")))}
 @Test fun incompleteIsNotCompleted(){
   val turns=listOf(ChatTurn("A","full"))
   assertTrue(ConversationQueue.completed("A","full",turns))
   assertFalse(ConversationQueue.completed("B","partial",turns))
   assertFalse(ConversationQueue.completed("B","",turns))
 }
}
