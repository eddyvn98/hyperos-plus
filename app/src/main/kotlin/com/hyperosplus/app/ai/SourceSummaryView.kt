package com.hyperosplus.app.ai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable internal fun SourceSummaryView(items:List<SourceEntry>){
  var expanded by remember(items){mutableStateOf(false)}
  var selected by remember(items){mutableStateOf<SourceEntry?>(null)}
  var error by remember(items){mutableStateOf(false)}
  val uri=LocalUriHandler.current
  val sites=remember(items){items.groupBy{it.site}}
  val preview=remember(sites){sites.keys.take(2).joinToString(" · ")}
  val rest=(sites.size-2).coerceAtLeast(0)
  val suffix=if(rest>0)" +"+rest else ""
  val streaming=LocalUiStreaming.current
  Surface(shape=RoundedCornerShape(24.dp),border=androidx.compose.foundation.BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant),
    modifier=Modifier.padding(vertical=4.dp).clickable(enabled=!streaming){expanded=true}){
    Row(Modifier.padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
      Text("Nguồn · "+items.size,style=MaterialTheme.typography.labelMedium)
      Text(preview+suffix,Modifier.weight(1f,fill=false),style=MaterialTheme.typography.labelSmall,
        color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
      Text("›",style=MaterialTheme.typography.titleMedium)
    }
  }
  if(expanded)AlertDialog(onDismissRequest={expanded=false},title={Text("Nguồn tham khảo ("+items.size+")")},
    text={Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
      Text("Các URL do công cụ trả về. Không phải mọi nguồn đều hỗ trợ mọi kết luận.",style=MaterialTheme.typography.bodySmall)
      sites.forEach{(site,links)->
        Text(site,style=MaterialTheme.typography.titleSmall)
        links.forEach{entry->
          Row(Modifier.fillMaxWidth().clickable{selected=entry}.padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
            Text(entry.path,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis)
            Text(" ↗",color=MaterialTheme.colorScheme.primary)
          }
        }
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
      }
      if(error)Text("Không mở được liên kết.",color=MaterialTheme.colorScheme.error)
    }},confirmButton={TextButton(onClick={expanded=false}){Text("Đóng")}})
  selected?.let{entry->
    AlertDialog(onDismissRequest={selected=null},title={Text("Mở nguồn bên ngoài?")},text={Text(entry.url)},
      confirmButton={TextButton(onClick={selected=null;try{uri.openUri(entry.url)}catch(_:Exception){error=true}}){Text("Mở")}},
      dismissButton={TextButton(onClick={selected=null}){Text("Hủy")}})
  }
}
