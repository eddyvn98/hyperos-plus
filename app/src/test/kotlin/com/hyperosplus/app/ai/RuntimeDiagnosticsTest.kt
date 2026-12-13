package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class RuntimeDiagnosticsTest{
  @Test fun boundedMetricsAndNoPayload(){
    val s=RuntimeSample("CHAT","qwen4-max","OK",2000,300,1,1,120)
    assertEquals(listOf(s),RuntimeDiagnostics.decode(RuntimeDiagnostics.encode(listOf(s))))
    assertEquals(100,RuntimeDiagnostics.decode(RuntimeDiagnostics.encode(List(120){s})).size)
    assertFalse(RuntimeDiagnostics.encode(listOf(s)).contains("prompt"))
    assertTrue(runCatching{RuntimeDiagnostics.decode(RuntimeDiagnostics.encode(listOf(s.copy(firstTextMs=3000))))}.isFailure)
  }
}
