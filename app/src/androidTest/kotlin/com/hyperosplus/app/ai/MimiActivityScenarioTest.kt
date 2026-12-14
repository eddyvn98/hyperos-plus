package com.hyperosplus.app.ai

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** No ComposeTestRule or Espresso idle synchronization. Distinguishes host/layout failure
 * from a stuck Compose instrumentation idling resource on MIUI. */
@RunWith(AndroidJUnit4::class)
class MimiActivityScenarioTest {
  @Test fun hostComposesAndLaysOut(){
    val composed=CountDownLatch(1)
    val laidOut=CountDownLatch(1)
    ActivityScenario.launch(MimiComposeTestActivity::class.java).use{scenario->
      scenario.onActivity{activity->
        activity.setContent{
          HyperOSPlusTheme{
            SideEffect{composed.countDown()}
            Box(Modifier.fillMaxSize().mimiSafeInsets().onGloballyPositioned{
              if(it.size.width>0&&it.size.height>0)laidOut.countDown()
            }){
              AgentWebTopBar("New chat", true, onMenu = {})
            }
          }
        }
      }
      assertTrue("Compose did not run its first side effect",composed.await(10,TimeUnit.SECONDS))
      assertTrue("Compose did not lay out a positive-size root",laidOut.await(10,TimeUnit.SECONDS))
    }
  }
}
