package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable internal fun MimiCallDialog(status:String,user:String,assistant:String,muted:Boolean,speaker:Boolean,running:Boolean,canDelegate:Boolean,
  onMute:()->Unit,onSpeaker:()->Unit,onHangup:()->Unit,onMinimize:()->Unit,onDelegate:()->Unit,
  speed:Float=MimiVoicePreferences.DEFAULT_SPEED,voice:String=MimiVoicePreferences.DEFAULT_VOICE,activeVoice:String=voice,actualSpeed:Float?=null,onSpeed:(Float)->Unit={},onVoice:(String)->Unit={},displayName:String="Mimi",avatar:ByteArray?=null,onRetry:(()->Unit)?=null,workStatus:String="",workItems:List<MimiCallWork> = emptyList(),omniProgress:Boolean=true,onOmniProgress:(Boolean)->Unit={}){
  var settingsOpen by rememberSaveable{mutableStateOf(false)}
  var showTranscript by rememberSaveable{mutableStateOf(false)}
  val transcriptScroll=rememberScrollState()
  val dismiss:()->Unit={if(settingsOpen)settingsOpen=false else onMinimize()}
  Dialog(onDismissRequest=dismiss,properties=DialogProperties(usePlatformDefaultWidth=false)){
    BackHandler(enabled=settingsOpen){settingsOpen=false}
    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
      Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(16.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
          IconButton(onClick={settingsOpen=false;onMinimize()}){Icon(Icons.Default.KeyboardArrowDown,"Thu gọn cuộc gọi")}
          Text(displayName,Modifier.weight(1f),style=MaterialTheme.typography.headlineLarge)
          IconButton(onClick={settingsOpen=true}){Icon(Icons.Default.Settings,"Cài đặt cuộc gọi")}
        }
        Text(status,style=MaterialTheme.typography.bodyMedium)
        if(!running&&onRetry!=null)OutlinedButton(onClick=onRetry){Icon(Icons.Default.Refresh,null);Spacer(Modifier.width(8.dp));Text("Gọi lại")}
        Box(Modifier.size(112.dp),contentAlignment=Alignment.Center){
          Surface(shape=MaterialTheme.shapes.extraLarge,color=MaterialTheme.colorScheme.primaryContainer,modifier=Modifier.fillMaxSize()){
            MimiAvatar(avatar,displayName,Modifier.fillMaxSize())
          }
        }
        LaunchedEffect(assistant.length,user.length,showTranscript){if(showTranscript)transcriptScroll.scrollTo(transcriptScroll.maxValue)}
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(transcriptScroll),verticalArrangement=Arrangement.spacedBy(12.dp)){
          if(user.isNotBlank()||assistant.isNotBlank()){
            TextButton(onClick={showTranscript=!showTranscript}){Text(if(showTranscript)"Ẩn bản chép lời" else "Xem bản chép lời")}
            if(showTranscript){
              if(user.isNotBlank()){
                Text("Bản chép lời tự động (có thể sai)",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text(user)
              }
              if(assistant.isNotBlank()){
                Text(displayName,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text(assistant.replace("**","").replace("__",""))
              }
            }else if(assistant.isNotBlank())Text(assistant.replace("**","").replace("__","").takeLast(220),
              style=MaterialTheme.typography.bodyMedium,maxLines=4,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
          }
          workItems.takeLast(6).forEach{item->
            Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.55f)){
              Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                  if(item.finished)Icon(Icons.Default.CheckCircle,null,Modifier.size(18.dp))else CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp)
                  Text(item.question,Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Text(item.status,style=MaterialTheme.typography.bodySmall)
                if(item.preview.isNotBlank())Text((if(item.finished)"Phản hồi: " else "Bản nháp: ")+item.preview,style=MaterialTheme.typography.bodySmall)
                if(item.evidence.isNotBlank()&&!item.finished)Text(item.evidence,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
          }
        }
        if(workStatus.isNotBlank()&&running)Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceVariant){
          Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Icon(Icons.Default.Psychology,null);Text(workStatus,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
          }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
          Column(horizontalAlignment=Alignment.CenterHorizontally){
            val micIcon=if(muted)Icons.Default.MicOff else Icons.Default.Mic
            val micLabel=if(muted)"Bật mic" else "Tắt mic"
            FilledTonalIconButton(enabled=running,onClick=onMute){Icon(micIcon,"Mic")}
            Text(micLabel)
          }
          Column(horizontalAlignment=Alignment.CenterHorizontally){
            val speakerIcon=if(speaker)Icons.Default.VolumeUp else Icons.Default.Hearing
            val speakerLabel=if(speaker)"Loa ngoài" else "Tự động / tai nghe"
            FilledTonalIconButton(enabled=running,onClick=onSpeaker){Icon(speakerIcon,"Loa")}
            Text(speakerLabel)
          }
          Column(horizontalAlignment=Alignment.CenterHorizontally){
            FilledIconButton(onClick=onHangup,colors=IconButtonDefaults.filledIconButtonColors(containerColor=MaterialTheme.colorScheme.error,contentColor=MaterialTheme.colorScheme.onError)){Icon(Icons.Default.CallEnd,"Kết thúc")}
            Text("Kết thúc")
          }
        }
      }
    }
    if(settingsOpen)MimiCallSettingsDialog(speed,voice,activeVoice,actualSpeed,onSpeed,onVoice,onClose={settingsOpen=false},omniProgress=omniProgress,onOmniProgress=onOmniProgress)
  }
}

@Composable internal fun MimiCompactCallBar(startedAt:Long,status:String,muted:Boolean,onExpand:()->Unit,onMute:()->Unit,onHangup:()->Unit,displayName:String="Mimi"){
  var seconds by remember(startedAt){mutableStateOf(0L)}
  LaunchedEffect(startedAt){while(true){seconds=((android.os.SystemClock.elapsedRealtime()-startedAt)/1000).coerceAtLeast(0);kotlinx.coroutines.delay(1000)}}
  val time=java.lang.String.format(java.util.Locale.ROOT,"%02d:%02d",seconds/60,seconds%60)
  val micIcon=if(muted)Icons.Default.MicOff else Icons.Default.Mic
  Surface(color=MaterialTheme.colorScheme.primaryContainer){
    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
      IconButton(onClick=onExpand){Icon(Icons.Default.Call,"Mở cuộc gọi")}
      TextButton(onClick=onExpand,modifier=Modifier.weight(1f),contentPadding=PaddingValues(0.dp)){
        Column(Modifier.fillMaxWidth()){
          Text(displayName+" · "+time,style=MaterialTheme.typography.labelLarge)
          Text(status,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall)
        }
      }
      IconButton(onClick=onMute){Icon(micIcon,"Bật/tắt mic cuộc gọi")}
      IconButton(onClick=onHangup){Icon(Icons.Default.CallEnd,"Kết thúc cuộc gọi",tint=MaterialTheme.colorScheme.error)}
    }
  }
}

@Composable internal fun MimiCallSettingsDialog(speed:Float,voice:String,activeVoice:String,actualSpeed:Float?,onSpeed:(Float)->Unit,onVoice:(String)->Unit,onClose:()->Unit,omniProgress:Boolean=true,onOmniProgress:(Boolean)->Unit={}){
  AlertDialog(onDismissRequest=onClose,title={Text("Cài đặt cuộc gọi")},text={
    Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
      Text("Tốc độ nói",style=MaterialTheme.typography.titleSmall)
      Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        MimiVoicePreferences.speeds.take(3).forEach{value->
          FilterChip(selected=speed==value,onClick={onSpeed(value)},label={Text(MimiVoicePreferences.speedLabel(value))},modifier=Modifier.weight(1f))
        }
      }
      Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        MimiVoicePreferences.speeds.drop(3).forEach{value->
          FilterChip(selected=speed==value,onClick={onSpeed(value)},label={Text(MimiVoicePreferences.speedLabel(value))},modifier=Modifier.weight(1f))
        }
      }
      Text("Áp dụng ngay. Tự lưu cho lần gọi sau.",style=MaterialTheme.typography.bodySmall)
      if(actualSpeed!=null&&actualSpeed!=speed)Text("Thiết bị đang phát "+MimiVoicePreferences.speedLabel(actualSpeed)+", chưa áp dụng tốc độ đã chọn.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
      HorizontalDivider()
      Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Column(Modifier.weight(1f)){Text("Giọng Omni cho tiến độ",style=MaterialTheme.typography.titleSmall);Text("Đọc tiến độ và thông tin sơ bộ có nguồn bằng cùng voice ID. Có thêm lượt API; nếu lỗi, dùng giọng ngoại tuyến cho thông báo trạng thái.",style=MaterialTheme.typography.bodySmall)}
        Switch(checked=omniProgress,onCheckedChange=onOmniProgress)
      }
      HorizontalDivider()
      Text("Giọng nói",style=MaterialTheme.typography.titleSmall)
      Text("Đổi giọng áp dụng từ cuộc gọi tiếp theo.",style=MaterialTheme.typography.bodySmall)
      MimiVoicePreferences.voices.forEach{(id,label)->
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
          RadioButton(selected=voice==id,onClick={onVoice(id)})
          Column(Modifier.weight(1f)){
            Text(id,style=MaterialTheme.typography.bodyLarge)
            Text(label,style=MaterialTheme.typography.bodySmall)
            if(activeVoice==id)Text("Giọng hiện tại",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
          }
        }
      }
      if(activeVoice!=voice)Text("Đã chọn "+voice+" cho lần gọi sau.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
    }
  },confirmButton={TextButton(onClick=onClose){Text("Xong")}})
}
