package com.hyperosplus.app.ai

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies an inert Intent only; never launches a dialer, reads contacts, or places a call. */
@RunWith(AndroidJUnit4::class)
class MimiContactDialTest{
  @Test fun locallyResolvedNumberProducesDialIntentNotCallIntent(){
    val intent=LocalContactDial.dialerIntent("+1 (202) 555-0101")!!
    assertEquals(Intent.ACTION_DIAL,intent.action)
    assertNotEquals(Intent.ACTION_CALL,intent.action)
    assertEquals("tel",intent.data?.scheme)
    assertEquals("+12025550101",intent.data?.schemeSpecificPart)
    assertNull(LocalContactDial.dialerIntent("+12025550101;22"))
  }
}
