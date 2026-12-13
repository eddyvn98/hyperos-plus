package com.hyperosplus.app.ai

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Actual Android accessibility actions against a synthetic debug host.
 * No ComposeTestRule, Espresso idle resource, ADB keyboard input, or production chat. */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalComposeUiApi::class)
class AgentWebComposerTest {
  private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
  private val ui get()=instrumentation.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
  private val appPackage get()=instrumentation.targetContext.packageName

  private fun withHost(content:@Composable ()->Unit,check:(ActivityScenario<MimiComposeTestActivity>)->Unit){
    val automation=ui
    val old=automation.serviceInfo
    val oldFlags=old.flags
    old.flags=oldFlags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
    automation.serviceInfo=old
    try{
      ActivityScenario.launch(MimiComposeTestActivity::class.java).use{scenario->
        val composed=CountDownLatch(1)
        scenario.onActivity{activity->
          activity.setContent{
            HyperOSPlusTheme{
              Box(Modifier.fillMaxSize().mimiSafeInsets().semantics{testTagsAsResourceId=true}){
                content()
                SideEffect{composed.countDown()}
              }
            }
          }
        }
        assertTrue("Initial composition timed out",composed.await(10,TimeUnit.SECONDS))
        check(scenario)
      }
    }finally{
      old.flags=oldFlags
      automation.serviceInfo=old
    }
  }

  private fun find(predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo?{
    val root=ui.rootInActiveWindow?:return null
    if(root.packageName?.toString()!=appPackage)return null
    val queue=ArrayDeque<AccessibilityNodeInfo>()
    queue.add(root)
    var seen=0
    while(queue.isNotEmpty()&&seen++<1500){
      val node=queue.removeFirst()
      if(node.packageName?.toString()==appPackage&&predicate(node))return node
      for(i in 0 until node.childCount)node.getChild(i)?.let(queue::add)
    }
    return null
  }
  private fun await(label:String,condition:()->Boolean){
    val end=SystemClock.elapsedRealtime()+8000
    while(SystemClock.elapsedRealtime()<end){
      if(condition())return
      SystemClock.sleep(80)
    }
    fail("Timed out: "+label)
  }
  private fun node(label:String,predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo{
    var hit:AccessibilityNodeInfo?=null
    await(label){hit=find(predicate);hit!=null}
    return checkNotNull(hit)
  }
  private fun byTag(tag:String)=node(tag){it.viewIdResourceName==tag||it.viewIdResourceName==appPackage+":id/"+tag}
  private fun byText(text:String)=node(text){it.text?.toString()==text}
  private fun byDescription(text:String)=node(text){it.contentDescription?.toString()==text}
  private fun click(node:AccessibilityNodeInfo){
    var current:AccessibilityNodeInfo?=node
    repeat(4){
      val target=current?:return@repeat
      if(target.isEnabled&&target.isClickable&&target.performAction(AccessibilityNodeInfo.ACTION_CLICK))return
      current=target.parent
    }
    fail("No enabled clickable node: "+node.text)
  }
  private fun setText(node:AccessibilityNodeInfo,text:String){
    val args=Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text)}
    assertTrue("Semantic text input failed",node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args))
  }
  private fun bounds(node:AccessibilityNodeInfo)=Rect().also{node.getBoundsInScreen(it)}
  private fun horizontal(tag:String)=bounds(byTag(tag)).let{it.left to it.right}

  @Test(timeout=60_000) fun controlsStayInPlaceWhenDraftAndRunningChange(){
    val draft=mutableStateOf("")
    val busy=mutableStateOf(false)
    val sent=AtomicInteger()
    val stopped=AtomicInteger()
    withHost({
      AgentWebComposer(draft.value,"qwen4-max","medium",!busy.value,!busy.value,busy.value,
        "",null,{draft.value=it},{},{},{},{},{sent.incrementAndGet()},{stopped.incrementAndGet()})
    }){scenario->
      val tags=listOf("agent-model","agent-effort","agent-mic","agent-send")
      val initial=tags.map(::horizontal)
      assertFalse(byTag("agent-send").isEnabled)
      setText(byTag("agent-input"),"Synthetic")
      await("Send enabled"){byTag("agent-send").isEnabled}
      click(byTag("agent-send"))
      await("Sent callback"){sent.get()==1}
      assertEquals(initial,tags.map(::horizontal))
      scenario.onActivity{busy.value=true}
      await("Mic disabled"){!byTag("agent-mic").isEnabled}
      assertTrue(byTag("agent-send").isEnabled)
      click(byTag("agent-send"))
      await("Stopped callback"){stopped.get()==1}
      assertEquals(initial,tags.map(::horizontal))
    }
  }

  @Test(timeout=60_000) fun settingsHomeOpensOnlySelectedSection(){
    val selected=AtomicReference(AgentSettingsSection.ROOT)
    withHost({AgentSettingsHome("qwen4-max","medium","system",false,2){selected.set(it)}}){
      click(byText("Kết nối DashScope"))
      await("Connection selected"){selected.get()==AgentSettingsSection.CONNECTION}
      click(byText("Bảo mật và quyền"))
      await("Security selected"){selected.get()==AgentSettingsSection.SECURITY}
    }
  }

  @Test(timeout=60_000) fun compactSettingsValueOpensSelection(){
    val opened=AtomicBoolean()
    withHost({AgentSettingValue("Giao diện","Hệ thống",onClick={opened.set(true)})}){
      click(byText("Giao diện"))
      await("Setting opened"){opened.get()}
    }
  }

  @Test(timeout=60_000) fun headerDoesNotDuplicateVoiceControl(){
    withHost({AgentWebTopBar("New chat",true){}}){
      assertNotNull(byDescription("Open chats"))
      assertNull(find{it.contentDescription?.toString()=="Voice input"})
    }
  }

  @Test(timeout=60_000) fun assistantContentUsesEntireChatWidth(){
    withHost({
      Box(Modifier.fillMaxWidth().testTag("response-host")){
        Column{
          AgentWebMessageList(emptyList(),"Synthetic question","A full-width answer",
            false,{},{},mascotState=MascotState.IDLE)
        }
      }
    }){
      assertNotNull(byText("A full-width answer"))
      val host=bounds(byTag("response-host"))
      val response=bounds(byTag("agent-assistant-response"))
      val content=bounds(byTag("agent-assistant-content"))
      assertTrue(host.width()>0)
      assertEquals(host.left.toFloat(),response.left.toFloat(),1f)
      assertEquals(host.right.toFloat(),response.right.toFloat(),1f)
      assertEquals(response.left.toFloat(),content.left.toFloat(),1f)
      assertEquals(response.right.toFloat(),content.right.toFloat(),1f)
    }
  }
}
