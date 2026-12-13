package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
class SessionContextTest {
 @Test fun onlyCompactsAt400kEstimatedTokens(){
   val t=ChatTurn("a".repeat(3000),"b".repeat(3000))
   val old=List(190){t}
   assertEquals(SessionDigest(),SessionContext.afterCompleted(old,SessionDigest()))
   val long=List(205){t}
   val compact=SessionContext.afterCompleted(long,SessionDigest())
   assertTrue(compact.through>0);assertTrue(compact.through<long.size)
   assertEquals(205,long.size)
   assertEquals(compact,SessionContext.afterCompleted(long,compact))
 }
 @Test fun retrievesOldDetailsBeyondFourTurns(){
   val h=listOf(ChatTurn("Morphe port 19374","Use port 19374"))+List(80){ChatTurn("unrelated","x".repeat(3000))}
   val c=SessionContext.prepare(h,"Morphe port?","system",false)
   assertTrue(c.archive.contains("19374"))
   assertTrue(c.recent.size>4)
 }
 @Test fun webOnlyCarriesPreviouslyApprovedWebQuery(){
   val h=listOf(ChatTurn("private notes","secret"),ChatTurn("find Hanoi","result","find Hanoi"))
   val q=SessionContext.publicFollowUp("tìm tiếp",h)
   assertTrue(q.contains("find Hanoi"));assertFalse(q.contains("private notes"))
 }
}
