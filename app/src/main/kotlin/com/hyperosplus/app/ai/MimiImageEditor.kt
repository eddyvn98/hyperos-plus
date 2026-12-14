package com.hyperosplus.app.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal enum class AnnotationTool(val label:String){
  FREEHAND("Vẽ"),CIRCLE("Hình tròn"),RECT("Hình chữ nhật"),ARROW("Mũi tên")
}

internal data class NormalizedPoint(val x:Float,val y:Float)
internal data class AnnotationStroke(val tool:AnnotationTool,val colorArgb:Int,val points:List<NormalizedPoint>,val strokeRatio:Float=0.008f)

internal object MimiImageAnnotator{
  val palette=listOf(
    0xFFE53935.toInt(), // Red
    0xFFFB8C00.toInt(), // Orange
    0xFFFDD835.toInt(), // Yellow
    0xFF43A047.toInt(), // Green
    0xFF00ACC1.toInt(), // Cyan
    0xFF1E88E5.toInt(), // Blue
    0xFFFFFFFF.toInt(), // White
    0xFF111111.toInt()  // Black
  )

  fun sampleSize(width:Int,height:Int,maxEdge:Int=2048):Int{
    if(width<=0||height<=0||maxEdge<=0)return 1
    var sample=1
    while((width/sample)>maxEdge||(height/sample)>maxEdge)sample*=2
    return sample
  }

  fun decodeBounded(bytes:ByteArray,maxEdge:Int=2048):Bitmap?{
    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
    val opts=BitmapFactory.Options().apply{inSampleSize=sampleSize(bounds.outWidth,bounds.outHeight,maxEdge)}
    return BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
  }

  fun normalize(x:Float,y:Float,boxWidth:Float,boxHeight:Float,imgWidth:Float,imgHeight:Float):NormalizedPoint?{
    if(boxWidth<=0f||boxHeight<=0f||imgWidth<=0f||imgHeight<=0f)return null
    val scale=min(boxWidth/imgWidth,boxHeight/imgHeight)
    val drawnW=imgWidth*scale
    val drawnH=imgHeight*scale
    val left=(boxWidth-drawnW)/2f
    val top=(boxHeight-drawnH)/2f
    val nx=((x-left)/drawnW).coerceIn(0f,1f)
    val ny=((y-top)/drawnH).coerceIn(0f,1f)
    return NormalizedPoint(nx,ny)
  }

  fun render(source:Bitmap,strokes:List<AnnotationStroke>):ByteArray{
    val copy=source.copy(Bitmap.Config.ARGB_8888,true)
    val canvas=android.graphics.Canvas(copy)
    val w=copy.width.toFloat()
    val h=copy.height.toFloat()
    val baseDim=min(w,h).coerceAtLeast(1f)
    for(stroke in strokes){
      if(stroke.points.isEmpty())continue
      val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{
        color=stroke.colorArgb
        style=Paint.Style.STROKE
        strokeWidth=(baseDim*stroke.strokeRatio).coerceIn(4f,24f)
        strokeCap=Paint.Cap.ROUND
        strokeJoin=Paint.Join.ROUND
      }
      val start=stroke.points.first()
      val end=stroke.points.last()
      when(stroke.tool){
        AnnotationTool.FREEHAND->{
          val path=Path()
          path.moveTo(start.x*w,start.y*h)
          for(i in 1 until stroke.points.size){
            val pt=stroke.points[i]
            path.lineTo(pt.x*w,pt.y*h)
          }
          canvas.drawPath(path,paint)
        }
        AnnotationTool.RECT->{
          val rect=RectF(min(start.x,end.x)*w,min(start.y,end.y)*h,maxOf(start.x,end.x)*w,maxOf(start.y,end.y)*h)
          canvas.drawRect(rect,paint)
        }
        AnnotationTool.CIRCLE->{
          val rect=RectF(min(start.x,end.x)*w,min(start.y,end.y)*h,maxOf(start.x,end.x)*w,maxOf(start.y,end.y)*h)
          canvas.drawOval(rect,paint)
        }
        AnnotationTool.ARROW->{
          val sx=start.x*w;val sy=start.y*h;val ex=end.x*w;val ey=end.y*h
          canvas.drawLine(sx,sy,ex,ey,paint)
          val angle=atan2((ey-sy).toDouble(),(ex-sx).toDouble())
          val head=(paint.strokeWidth*4.2f).coerceIn(18f,64f)
          val a1=angle-Math.PI/6
          val a2=angle+Math.PI/6
          canvas.drawLine(ex,ey,(ex-head*cos(a1)).toFloat(),(ey-head*sin(a1)).toFloat(),paint)
          canvas.drawLine(ex,ey,(ex-head*cos(a2)).toFloat(),(ey-head*sin(a2)).toFloat(),paint)
        }
      }
    }
    val out=ByteArrayOutputStream()
    copy.compress(Bitmap.CompressFormat.JPEG,90,out)
    copy.recycle()
    return out.toByteArray()
  }
}

@Composable internal fun MimiImageAnnotatorDialog(
  bytes:ByteArray,
  onDismiss:()->Unit,
  onConfirm:(ByteArray)->Unit
){
  val decoded by produceState<Pair<Boolean,Bitmap?>>(false to null,bytes){
    value=true to withContext(Dispatchers.Default){runCatching{MimiImageAnnotator.decodeBounded(bytes)}.getOrNull()}
  }
  val loaded=decoded.first
  val bitmap=decoded.second
  var strokes by remember(bytes){mutableStateOf(emptyList<AnnotationStroke>())}
  var activeStroke by remember(bytes){mutableStateOf<AnnotationStroke?>(null)}
  var tool by remember{mutableStateOf(AnnotationTool.FREEHAND)}
  var selectedColor by remember{mutableStateOf(MimiImageAnnotator.palette.first())}
  var canvasSize by remember{mutableStateOf(IntSize.Zero)}
  var confirmDiscard by remember{mutableStateOf(false)}
  var rendering by remember(bytes){mutableStateOf(false)}
  val scope=rememberCoroutineScope()

  LaunchedEffect(loaded,bitmap){
    if(loaded&&bitmap==null)onDismiss()
  }

  if(!loaded){
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
      Box(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center){
        CircularProgressIndicator(color=Color.White)
      }
    }
    return
  }
  if(bitmap==null)return

  Dialog(onDismissRequest={if(strokes.isNotEmpty())confirmDiscard=true else onDismiss()},properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
    Surface(Modifier.fillMaxSize(),color=Color.Black){
      Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()){
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
          IconButton(enabled=strokes.isNotEmpty(),onClick={strokes=strokes.dropLast(1)}){
            Icon(Icons.AutoMirrored.Filled.Undo,"Hoàn tác",tint=if(strokes.isNotEmpty())Color.White else Color.Gray)
          }
          TextButton(enabled=strokes.isNotEmpty(),onClick={strokes=emptyList();activeStroke=null}){
            Text("Xóa hết",color=if(strokes.isNotEmpty())Color.White else Color.Gray)
          }
        }
        Box(
          Modifier.weight(1f).fillMaxWidth().onSizeChanged{canvasSize=it}.pointerInput(tool,selectedColor,canvasSize){
            detectDragGestures(
              onDragStart={offset->
                val pt=MimiImageAnnotator.normalize(offset.x,offset.y,canvasSize.width.toFloat(),canvasSize.height.toFloat(),bitmap.width.toFloat(),bitmap.height.toFloat())
                if(pt!=null)activeStroke=AnnotationStroke(tool,selectedColor,listOf(pt))
              },
              onDrag={change,_->
                change.consume()
                val pt=MimiImageAnnotator.normalize(change.position.x,change.position.y,canvasSize.width.toFloat(),canvasSize.height.toFloat(),bitmap.width.toFloat(),bitmap.height.toFloat())
                val cur=activeStroke
                if(pt!=null&&cur!=null){
                  val nextPts=if(cur.tool==AnnotationTool.FREEHAND)cur.points+pt else listOf(cur.points.first(),pt)
                  activeStroke=cur.copy(points=nextPts)
                }
              },
              onDragEnd={
                activeStroke?.takeIf{it.points.isNotEmpty()}?.let{strokes=strokes+it}
                activeStroke=null
              },
              onDragCancel={activeStroke=null}
            )
          },
          contentAlignment=Alignment.Center
        ){
          Image(bitmap.asImageBitmap(),"Ảnh đang chú thích",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
          Canvas(Modifier.fillMaxSize()){
            val imgW=bitmap.width.toFloat();val imgH=bitmap.height.toFloat()
            val scale=min(size.width/imgW,size.height/imgH)
            val drawnW=imgW*scale;val drawnH=imgH*scale
            val left=(size.width-drawnW)/2f;val top=(size.height-drawnH)/2f
            fun px(p:NormalizedPoint)=Offset(left+p.x*drawnW,top+p.y*drawnH)
            val all=if(activeStroke!=null)strokes+activeStroke!! else strokes
            for(s in all){
              if(s.points.isEmpty())continue
              val c=Color(s.colorArgb)
              val sw=(min(drawnW,drawnH)*s.strokeRatio).coerceIn(3f,18f)
              val style=Stroke(width=sw,cap=StrokeCap.Round,join=StrokeJoin.Round)
              val a=px(s.points.first());val b=px(s.points.last())
              when(s.tool){
                AnnotationTool.FREEHAND->{
                  val path=androidx.compose.ui.graphics.Path().apply{
                    moveTo(a.x,a.y)
                    for(i in 1 until s.points.size){val p=px(s.points[i]);lineTo(p.x,p.y)}
                  }
                  drawPath(path,c,style=style)
                }
                AnnotationTool.RECT->{
                  val l=min(a.x,b.x);val t=min(a.y,b.y)
                  drawRect(c,topLeft=Offset(l,t),size=Size(kotlin.math.abs(b.x-a.x),kotlin.math.abs(b.y-a.y)),style=style)
                }
                AnnotationTool.CIRCLE->{
                  val l=min(a.x,b.x);val t=min(a.y,b.y)
                  drawOval(c,topLeft=Offset(l,t),size=Size(kotlin.math.abs(b.x-a.x),kotlin.math.abs(b.y-a.y)),style=style)
                }
                AnnotationTool.ARROW->{
                  drawLine(c,a,b,strokeWidth=sw,cap=StrokeCap.Round)
                  val angle=atan2((b.y-a.y).toDouble(),(b.x-a.x).toDouble())
                  val head=(sw*4.2f).coerceIn(14f,48f)
                  val a1=angle-Math.PI/6;val a2=angle+Math.PI/6
                  drawLine(c,b,Offset((b.x-head*cos(a1)).toFloat(),(b.y-head*sin(a1)).toFloat()),strokeWidth=sw,cap=StrokeCap.Round)
                  drawLine(c,b,Offset((b.x-head*cos(a2)).toFloat(),(b.y-head*sin(a2)).toFloat()),strokeWidth=sw,cap=StrokeCap.Round)
                }
              }
            }
          }
        }
        Column(Modifier.fillMaxWidth().background(Color(0xFF141414)).padding(horizontal=12.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
          Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
            MimiImageAnnotator.palette.forEach{argb->
              val active=selectedColor==argb
              Box(
                Modifier.size(if(active)28.dp else 22.dp)
                  .clip(CircleShape)
                  .background(Color(argb))
                  .border(if(active)2.5.dp else 1.dp,if(active)Color.White else Color.Gray,CircleShape)
                  .clickable{selectedColor=argb}
              )
            }
          }
          Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick={if(strokes.isNotEmpty())confirmDiscard=true else onDismiss()}){
              Icon(Icons.Default.Close,"Hủy",tint=Color.White)
            }
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
              val tools=listOf(
                AnnotationTool.FREEHAND to Icons.Default.Create,
                AnnotationTool.CIRCLE to Icons.Default.RadioButtonUnchecked,
                AnnotationTool.RECT to Icons.Default.CropSquare,
                AnnotationTool.ARROW to Icons.Default.NorthEast
              )
              tools.forEach{(t,icon)->
                Surface(
                  onClick={tool=t},
                  shape=RoundedCornerShape(10.dp),
                  color=if(tool==t)MaterialTheme.colorScheme.primary else Color(0xFF2A2A2A)
                ){
                  Icon(icon,t.label,Modifier.padding(8.dp).size(20.dp),tint=Color.White)
                }
              }
            }
            IconButton(enabled=!rendering,onClick={
              if(strokes.isEmpty()){onConfirm(bytes);return@IconButton}
              rendering=true
              scope.launch{
                val rendered=withContext(Dispatchers.Default){MimiImageAnnotator.render(bitmap,strokes)}
                rendering=false
                onConfirm(rendered)
              }
            }){
              if(rendering)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp,color=Color.White)
              else Icon(Icons.Default.Check,"Xong",tint=Color.White)
            }
          }
        }
      }
    }
  }

  if(confirmDiscard){
    AlertDialog(
      onDismissRequest={confirmDiscard=false},
      title={Text("Hủy bỏ thay đổi")},
      text={Text("Bạn có chắc muốn bỏ toàn bộ nét vẽ chú thích?")},
      confirmButton={TextButton(onClick={confirmDiscard=false;onDismiss()}){Text("Bỏ")}},
      dismissButton={TextButton(onClick={confirmDiscard=false}){Text("Hủy bỏ")}}
    )
  }
}
