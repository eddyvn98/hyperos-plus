package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
  onMute:()->Unit,onSpeaker:()->Unit,onHangup:()->Unit,onDelegate:()->Unit){
  Dialog(onDismissRequest=onHangup,properties=DialogProperties(usePlatformDefaultWidth=false)){
    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
      Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(16.dp)){
        Text("Mimi",style=MaterialTheme.typography.headlineLarge)
        Text(status,style=MaterialTheme.typography.bodyMedium)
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
            val speakerLabel=if(speaker)"Loa ngoài" else "Loa thoại"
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
