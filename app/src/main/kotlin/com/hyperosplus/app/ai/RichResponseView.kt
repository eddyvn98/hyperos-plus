package com.hyperosplus.app.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.input.KeyboardType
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
      val state=rememberUiValues(mapOf("selected" to "-1"))
      val selected=state.values["selected"]?.toIntOrNull()?.takeIf{it in block.points.indices}?:-1
      val palette=listOf(primary,MaterialTheme.colorScheme.tertiary,MaterialTheme.colorScheme.secondary,Color(0xFFB86B21),Color(0xFF328E8C),Color(0xFF8071B9),Color(0xFFB75F79),Color(0xFF64864A))
      val total=if(block.kind=="pie")block.points.sumOf{it.second} else 0.0
      Column(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text(block.title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
        if(block.kind=="pie"){
          Canvas(Modifier.fillMaxWidth().height(180.dp)){
            val diameter=minOf(size.width,size.height)*0.88f
            val top=Offset((size.width-diameter)/2,(size.height-diameter)/2)
            var start=-90f
            block.points.forEachIndexed{i,p->
              val sweep=(p.second/total*360).toFloat()
              if(sweep>0)drawArc(palette[i%palette.size].copy(alpha=if(selected<0||selected==i)1f else 0.32f),start,sweep,true,topLeft=top,size=Size(diameter,diameter))
              start+=sweep
            }
          }
        }
        if(block.kind=="line"){
          Canvas(Modifier.fillMaxWidth().height(156.dp)){
            val pad=8.dp.toPx()
            val w=(size.width-2*pad).coerceAtLeast(1f);val h=(size.height-2*pad).coerceAtLeast(1f)
            fun y(v:Double)=pad+h*((max-v)/range).toFloat()
            fun x(i:Int)=pad+w*i/(block.points.size-1).coerceAtLeast(1)
            drawLine(axis,Offset(pad,y(0.0)),Offset(pad+w,y(0.0)),strokeWidth=1.dp.toPx())
            block.points.forEachIndexed{i,p->
              if(i>0)drawLine(primary,Offset(x(i-1),y(block.points[i-1].second)),Offset(x(i),y(p.second)),strokeWidth=2.dp.toPx())
              drawCircle(primary,if(selected==i)6.dp.toPx() else 3.dp.toPx(),Offset(x(i),y(p.second)))
            }
          }
        }
        block.points.forEachIndexed{i,(label,value)->
          Row(Modifier.fillMaxWidth().clickable(enabled=!LocalUiStreaming.current&&state.ready){state.change("selected",(if(selected==i)-1 else i).toString())}.background(if(selected==i)MaterialTheme.colorScheme.surfaceVariant else Color.Transparent).padding(vertical=5.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            if(block.kind=="pie"){Box(Modifier.size(10.dp).background(palette[i%palette.size]));Spacer(Modifier.width(6.dp))}
            Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall,fontWeight=if(selected==i)FontWeight.Bold else FontWeight.Normal)
            Text(fmt.format(value)+(if(block.unit.isBlank())"" else " "+block.unit)+(if(block.kind=="pie")" · "+fmt.format(value/total*100)+"%" else ""),style=MaterialTheme.typography.labelMedium)
          }
          if(block.kind=="bar")Canvas(Modifier.fillMaxWidth().height(13.dp)){
            val zero=size.width*((0-min)/range).toFloat()
            val v=size.width*((value-min)/range).toFloat()
            drawLine(axis,Offset(0f,size.height/2),Offset(size.width,size.height/2),strokeWidth=size.height)
            drawLine(primary.copy(alpha=if(selected<0||selected==i)1f else 0.32f),Offset(zero,size.height/2),Offset(v,size.height/2),strokeWidth=size.height)
          }
        }
        UiSaveControls(state)
      }
    }
    is RichBlock.Sources->SourceSummaryView(block.items)
    is RichBlock.Adaptive->AdaptiveResponseView(block.value,onFollowUp)
    is RichBlock.Calculator->CalculatorView(block)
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
    is RichBlock.Artifact->if(LocalUiStreaming.current)Text("Tệp khả dụng sau khi phản hồi kết thúc.")else ArtifactPreview(block.value)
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
@Composable internal fun RichTable(headers:List<String>,rows:List<List<String>>,cell: @Composable (String) -> Unit){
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

@Composable private fun CalculatorView(block:RichBlock.Calculator){
  val state=rememberUiValues(block.inputs.associate{it.id to it.value.toString().removeSuffix(".0")})
  val fields=state.values
  val values=block.inputs.mapNotNull{field->
    fields[field.id]?.trim()?.replace(',','.')?.toDoubleOrNull()?.takeIf{it.isFinite()&&kotlin.math.abs(it)<=1e15}?.let{field.id to it}
  }.toMap()
  val result=if(values.size==block.inputs.size)LocalCalculator.evaluate(block.expression,values) else null
  val fmt=remember{NumberFormat.getNumberInstance().apply{maximumFractionDigits=8}}
  Column(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
    Text(block.title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
    Text(LocalCalculator.formula(block.expression,block.inputs.associate{it.id to it.label}),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    block.inputs.forEach{field->
      OutlinedTextField(value=fields[field.id].orEmpty(),onValueChange={state.change(field.id,it.take(40))},enabled=state.ready&&!LocalUiStreaming.current,label={Text(field.label+(if(field.unit.isBlank())"" else " ("+field.unit+")"))},
        singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
    }
    Text(if(result==null)"Không tính được với các giá trị này." else fmt.format(result)+(if(block.unit.isBlank())"" else " "+block.unit),style=MaterialTheme.typography.headlineSmall,
      color=if(result==null)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,fontWeight=FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
      Text("Tính trên máy · Không gọi AI",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
      TextButton(enabled=state.ready&&!LocalUiStreaming.current,onClick={state.reset()}){Text("Đặt lại")}
    }
    UiSaveControls(state,values.size==block.inputs.size)
  }
}
