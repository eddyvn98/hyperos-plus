package com.hyperosplus.app.ai

import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.*
import org.json.JSONObject
import java.security.MessageDigest

internal object InteractiveStateCodec{
  fun validKey(key:String)=key.matches(Regex("[0-9a-f]{64}"))
  fun key(index:Int,content:String):String=MessageDigest.getInstance("SHA-256")
    .digest((index.toString()+"\n"+content).toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
  fun encode(values:Map<String,String>):String{
    require(values.size<=16&&values.all{(k,v)->k.matches(Regex("[A-Za-z][A-Za-z0-9_]{0,31}"))&&v.length<=300&&'\u0000' !in v})
    return JSONObject(values).toString().also{require(it.length<=8000)}
  }
  fun decode(raw:String):Map<String,String>{
    require(raw.length<=8000);val o=JSONObject(raw)
    val result=o.keys().asSequence().associateWith{o.get(it) as? String?:error("value")}
    encode(result);return result
  }
}
internal data class UiTurnScope(val store:AgentWebHistoryStore,val owner:String,val position:Int)
internal data class UiBlockScope(val turn:UiTurnScope,val key:String){
  fun child(index:Int)=copy(key=InteractiveStateCodec.key(index,key))
}
internal val LocalUiBlockScope=staticCompositionLocalOf<UiBlockScope?>{null}
internal val LocalUiStreaming=staticCompositionLocalOf{false}
internal class InteractiveValues(val defaults:Map<String,String>,val persistence:UiBlockScope?){
  val values=mutableStateMapOf<String,String>().apply{putAll(defaults)}
  var ready by mutableStateOf(persistence==null)
  var saving by mutableStateOf(false)
  var notice by mutableStateOf("")
  var dirty by mutableStateOf(false)
  fun change(key:String,value:String){if(ready&&!saving&&key in defaults){values[key]=value.take(300);dirty=true;notice=""}}
  fun reset(){if(ready&&!saving){values.clear();values.putAll(defaults);dirty=true;notice=""}}
}
@Composable internal fun rememberUiValues(defaults:Map<String,String>):InteractiveValues{
  val p=LocalUiBlockScope.current
  val state=remember(defaults,p){InteractiveValues(defaults,p)}
  LaunchedEffect(state){
    if(p!=null){
      try{
        val values=withContext(Dispatchers.IO){p.turn.store.uiState(p.turn.owner,p.turn.position,p.key)}
        values.filterKeys{it in defaults}.forEach{(k,v)->state.values[k]=v}
      }catch(e:CancellationException){throw e}catch(_:Exception){state.notice="Không tải được lựa chọn đã lưu."}
      state.ready=true
    }
  }
  return state
}
@Composable internal fun UiSaveControls(state:InteractiveValues,valid:Boolean=true){
  val p=state.persistence?:return
  val scope=rememberCoroutineScope()
  if(LocalUiStreaming.current)return
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
    if(state.notice.isNotBlank())Text(state.notice,Modifier.weight(1f),style=MaterialTheme.typography.labelSmall)
    TextButton(enabled=state.ready&&!state.saving&&state.dirty&&valid,onClick={
      val payload=state.values.toMap()
      state.saving=true
      scope.launch{
        try{
          withContext(Dispatchers.IO){p.turn.store.saveUiState(p.turn.owner,p.turn.position,p.key,payload)}
          state.dirty=false;state.notice="Đã lưu trên máy"
        }catch(e:CancellationException){throw e}catch(_:Exception){state.notice="Chưa lưu được; thử lại."}
        finally{state.saving=false}
      }
    }){Text(if(state.saving)"Đang lưu…" else "Lưu lựa chọn")}
  }
}
