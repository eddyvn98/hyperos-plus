package com.hyperosplus.app.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

internal object ArtifactLibrary{
  fun list(ctx:Context,limit:Int=500):List<LocalArtifact>{
    val dir=File(ctx.noBackupFilesDir,"creative_outputs")
    return dir.listFiles().orEmpty().asSequence().filter{it.isFile&&it.length()>0}
      .sortedByDescending{it.lastModified()}.mapNotNull{f->
        val kind=CreativeKind.entries.firstOrNull{it.extension==f.extension}?:return@mapNotNull null
        val id=f.nameWithoutExtension
        if(runCatching{UUID.fromString(id).toString()==id}.getOrDefault(false))LocalArtifact(id,kind) else null
      }.take(limit.coerceAtLeast(1)).toList()
  }
  fun previewText(ctx:Context,artifact:LocalArtifact):String{
    require(artifact.kind in setOf(CreativeKind.WORD,CreativeKind.EXCEL))
    val file=CreativeArtifacts.file(ctx,artifact)
    val bytes=file.inputStream().use{DashScopeClient.readBounded(it,8_000_000)}
    return OfficeReader.extract(bytes,artifact.kind==CreativeKind.EXCEL)
  }
  /** Never overwrite the original. A new file is committed only after generation succeeds. */
  fun editWordCopy(ctx:Context,source:LocalArtifact,text:String):LocalArtifact{
    require(source.kind==CreativeKind.WORD&&CreativeArtifacts.file(ctx,source).isFile)
    require(text.isNotBlank()&&text.length<=24_000&&'\u0000' !in text)
    val new=LocalArtifact(UUID.randomUUID().toString(),CreativeKind.WORD)
    val file=CreativeArtifacts.file(ctx,new);val tmp=File(file.parentFile,file.name+".partial")
    try{tmp.outputStream().use{OfficeArtifacts.word(text,it)};check(tmp.length()>0&&tmp.renameTo(file));return new}
    finally{tmp.delete()}
  }
}
private data class PdfFrame(val bitmap:Bitmap,val pages:Int)
@Composable internal fun LocalPdfPreview(file:File){
  var page by remember(file){mutableStateOf(0)}
  var error by remember(file,page){mutableStateOf(false)}
  val frame by produceState<PdfFrame?>(null,file,page){
    value=null
    try{
      value=withContext(Dispatchers.IO){
        ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use{fd->
          // PdfRenderer owns its descriptor. Duplicate so the outer use remains well-defined.
          val owned=ParcelFileDescriptor.dup(fd.fileDescriptor)
          val renderer=try{PdfRenderer(owned)}catch(e:Exception){owned.close();throw e}
          renderer.use{pdf->
            require(pdf.pageCount in 1..10000&&page in 0 until pdf.pageCount)
            pdf.openPage(page).use{p->
              val scale=minOf(2.0,1400.0/maxOf(p.width,p.height))
              val bitmap=Bitmap.createBitmap((p.width*scale).toInt().coerceAtLeast(1),(p.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
              try{bitmap.eraseColor(android.graphics.Color.WHITE);p.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);PdfFrame(bitmap,pdf.pageCount)}
              catch(e:Exception){bitmap.recycle();throw e}
            }
          }
        }
      }
    }catch(e:CancellationException){throw e}catch(_:Exception){error=true}
  }
  val current=frame
  if(error)Text("Không xem trước được PDF. Có thể xuất tệp để mở ngoài.",color=MaterialTheme.colorScheme.error)
  else if(current==null)LinearProgressIndicator(Modifier.fillMaxWidth())
  else{
    Image(current.bitmap.asImageBitmap(),"PDF trang "+(page+1),Modifier.fillMaxWidth().heightIn(max=480.dp),contentScale=ContentScale.Fit)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
      TextButton(enabled=page>0,onClick={page--}){Text("Trước")}
      Text((page+1).toString()+" / "+current.pages)
      TextButton(enabled=page<current.pages-1,onClick={page++}){Text("Tiếp")}
    }
  }
}
@Composable internal fun ArtifactWorkspace(){
  val ctx=LocalContext.current
  val scope=rememberCoroutineScope()
  var revision by remember{mutableIntStateOf(0)}
  var filter by remember{mutableStateOf("Tất cả")}
  var selected by remember{mutableStateOf<LocalArtifact?>(null)}
  var notice by remember{mutableStateOf("")}
  var loading by remember{mutableStateOf(true)}
  var artifacts by remember{mutableStateOf(emptyList<LocalArtifact>())}
  LaunchedEffect(revision){
    loading=true
    try{artifacts=withContext(Dispatchers.IO){ArtifactLibrary.list(ctx)}}catch(e:CancellationException){throw e}catch(_:Exception){notice="Không đọc được danh sách tệp."}
    finally{loading=false}
  }
  Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
    Text("Tệp được tạo trên máy",style=MaterialTheme.typography.titleLarge)
    Text("Ảnh, video, PDF và tài liệu. Không tự tải từ liên kết bên ngoài.",style=MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
      var open by remember{mutableStateOf(false)}
      Box{
        OutlinedButton(onClick={open=true}){Text(filter+" ⌄")}
        DropdownMenu(expanded=open,onDismissRequest={open=false}){
          (listOf("Tất cả")+CreativeKind.entries.map{it.label}).forEach{label->DropdownMenuItem(text={Text(label)},onClick={filter=label;open=false;selected=null})}
        }
      }
      TextButton(onClick={revision++}){Text("Làm mới")}
    }
    if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
    val item=selected
    if(item!=null){
      TextButton(onClick={selected=null}){Text("‹ Danh sách tệp")}
      Text(item.kind.label+" · "+item.id.take(8),style=MaterialTheme.typography.titleMedium)
      key(item){
        ArtifactPreview(item)
        if(item.kind.document&&item.kind!=CreativeKind.PDF)OfficeTextWorkspace(item){copy->
          selected=copy;revision++;notice="Đã tạo bản sao chỉnh sửa; tệp gốc giữ nguyên."
        }
      }
    }else{
      val visible=artifacts.filter{filter=="Tất cả"||it.kind.label==filter}
      if(!loading&&visible.isEmpty())Text("Chưa có tệp phù hợp.")
      visible.take(100).forEach{artifact->
        val file=CreativeArtifacts.file(ctx,artifact)
        OutlinedButton(onClick={selected=artifact},modifier=Modifier.fillMaxWidth()){
          Column(Modifier.weight(1f)){
            Text(artifact.kind.label+" · "+artifact.id.take(8)+"."+artifact.kind.extension)
            Text((file.length()/1024).coerceAtLeast(1).toString()+" KB",style=MaterialTheme.typography.labelSmall)
          };Text(" ›")
        }
      }
      if(visible.size>100)Text("Đang hiển thị 100 tệp gần nhất trong loại đã chọn.",style=MaterialTheme.typography.labelSmall)
    }
    if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
  }
}
@Composable private fun OfficeTextWorkspace(artifact:LocalArtifact,onCopy:(LocalArtifact)->Unit){
  val ctx=LocalContext.current
  val scope=rememberCoroutineScope()
  var content by remember(artifact){mutableStateOf<String?>(null)}
  var error by remember(artifact){mutableStateOf("")}
  var editing by remember(artifact){mutableStateOf(false)}
  var draft by remember(artifact){mutableStateOf("")}
  var saving by remember(artifact){mutableStateOf(false)}
  LaunchedEffect(artifact){
    try{content=withContext(Dispatchers.IO){ArtifactLibrary.previewText(ctx,artifact)}}
    catch(e:CancellationException){throw e}catch(_:Exception){error="Không đọc được nội dung xem trước, hoặc tệp vượt giới hạn."}
  }
  if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
  val text=content
  if(text==null){if(error.isBlank())LinearProgressIndicator(Modifier.fillMaxWidth());return}
  Text(if(artifact.kind==CreativeKind.EXCEL)"Giá trị ô (xem trước dạng văn bản)" else "Nội dung văn bản",style=MaterialTheme.typography.titleMedium)
  if(editing){
    Text("Tạo bản sao Word từ văn bản; định dạng nâng cao không được giữ.",style=MaterialTheme.typography.bodySmall)
    OutlinedTextField(draft,{draft=it.take(24_000)},enabled=!saving,modifier=Modifier.fillMaxWidth().heightIn(min=220.dp,max=440.dp))
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
      TextButton(enabled=!saving,onClick={editing=false}){Text("Hủy")}
      Button(enabled=!saving&&draft.isNotBlank(),onClick={
        val copyText=draft;saving=true
        scope.launch{
          try{val new=withContext(Dispatchers.IO){ArtifactLibrary.editWordCopy(ctx,artifact,copyText)};editing=false;onCopy(new)}
          catch(e:CancellationException){throw e}catch(_:Exception){error="Chưa tạo được bản sao."}
          finally{saving=false}
        }
      }){Text(if(saving)"Đang lưu…" else "Lưu bản sao")}
    }
  }else{
    Text(text.take(24_000),Modifier.fillMaxWidth().heightIn(max=420.dp).verticalScroll(rememberScrollState()),style=MaterialTheme.typography.bodyMedium)
    if(artifact.kind==CreativeKind.WORD)OutlinedButton(onClick={draft=text;editing=true}){Text("Chỉnh sửa văn bản")}
  }
}
