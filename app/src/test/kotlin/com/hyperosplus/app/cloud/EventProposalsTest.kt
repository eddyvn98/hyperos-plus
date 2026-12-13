package com.hyperosplus.app.cloud
import org.junit.Assert.*
import org.junit.Test
class EventProposalsTest {
 @Test fun roundTrip() {
   val item = EventProposal("Test", "2027-01-01T09:00:00+07:00", "2027-01-01T10:00:00+07:00")
   assertEquals(listOf(item), EventProposals.parse(EventProposals.encode(listOf(item))))
 }
 @Test fun invalidOrDuplicateRejected() {
   assertNull(EventProposals.parse("""{"events":[{"title":"x","start":"2027-01-01T09:00:00","end":"2027-01-01T10:00:00"}]}"""))
   val item = EventProposal("Test", "2027-01-01T09:00:00+07:00", "2027-01-01T10:00:00+07:00")
   assertNull(EventProposals.parse(EventProposals.encode(listOf(item, item))))
   assertEquals(emptyList<EventProposal>(), EventProposals.parse("""{"events":[]}"""))
 }
}
