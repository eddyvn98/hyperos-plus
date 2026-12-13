package com.hyperosplus.app.assist
import org.junit.Assert.*
import org.junit.Test
class ContextPolicyTest {
  @Test fun unknownAndFinancialAppsExcluded() {
    assertTrue(ContextPolicy.permits("com.microsoft.teams"))
    assertFalse(ContextPolicy.permits("com.bank.example"))
    assertFalse(ContextPolicy.permits("com.crypto.wallet"))
    assertFalse(ContextPolicy.permits(null))
  }
  @Test fun contextualActionsDiffer() {
    assertTrue("Soạn trả lời" in ContextPolicy.actionLabels("com.google.android.gm"))
    assertTrue("Giải thích" in ContextPolicy.actionLabels("com.android.chrome"))
    assertNull(ContextPolicy.instruction("send"))
  }
  @Test fun secretHeuristic() {
    assertTrue(ContextPolicy.sensitive("Mã xác thực: 123456"))
    assertTrue(ContextPolicy.sensitive("seed phrase"))
    assertFalse(ContextPolicy.sensitive("Please review the drawings"))
  }
}
