package com.hyperosplus.app.inbox
import org.junit.Assert.*
import org.junit.Test
class InboxPolicyTest {
 @Test fun sourceAndConsentRequired() {
   assertTrue(InboxPolicy.allowed("com.google.android.gm", setOf("com.google.android.gm"), "Work", "Please review"))
   assertFalse(InboxPolicy.allowed("com.google.android.gm", emptySet(), "Work", "Please review"))
   assertFalse(InboxPolicy.allowed("bank.example", setOf("bank.example"), "Work", "Hello"))
 }
 @Test fun secretHeuristic() {
   assertFalse(InboxPolicy.allowed("com.zing.zalo", setOf("com.zing.zalo"), "OTP", "123456"))
   assertFalse(InboxPolicy.allowed("com.zing.zalo", setOf("com.zing.zalo"), "Message", "Mã xác thực: 123456"))
 }
 @Test fun priorityAndDraft() {
   assertTrue(InboxPolicy.important("Deadline", "Tomorrow"))
   assertFalse(InboxPolicy.validDraft(" "))
   assertFalse(InboxPolicy.validDraft("a".repeat(2401)))
 }
}
