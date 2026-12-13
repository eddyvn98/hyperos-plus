package com.hyperosplus.app.cloud
import org.junit.Assert.*
import org.junit.Test
class CloudPolicyTest {
 @Test fun emailRejectsAmbiguousOrInjectedRecipient() {
   assertEquals("user@example.com", CloudPolicy.email("Example <user@example.com>"))
   assertNull(CloudPolicy.email("user@example.com, other@example.com"))
   assertNull(CloudPolicy.email("user@example.com\r\nBcc: x@example.com"))
   assertNull(CloudPolicy.email("bad"))
 }
 @Test fun replyHeadersAndBodyBounded() {
   assertTrue(CloudPolicy.messageId("<id@example.com>"))
   assertFalse(CloudPolicy.messageId("<id>\r\nBcc: x"))
   assertFalse(CloudPolicy.safeHeader("Hello\nBcc: x"))
   assertFalse(CloudPolicy.validBody("a".repeat(4001)))
 }
 @Test fun validDates() {
   assertTrue(CloudPolicy.validEvent("Test", "2027-01-01T09:00:00+07:00", "2027-01-01T10:00:00+07:00"))
   assertFalse(CloudPolicy.validEvent("Test", "2027-01-01T10:00:00+07:00", "2027-01-01T09:00:00+07:00"))
 }
}
