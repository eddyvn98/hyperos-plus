package com.hyperosplus.app.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.NumberFormat

@Composable internal fun RichResponseView(block:RichBlock,onFollowUp:((String)->Unit)?=null){
  when(block){
    is RichBlock.Chart->{
      val fmt=remember{NumberFormat.getNumberInstance().apply{maximumFractionDigits=3}}
      val primary=MaterialTheme.colorScheme.primary
      val axis=MaterialTheme.colorScheme.outlineVariant
      val min=minOf(0.0,block.points.minOf{it.second})
      val max=maxOf(0.0,block.points.maxOf{it.second})
      val range=(max-min).takeIf{it>0}?:1.0
      Column(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text(block.title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
        if(block.kind=="line"){
          Canvas(Modifier.fillMaxWidth().height(156.dp)){
            val pad=8.dp.toPx()
            val w=(size.width-2*pad).coerceAtLeast(1f);val h=(size.height-2*pad).coerceAtLeast(1f)
            fun y(v:Double)=pad+h*((max-v)/range).toFloat()
            fun x(i:Int)=pad+w*i/(block.points.size-1).coerceAtLeast(1)
            drawLine(axis,Offset(pad,y(0.0)),Offset(pad+w,y(0.0)),strokeWidth=1.dp.toPx())
            block.points.forEachIndexed{i,p->
              if(i>0)drawLine(primary,Offset(x(i-1),y(block.points[i-1].second)),Offset(x(i),y(p.second)),strokeWidth=2.dp.toPx())
              drawCircle(primary,3.dp.toPx(),Offset(x(i),y(p.second)))
            }
          }
        }
        block.points.forEach{(label,value)->
          Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
            Text(fmt.format(value)+(if(block.unit.isBlank())"" else " "+block.unit),style=MaterialTheme.typography.labelMedium)
          }
          if(block.kind=="bar")Canvas(Modifier.fillMaxWidth().height(13.dp)){
            val zero=size.width*((0-min)/range).toFloat()
            val v=size.width*((value-min)/range).toFloat()
            drawLine(axis,Offset(0f,size.height/2),Offset(size.width,size.height/2),strokeWidth=size.height)
            drawLine(primary,Offset(zero,size.height/2),Offset(v,size.height/2),strokeWidth=size.height)
          }
        }
      }
    }
    is RichBlock.Flow->Column(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
      Text(block.title,style=MaterialTheme.typography.titleMedium)
      block.steps.forEachIndexed{i,step->
        Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceVariant){
          Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
            Text("${i+1}.",color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold)
            Spacer(Modifier.width(10.dp));Text(step,Modifier.weight(1f))
          }
        }
        if(i<block.steps.lastIndex)Text("↓",Modifier.align(Alignment.CenterHorizontally),color=MaterialTheme.colorScheme.outline)
      }
    }
    is RichBlock.Callout->{
      val color=when(block.tone){"warning"->MaterialTheme.colorScheme.errorContainer;"success"->MaterialTheme.colorScheme.tertiaryContainer;else->MaterialTheme.colorScheme.surfaceVariant}
      Surface(color=color,shape=RoundedCornerShape(12.dp)){
        Column(Modifier.fillMaxWidth().padding(12.dp)){Text(block.title,fontWeight=FontWeight.SemiBold);Text(block.text)}
      }
    }
    is RichBlock.Artifact->ArtifactPreview(block.value)
    is RichBlock.FollowUps->if(onFollowUp!=null){
      Column(Modifier.fillMaxWidth().padding(top=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text("Tiếp theo",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        block.items.forEach{q->OutlinedButton(onClick={onFollowUp(q)},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp)){
          Text(q,Modifier.weight(1f));Text(" ›")
        }}
      }
    }
  }
}
@Composable internal fun RichTable(headers:List<String>,rows:List<List<String>>,cell:@Composable(String)->Unit){
  val widths=headers.indices.map{i->(listOf(headers[i])+rows.map{it.getOrElse(i){""}}).maxOf{it.length}.coerceIn(8,26)*7+28}
  Surface(shape=RoundedCornerShape(8.dp),color=MaterialTheme.colorScheme.surfaceVariant){
    Column(Modifier.horizontalScroll(rememberScrollState())){
      (listOf(headers)+rows).forEachIndexed{index,row->
        Surface(color=if(index==0)MaterialTheme.colorScheme.secondaryContainer else if(index%2==0)MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant){
          Row{headers.indices.forEach{i->Box(Modifier.width(widths[i].dp).padding(8.dp)){cell(row.getOrElse(i){""})}}}
        }
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
      }
    }
  }
}
