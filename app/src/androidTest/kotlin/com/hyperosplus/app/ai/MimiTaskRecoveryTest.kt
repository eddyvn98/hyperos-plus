package com.hyperosplus.app.ai
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MimiTaskRecoveryTest{
  @Test fun oldEmptyReplyIsNotRenderedButTheOriginalMessageRemains(){
    val owner=ContinuousTimeline.owner()
    val row=TimelineRow(owner,0,"Synthetic old task","",at=100,complete=false)
    val messages=ContinuousTimeline.messages(listOf(row))
    val ui=ContinuousTimeline.chatMessages(messages,emptySet(),emptySet())
    assertEquals(listOf(row.user),ui.map{it.row.user})
    assertFalse(ui.single().assistant)
    assertEquals(2,ContinuousTimeline.chatMessages(messages,setOf(owner),emptySet()).size)
  }

  @Test fun rawCommandIsShownAsNotExecutedAndNativeActionsStaySeparateFromAccessibility(){
    val raw="""{"action":"remind","minutes":5,"label":"Báo thức"}"""
    assertEquals(PhoneReplyPresentation.NOT_EXECUTED,PhoneReplyPresentation.visible("Đặt báo thức 5 phút",raw))
    assertTrue(PhoneAction.Alarm(0,0,inMinutes=5).allowsDirectHandoff())
    assertTrue(PhoneAction.DraftEmail("a@example.invalid","Synthetic","Body").allowsDirectHandoff())
    assertFalse(PhoneAction.ComputerUse("Find directions",listOf("Maps")).allowsDirectHandoff())
  }
}
