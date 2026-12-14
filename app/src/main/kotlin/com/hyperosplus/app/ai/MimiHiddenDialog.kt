package com.hyperosplus.app.ai
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

@Composable internal fun MimiHiddenDialog(store:AgentWebHistoryStore,revision:Long,onClose:()->Unit){
  val scope=rememberCoroutineScope()
  val quotes by produceState(emptyList<MimiMessageQuote>(),revision){value=try{withContext(Dispatchers.IO){store.hiddenMessages()}}catch(e:CancellationException){throw e}catch(_:Exception){emptyList()}}
  AlertDialog(onDismissRequest=onClose,title={Text("Tin đã ẩn")},text={LazyColumn(Modifier.heightIn(max=420.dp)){items(quotes,key={it.ref.key}){quote->Text(quote.preview);TextButton(onClick={scope.launch{try{withContext(Dispatchers.IO){store.setMessageFlags(listOf(quote.ref),hidden=false)}}catch(e:CancellationException){throw e}catch(_:Exception){}}}){Text("Hiện lại")}}}},confirmButton={TextButton(onClick=onClose){Text("Đóng")}})
}
