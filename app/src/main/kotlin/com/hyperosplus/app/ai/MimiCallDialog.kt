package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable internal fun MimiCallDialog(status:String,user:String,assistant:String,muted:Boolean,speaker:Boolean,running:Boolean,canDelegate:Boolean,
  onMute:()->Unit,onSpeaker:()->Unit,onHangup:()->Unit,onMinimize:()->Unit,onDelegate:()->Unit,
  speed:Float=MimiVoicePreferences.DEFAULT_SPEED,voice:String=MimiVoicePreferences.DEFAULT_VOICE,activeVoice:String=voice,actualSpeed:Float?=null,onSpeed:(Float)->Unit={},onVoice:(String)->Unit={}){
  Dialog(onDismissRequest=onMinimize,properties=DialogProperties(usePlatformDefaultWidth=false)){
    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
      Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(16.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
          IconButton(onClick=onMinimize){Icon(Icons.Default.KeyboardArrowDown,"Thu gọn cuộc gọi")}
          Text("Mimi",Modifier.weight(1f),style=MaterialTheme.typography.headlineLarge)
        }
        Text(status,style=MaterialTheme.typography.bodyMedium)
        MimiCallVoiceOptions(speed,voice,activeVoice,actualSpeed,onSpeed,onVoice)
        Box(Modifier.size(112.dp),contentAlignment=Alignment.Center){
          Surface(shape=MaterialTheme.shapes.extraLarge,color=MaterialTheme.colorScheme.primaryContainer,modifier=Modifier.fillMaxSize()){
            Box(contentAlignment=Alignment.Center){Icon(Icons.Default.Call,"Cuộc gọi Mimi",Modifier.size(54.dp))}
          }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
          if(user.isNotBlank())Text("Bạn: "+user)
          if(assistant.isNotBlank())Text("Mimi: "+assistant)
        }
        if(canDelegate&&running)OutlinedButton(onClick=onDelegate){Text("Giao câu vừa nói cho agent")}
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
  }
}

@Composable internal fun MimiCompactCallBar(startedAt:Long,status:String,muted:Boolean,onExpand:()->Unit,onMute:()->Unit,onHangup:()->Unit){
  var seconds by remember(startedAt){mutableStateOf(0L)}
  LaunchedEffect(startedAt){while(true){seconds=((android.os.SystemClock.elapsedRealtime()-startedAt)/1000).coerceAtLeast(0);kotlinx.coroutines.delay(1000)}}
  val time=java.lang.String.format(java.util.Locale.ROOT,"%02d:%02d",seconds/60,seconds%60)
  val micIcon=if(muted)Icons.Default.MicOff else Icons.Default.Mic
  Surface(color=MaterialTheme.colorScheme.primaryContainer){
    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
      IconButton(onClick=onExpand){Icon(Icons.Default.Call,"Mở cuộc gọi")}
      TextButton(onClick=onExpand,modifier=Modifier.weight(1f),contentPadding=PaddingValues(0.dp)){
        Column(Modifier.fillMaxWidth()){
          Text("Mimi · "+time,style=MaterialTheme.typography.labelLarge)
          Text(status,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall)
        }
      }
      IconButton(onClick=onMute){Icon(micIcon,"Bật/tắt mic cuộc gọi")}
      IconButton(onClick=onHangup){Icon(Icons.Default.CallEnd,"Kết thúc cuộc gọi",tint=MaterialTheme.colorScheme.error)}
    }
  }
}

@Composable internal fun MimiCallVoiceOptions(speed:Float,voice:String,activeVoice:String,actualSpeed:Float?,onSpeed:(Float)->Unit,onVoice:(String)->Unit){
  var speedMenu by remember{mutableStateOf(false)}
  var voiceMenu by remember{mutableStateOf(false)}
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
    Box(Modifier.weight(1f)){
      OutlinedButton(onClick={speedMenu=true},modifier=Modifier.fillMaxWidth()){Text(MimiVoicePreferences.speedLabel(speed)+" ▾")}
      DropdownMenu(expanded=speedMenu,onDismissRequest={speedMenu=false}){
        MimiVoicePreferences.speeds.forEach{value->DropdownMenuItem(text={Text(MimiVoicePreferences.speedLabel(value))},onClick={speedMenu=false;onSpeed(value)})}
      }
    }
    Box(Modifier.weight(1f)){
      OutlinedButton(onClick={voiceMenu=true},modifier=Modifier.fillMaxWidth()){Text(voice+" ▾",maxLines=1)}
      DropdownMenu(expanded=voiceMenu,onDismissRequest={voiceMenu=false}){
        MimiVoicePreferences.voices.forEach{(id,label)->DropdownMenuItem(text={Column{Text(id);Text(label,style=MaterialTheme.typography.labelSmall)}},onClick={voiceMenu=false;onVoice(id)})}
      }
    }
  }
  if(activeVoice!=voice)Text("Giọng "+voice+" áp dụng từ cuộc gọi sau.",style=MaterialTheme.typography.labelSmall)
  if(actualSpeed!=null&&actualSpeed!=speed)Text("Đang phát "+MimiVoicePreferences.speedLabel(actualSpeed)+"; thiết bị chưa áp dụng tốc độ yêu cầu.",style=MaterialTheme.typography.labelSmall)
}
