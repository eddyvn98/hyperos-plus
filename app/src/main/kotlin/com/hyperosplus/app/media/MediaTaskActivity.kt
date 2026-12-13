package com.hyperosplus.app.media

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.hyperosplus.app.ai.AgentWebMarkdown
import com.hyperosplus.app.ai.LocalVideoPreview
import com.hyperosplus.app.ai.AgentSettingsTopBar
import com.hyperosplus.app.ai.AgentSettingsGroup
import com.hyperosplus.app.ai.AgentSettingsRow
import com.hyperosplus.app.ai.SettingsDivider
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme
import kotlinx.coroutines.*
import java.io.File

class MediaTaskActivity:ComponentActivity(){
  private var items by mutableStateOf<List<MediaTask>>(emptyList())
  private var selected by mutableStateOf<String?>(null)
  private var notice by mutableStateOf("")
  private var exportFile:File?=null
  private val exportText=registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){uri->export(uri)}
  private val exportVideo=registerForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")){uri->export(uri)}
  private fun export(uri:android.net.Uri?){
    val file=exportFile;exportFile=null
    if(uri==null||file==null)return
    lifecycleScope.launch{
      notice=withContext(Dispatchers.IO){runCatching{
        contentResolver.openOutputStream(uri)?.use{out->file.inputStream().use{it.copyTo(out)}} ?: error("output")
        "Đã lưu tệp."
      }.getOrDefault("Không lưu được tệp.")}
    }
  }
  private fun refresh(){
    lifecycleScope.launch{items=withContext(Dispatchers.IO){MediaTasks.load(this@MediaTaskActivity)}}
  }
  override fun onCreate(savedInstanceState:Bundle?){
    super.onCreate(savedInstanceState);selected=intent.getStringExtra("id");refresh()
    setContent{HyperOSPlusTheme{Screen()}}
  }
  override fun onNewIntent(intent:Intent){super.onNewIntent(intent);selected=intent.getStringExtra("id");refresh()}
  @Composable private fun Screen(){
    val live by MediaTasks.state.collectAsState()
    LaunchedEffect(live?.phase){refresh()}
    val all=(listOfNotNull(live)+items).distinctBy{it.id}
    val task=all.firstOrNull{it.id==selected}?:all.firstOrNull()
    var confirmDelete by remember{mutableStateOf<String?>(null)}
    var filesOpen by remember(task?.id){mutableStateOf(false)}
    Scaffold(topBar={AgentSettingsTopBar("Video và tệp"){finish()}}){padding->
      Column(Modifier.fillMaxSize().padding(padding).padding(18.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
        if(all.size>1)AgentSettingsGroup{all.forEachIndexed{index,t->if(index>0)SettingsDivider();AgentSettingsRow(t.question.take(70).ifBlank{"Video"},t.status,onClick={selected=t.id})}}
        if(task!=null){
          Text(task.status)
          if(task.phase=="running"){
            LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedButton(onClick={startService(Intent(this@MediaTaskActivity,MediaTaskService::class.java).setAction("stop").putExtra("id",task.id))}){Text("Hủy tác vụ")}
          }else{
            if(task.report.isNotBlank())AgentWebMarkdown(task.report)
            val dir=MediaTasks.directory(this@MediaTaskActivity,task.id)
            val video=File(dir,"video.mp4")
            if(task.phase=="done"&&video.isFile)LocalVideoPreview(video)
            TextButton(onClick={filesOpen=!filesOpen}){Text(if(filesOpen)"Ẩn tệp" else "Tệp kết quả và video ▾")}
            if(filesOpen)AgentSettingsGroup{listOf("report.txt" to "Báo cáo","transcript.txt" to "Lời thoại","frames.txt" to "Nhận xét hình","video.mp4" to "Video").forEach{(name,label)->
              val file=File(dir,name)
              if(file.isFile&&file.length()>0)AgentSettingsRow(label,"Lưu bản sao",onClick={exportFile=file;if(name.endsWith(".mp4"))exportVideo.launch(name)else exportText.launch(name)})
            }}
            TextButton(onClick={confirmDelete=task.id}){Text("Xóa dữ liệu tác vụ",color=MaterialTheme.colorScheme.error)}
          }
        }else Text("Chưa có tác vụ.")
        if(notice.isNotBlank())Text(notice)
      }
    }
    confirmDelete?.let{id->AlertDialog(onDismissRequest={confirmDelete=null},title={Text("Xóa video và kết quả?")},
      confirmButton={TextButton(onClick={
        confirmDelete=null
        if(MediaTasks.state.value?.id==id&&MediaTasks.state.value?.phase=="running"){notice="Dừng tác vụ trước khi xóa.";return@TextButton}
        lifecycleScope.launch{
          val ok=withContext(Dispatchers.IO){MediaTasks.directory(this@MediaTaskActivity,id).deleteRecursively()}
          if(ok){if(MediaTasks.state.value?.id==id)MediaTasks.state.value=null;items=items.filterNot{it.id==id};selected=null;refresh()}
          else notice="Không xóa được dữ liệu."
        }
      }){Text("Xóa")}},dismissButton={TextButton(onClick={confirmDelete=null}){Text("Hủy")}})}
  }
}
