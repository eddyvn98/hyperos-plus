package com.hyperosplus.app.context

import org.junit.Assert.*
import org.junit.Test

class ContextPolicyTest {
 @Test fun onlyExplicitKnownApps() {
   assertTrue(ContextPolicy.allowed("com.microsoft.teams", setOf("com.microsoft.teams")))
   assertFalse(ContextPolicy.allowed("com.microsoft.teams", emptySet()))
   assertFalse(ContextPolicy.allowed("bank.example", setOf("bank.example")))
 }
 @Test fun rejectsSensitiveMarkers() {
   assertTrue(ContextPolicy.sensitive("Mã xác thực"))
   assertTrue(ContextPolicy.sensitive("verification code"))
   assertFalse(ContextPolicy.sensitive("Please review drawing"))
 }
 @Test fun screenshotRequiresFreshRecognizedMetadata() {
   assertTrue(ContextPolicy.screenshotMetadata("Pictures/Screenshots/", "Screenshot_2026.png", 100, 105))
   assertFalse(ContextPolicy.screenshotMetadata("DCIM/Camera/", "Screenshot_2026.png", 100, 105))
   assertFalse(ContextPolicy.screenshotMetadata("Pictures/Screenshots/", "Screenshot_2026.png", 100, 125))
 }
}
