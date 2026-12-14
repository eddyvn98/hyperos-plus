package com.hyperosplus.app.ai

import android.os.SystemClock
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Inspect the actual Compose semantics tree on the activity main thread.
 * No ComposeTestRule, Espresso idling resource, UiAutomation or Android accessibility service.
 * Semantic actions exercise Compose callbacks, not physical touch or the real IME. */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalComposeUiApi::class)
class AgentWebComposerTest {
  @org.junit.Before fun requireExplicitOptIn(){
    org.junit.Assume.assumeTrue("Experimental Compose internals tests disabled by default on MIUI",
      androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("mimiExperimentalCompose")=="true")
  }
  private class Host(
    val scenario:ActivityScenario<MimiComposeTestActivity>,
    val root:ViewRootForTest
  ){
    fun <T:Any> read(block:()->T):T{
      var result:T?=null
      scenario.onActivity{result=block()}
      return checkNotNull(result)
    }
    private fun nodes(merged:Boolean)=root.semanticsOwner.getAllSemanticsNodes(mergingEnabled=merged)
    private fun tag(name:String)=nodes(false).firstOrNull{it.config.getOrNull(SemanticsProperties.TestTag)==name}
    private fun text(name:String,merged:Boolean)=nodes(merged).firstOrNull{
      it.config.getOrNull(SemanticsProperties.Text)?.any{value->value.text==name}==true
    }
    fun await(label:String,condition:()->Boolean){
      val deadline=SystemClock.elapsedRealtime()+8000
      while(SystemClock.elapsedRealtime()<deadline){
        if(condition())return
        SystemClock.sleep(80)
      }
      fail("Timed out: "+label)
    }
    fun awaitTag(name:String){await(name){read{tag(name)?.boundsInRoot?.let{it.width>0&&it.height>0}==true}}}
    fun enabled(name:String):Boolean=read{!checkNotNull(tag(name)).config.contains(SemanticsProperties.Disabled)}
    fun bounds(name:String):Rect=read{checkNotNull(tag(name)).boundsInRoot}
    fun hasText(name:String):Boolean=read{text(name,false)!=null}
    fun hasDescription(name:String):Boolean=read{nodes(false).any{
      it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name)==true
    }}
    private fun click(node:SemanticsNode){
      assertFalse("Node disabled",node.config.contains(SemanticsProperties.Disabled))
      val action=checkNotNull(node.config.getOrNull(SemanticsActions.OnClick)?.action){"No semantic click action"}
      assertTrue("Semantic click rejected",action())
    }
    fun clickTag(name:String){read{click(checkNotNull(tag(name)));true}}
    fun clickText(name:String){
      await(name){read{text(name,true)!=null}}
      read{click(checkNotNull(text(name,true)));true}
    }
    fun setText(name:String,value:String){
      read{
        val node=checkNotNull(tag(name))
        val action=checkNotNull(node.config.getOrNull(SemanticsActions.SetText)?.action){"No semantic text action"}
        assertTrue("Semantic text rejected",action(AnnotatedString(value)))
        true
      }
    }
  }
  private fun withHost(content:@Composable ()->Unit,check:(Host)->Unit){
    ActivityScenario.launch(MimiComposeTestActivity::class.java).use{scenario->
      val composed=CountDownLatch(1)
      val owner=AtomicReference<ViewRootForTest?>()
      scenario.onActivity{activity->
        activity.setContent{
          HyperOSPlusTheme{
            val view=LocalView.current
            Box(Modifier.fillMaxSize().mimiSafeInsets()){
              content()
              SideEffect{
                owner.set(view as? ViewRootForTest)
                composed.countDown()
              }
            }
          }
        }
      }
      assertTrue("Initial composition timed out",composed.await(10,TimeUnit.SECONDS))
      val root=checkNotNull(owner.get()){"Compose view does not expose ViewRootForTest"}
      check(Host(scenario,root))
    }
  }

  @Test(timeout=60_000) fun controlsStayInPlaceWhenDraftAndRunningChange(){
    val draft=mutableStateOf("")
    val busy=mutableStateOf(false)
    val sent=AtomicInteger()
    val stopped=AtomicInteger()
    withHost({
      AgentWebComposer(draft.value,"qwen4-max","medium",!busy.value,!busy.value,busy.value,
        "",null,{draft.value=it},{},{},{},{},{sent.incrementAndGet()},{stopped.incrementAndGet()})
    }){host->
      val tags=listOf("agent-model","agent-effort","agent-mic","agent-send")
      tags.forEach(host::awaitTag)
      host.awaitTag("agent-input")
      fun horizontal()=tags.map{host.bounds(it).let{r->r.left to r.right}}
      val initial=horizontal()
      assertFalse(host.enabled("agent-send"))
      host.setText("agent-input","Synthetic")
      host.await("Draft updated"){host.read{draft.value=="Synthetic"}}
      host.await("Send enabled"){host.enabled("agent-send")}
      host.clickTag("agent-send")
      host.await("Sent callback"){sent.get()==1}
      assertEquals(initial,horizontal())
      host.scenario.onActivity{busy.value=true}
      host.await("Mic disabled"){!host.enabled("agent-mic")}
      assertTrue(host.enabled("agent-send"))
      host.clickTag("agent-send")
      host.await("Stopped callback"){stopped.get()==1}
      assertEquals(initial,horizontal())
    }
  }

  @Test(timeout=60_000) fun settingsHomeOpensOnlySelectedSection(){
    val selected=AtomicReference(AgentSettingsSection.ROOT)
    withHost({AgentSettingsHome("qwen4-max","medium","system",false,2){selected.set(it)}}){host->
      host.clickText("Kết nối DashScope")
      host.await("Connection selected"){selected.get()==AgentSettingsSection.CONNECTION}
      host.clickText("Bảo mật và quyền")
      host.await("Security selected"){selected.get()==AgentSettingsSection.SECURITY}
    }
  }
  @Test(timeout=60_000) fun compactSettingsValueOpensSelection(){
    val opened=AtomicBoolean()
    withHost({AgentSettingValue("Giao diện","Hệ thống",onClick={opened.set(true)})}){host->
      host.clickText("Giao diện")
      host.await("Setting opened"){opened.get()}
    }
  }
  @Test(timeout=60_000) fun bothDirectionsUseTheSharedMessageBubble(){
    withHost({
      Column{
        MimiChatBubble(assistant=false,onMenu={}){androidx.compose.material3.Text("Tin của Tú")}
        MimiChatBubble(assistant=true,onMenu={}){androidx.compose.material3.Text("Tin của Mimi")}
      }
    }){host->
      host.awaitTag("mimi-bubble-outgoing")
      host.awaitTag("mimi-bubble-incoming")
      assertTrue(host.hasText("Tin của Tú"))
      assertTrue(host.hasText("Tin của Mimi"))
      assertFalse(host.hasText("Chi tiết công việc"))
    }
  }

  @Test(timeout=60_000) fun longAnswerExpandsInPlace(){
    val long="Nội dung kiểm thử ".repeat(100)
    withHost({
      Column{
        MimiFoldableAnswer("reply",long,true){androidx.compose.material3.Text("Nội dung đầy đủ ở đây")}
      }
    }){host->
      host.await("Đọc tiếp visible"){host.hasText("Đọc tiếp")}
      assertFalse(host.hasText("Nội dung đầy đủ ở đây"))
      host.clickText("Đọc tiếp")
      host.await("Full answer visible"){host.hasText("Nội dung đầy đủ ở đây")}
      host.clickText("Thu gọn")
      host.await("Full answer hidden"){!host.hasText("Nội dung đầy đủ ở đây")}
    }
  }

  @Test(timeout=60_000) fun headerDoesNotDuplicateVoiceControl(){
    withHost({AgentWebTopBar("New chat", true, onMenu = {})}){host->
      host.await("Open chats"){host.hasDescription("Open chats")}
      assertFalse(host.hasDescription("Voice input"))
      assertFalse(host.hasDescription("Nhập giọng nói"))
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
    }){host->
      listOf("response-host","agent-assistant-response","agent-assistant-content").forEach(host::awaitTag)
      assertTrue(host.hasText("A full-width answer"))
      val outer=host.bounds("response-host")
      val response=host.bounds("agent-assistant-response")
      val content=host.bounds("agent-assistant-content")
      assertTrue(outer.width>0)
      assertEquals(outer.left,response.left,1f)
      assertEquals(outer.right,response.right,1f)
      assertEquals(response.left,content.left,1f)
      assertEquals(response.right,content.right,1f)
    }
  }
}
