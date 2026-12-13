package com.hyperosplus.app.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import kotlin.math.roundToInt

@Composable internal fun AdaptiveResponseView(block:AdaptiveBlock,onFollowUp:((String)->Unit)?){
  when(block){
    is AdaptiveBlock.Form->AdaptiveForm(block,onFollowUp)
    is AdaptiveBlock.Plot->AdaptivePlot(block)
    is AdaptiveBlock.Metrics->Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
      Text(block.title,style=MaterialTheme.typography.titleMedium)
      BoxWithConstraints(Modifier.fillMaxWidth()){
        val columns=if(maxWidth>=320.dp)2 else 1
        Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
          block.items.chunked(columns).forEach{row->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
              row.forEach{metric->
                Surface(Modifier.weight(1f),shape=RoundedCornerShape(10.dp),color=MaterialTheme.colorScheme.surfaceVariant){
                  Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text(metric.label,style=MaterialTheme.typography.labelMedium)
                    Text(metric.value,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
                    if(metric.detail.isNotBlank())Text(metric.detail,style=MaterialTheme.typography.bodySmall)
                  }
                }
              }
              repeat(columns-row.size){Spacer(Modifier.weight(1f))}
            }
          }
        }
      }
    }
    is AdaptiveBlock.Gallery->{
      val state=rememberUiValues(mapOf("page" to "0"))
      val index=state.values["page"]?.toIntOrNull()?.coerceIn(block.items.indices)?:0
      Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text(block.title,style=MaterialTheme.typography.titleMedium)
        if(LocalUiStreaming.current){Text("Tệp sẽ khả dụng sau khi phản hồi kết thúc.");return@Column}
        key(block.items[index]){ArtifactPreview(block.items[index])}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
          TextButton(enabled=state.ready&&index>0,onClick={state.change("page",(index-1).toString())}){Text("Trước")}
          Text((index+1).toString()+" / "+block.items.size)
          TextButton(enabled=state.ready&&index<block.items.lastIndex,onClick={state.change("page",(index+1).toString())}){Text("Tiếp")}
        }
        UiSaveControls(state)
      }
    }
    is AdaptiveBlock.Links->{
      val uri=LocalUriHandler.current
      val streaming=LocalUiStreaming.current
      var selected by remember(block){mutableStateOf<Pair<String,String>?>(null)}
      var error by remember(block){mutableStateOf(false)}
      Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text(block.title,style=MaterialTheme.typography.titleMedium)
        block.items.forEach{(label,url)->
          OutlinedButton(enabled=!streaming,onClick={selected=label to url},modifier=Modifier.fillMaxWidth()){
            Column(Modifier.weight(1f)){Text(label);Text(url,style=MaterialTheme.typography.labelSmall,maxLines=2)}
            Text(" ›")
          }
        }
        if(error)Text("Không mở được liên kết.",color=MaterialTheme.colorScheme.error)
      }
      selected?.let{(_,url)->AlertDialog(onDismissRequest={selected=null},title={Text("Mở liên kết bên ngoài?")},
        text={Text(url)},confirmButton={TextButton(onClick={selected=null;try{uri.openUri(url)}catch(_:Exception){error=true}}){Text("Mở")}},
        dismissButton={TextButton(onClick={selected=null}){Text("Hủy")}})}
    }
    is AdaptiveBlock.Layout->{
      val parent=LocalUiBlockScope.current
      Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text(block.title,style=MaterialTheme.typography.titleMedium)
        BoxWithConstraints(Modifier.fillMaxWidth()){
          // Keep forms and charts full-width; only short metric cards may share a row.
          val cols=if(block.columns==2&&maxWidth>=600.dp&&block.children.all{it is AdaptiveBlock.Metrics})2 else 1
          Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
            block.children.withIndex().toList().chunked(cols).forEach{row->
              Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                row.forEach{(index,child)->Box(Modifier.weight(1f)){
                  CompositionLocalProvider(LocalUiBlockScope provides parent?.child(index)){
                    key(index){AdaptiveResponseView(child,onFollowUp)}
                  }
                }}
                repeat(cols-row.size){Spacer(Modifier.weight(1f))}
              }
            }
          }
        }
      }
    }
  }
}

@Composable private fun AdaptiveForm(form:AdaptiveBlock.Form,onFollowUp:((String)->Unit)?){
  val state=rememberUiValues(form.fields.associate{it.id to it.initial})
  val enabled=state.ready&&!state.saving&&!LocalUiStreaming.current
  val draft=AdaptiveUi.draft(form,state.values)
  Column(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
    Text(form.title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
    form.fields.forEach{field->
      val value=state.values[field.id]?:field.initial
      when(field.kind){
        "checkbox"->Row(verticalAlignment=Alignment.CenterVertically){
          Checkbox(checked=value=="true",onCheckedChange={state.change(field.id,it.toString())},enabled=enabled)
          Text(field.label)
        }
        "select"->{
          var open by remember(field.id){mutableStateOf(false)}
          Text(field.label,style=MaterialTheme.typography.labelMedium)
          Box{
            OutlinedButton(enabled=enabled,onClick={open=true},modifier=Modifier.fillMaxWidth()){
              Text(value,Modifier.weight(1f));Text("⌄")
            }
            DropdownMenu(expanded=open,onDismissRequest={open=false}){
              field.options.forEach{option->DropdownMenuItem(text={Text(option)},onClick={state.change(field.id,option);open=false})}
            }
          }
        }
        "slider"->{
          val current=AdaptiveUi.normalize(field,value)?.toDoubleOrNull()?:field.initial.toDouble()
          val intervals=((field.max-field.min)/field.step).roundToInt()
          Text(field.label+": "+NumberFormat.getNumberInstance().format(current))
          Slider(value=((current-field.min)/(field.max-field.min)).toFloat().coerceIn(0f,1f),
            onValueChange={v->val step=(v*intervals).roundToInt().coerceIn(0,intervals)
              state.change(field.id,(field.min+step*field.step).coerceIn(field.min,field.max).toString())},
            enabled=enabled,steps=(intervals-1).coerceAtLeast(0))
          Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Text(field.min.toString(),style=MaterialTheme.typography.labelSmall);Text(field.max.toString(),style=MaterialTheme.typography.labelSmall)
          }
        }
        else->OutlinedTextField(value=value,onValueChange={state.change(field.id,it)},enabled=enabled,
          label={Text(field.label+(if(field.required)" *" else ""))},isError=AdaptiveUi.normalize(field,value)==null,
          modifier=Modifier.fillMaxWidth(),singleLine=field.kind=="number",maxLines=3,
          keyboardOptions=KeyboardOptions(keyboardType=if(field.kind=="number")KeyboardType.Decimal else KeyboardType.Text))
      }
    }
    Text("Chỉ đưa lựa chọn vào ô chat; bạn kiểm tra trước khi gửi. Lưu lựa chọn sẽ ghi dữ liệu vào lịch sử cục bộ; không nhập mật khẩu hay mã xác thực.",style=MaterialTheme.typography.bodySmall)
    if(onFollowUp!=null)Button(enabled=enabled&&draft!=null,onClick={draft?.let(onFollowUp)},modifier=Modifier.fillMaxWidth()){Text("Đưa vào ô chat")}
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
      TextButton(enabled=enabled,onClick={state.reset()}){Text("Đặt lại")}
    }
    UiSaveControls(state,draft!=null)
  }
}

internal data class PlotBounds(val minX:Double,val maxX:Double,val minY:Double,val maxY:Double){
  fun x(v:Double)=((v-minX)/(maxX-minX)).toFloat()
  fun y(v:Double)=((maxY-v)/(maxY-minY)).toFloat()
  companion object{
    fun of(b:AdaptiveBlock.Plot):PlotBounds{
      val all=b.series.flatMap{it.points}
      var x0=all.minOf{it.x};var x1=all.maxOf{it.x}
      var y0=all.minOf{it.y};var y1=all.maxOf{it.y}
      if(b.kind=="bar"){
        val xs=all.map{it.x}.distinct().sorted()
        val gap=xs.zipWithNext().minOfOrNull{(a,c)->c-a}?:1.0
        x0-=gap/2;x1+=gap/2;y0=minOf(0.0,y0);y1=maxOf(0.0,y1)
      }
      if(x0==x1){x0-=1;x1+=1}
      if(y0==y1){y0-=1;y1+=1}
      return PlotBounds(x0,x1,y0,y1)
    }
  }
}
@Composable private fun AdaptivePlot(block:AdaptiveBlock.Plot){
  val state=rememberUiValues(mapOf("series" to "0","point" to "0"))
  val seriesIndex=state.values["series"]?.toIntOrNull()?.coerceIn(block.series.indices)?:0
  val series=block.series[seriesIndex]
  val pointIndex=state.values["point"]?.toIntOrNull()?.coerceIn(series.points.indices)?:0
  val point=series.points[pointIndex]
  val enabled=state.ready&&!state.saving&&!LocalUiStreaming.current
  val bounds=remember(block){PlotBounds.of(block)}
  val primary=MaterialTheme.colorScheme.primary
  val colors=listOf(primary,MaterialTheme.colorScheme.tertiary,Color(0xff287f9b),Color(0xff9a6aa8))
  val axis=MaterialTheme.colorScheme.outlineVariant
  val fmt=remember{NumberFormat.getNumberInstance().apply{maximumFractionDigits=3}}
  Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
    Text(block.title,style=MaterialTheme.typography.titleMedium)
    Text("Y: "+fmt.format(bounds.minY)+" – "+fmt.format(bounds.maxY)+" "+block.yUnit,style=MaterialTheme.typography.labelSmall)
    Canvas(Modifier.fillMaxWidth().height(200.dp).pointerInput(block,enabled){
      if(enabled)detectTapGestures{tap->
        val pad=12.dp.toPx();val w=(size.width-2*pad).coerceAtLeast(1f);val h=(size.height-2*pad).coerceAtLeast(1f)
        var best=Float.MAX_VALUE;var si=0;var pi=0
        block.series.forEachIndexed{i,s->s.points.forEachIndexed{j,p->
          val dx=pad+w*bounds.x(p.x)-tap.x;val dy=pad+h*bounds.y(p.y)-tap.y
          val distance=dx*dx+dy*dy
          if(distance<best){best=distance;si=i;pi=j}
        }}
        state.change("series",si.toString());state.change("point",pi.toString())
      }
    }){
      val pad=12.dp.toPx();val w=(size.width-2*pad).coerceAtLeast(1f);val h=(size.height-2*pad).coerceAtLeast(1f)
      fun pos(p:UiPoint)=Offset(pad+w*bounds.x(p.x),pad+h*bounds.y(p.y))
      repeat(5){i->val y=pad+h*i/4f;drawLine(axis,Offset(pad,y),Offset(pad+w,y))}
      drawLine(axis,Offset(pad,pad),Offset(pad,pad+h))
      val allX=block.series.flatMap{it.points}.map{it.x}.distinct().sorted()
      val gap=allX.zipWithNext().minOfOrNull{(a,c)->c-a}?:1.0
      val width=(w*(gap/(bounds.maxX-bounds.minX)).toFloat()*0.75f/block.series.size).coerceAtLeast(1f)
      block.series.forEachIndexed{i,s->
        val color=colors[i]
        s.points.forEachIndexed{j,p->
          val at=pos(p)
          if(block.kind=="bar"){
            val base=pad+h*bounds.y(0.0);val x=at.x+width*(i-(block.series.size-1)/2f)
            drawRect(color.copy(alpha=if(i==seriesIndex&&j==pointIndex)1f else .7f),
              Offset(x-width/2,minOf(base,at.y)),Size(width,kotlin.math.abs(base-at.y).coerceAtLeast(1f)))
          }else{
            if(block.kind=="line"&&j>0)drawLine(color,pos(s.points[j-1]),at,strokeWidth=2.dp.toPx())
            drawCircle(color,if(i==seriesIndex&&j==pointIndex)6.dp.toPx() else 3.dp.toPx(),at)
          }
        }
      }
    }
    Text("X: "+fmt.format(bounds.minX)+" – "+fmt.format(bounds.maxX)+" "+block.xUnit,style=MaterialTheme.typography.labelSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
      block.series.forEachIndexed{i,s->FilterChip(selected=i==seriesIndex,enabled=enabled,
        onClick={state.change("series",i.toString());state.change("point","0")},
        label={Text(s.label)},leadingIcon={Box(Modifier.size(9.dp).background(colors[i],RoundedCornerShape(2.dp)))})}
    }
    Text(series.label+" · X "+fmt.format(point.x)+" "+block.xUnit+" · Y "+fmt.format(point.y)+" "+block.yUnit,
      style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.Medium)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
      TextButton(enabled=enabled&&pointIndex>0,onClick={state.change("point",(pointIndex-1).toString())}){Text("Điểm trước")}
      TextButton(enabled=enabled&&pointIndex<series.points.lastIndex,onClick={state.change("point",(pointIndex+1).toString())}){Text("Điểm sau")}
    }
    UiSaveControls(state)
  }
}
