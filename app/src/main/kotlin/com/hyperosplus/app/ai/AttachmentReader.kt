package com.hyperosplus.app.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive

internal data class LocalDocument(val title: String, val body: String)

internal object AttachmentReader {
  suspend fun documents(context: Context, uris: List<Uri>): List<LocalDocument> = withContext(Dispatchers.IO) {
    val result = mutableListOf<LocalDocument>()
    for ((index, uri) in uris.distinct().take(8).withIndex()) {
      kotlinx.coroutines.currentCoroutineContext().ensureActive()
      val body = documentText(context, uri)
      val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
        null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
      }.orEmpty().filterNot(Char::isISOControl).take(100).ifBlank { "Tài liệu ${index + 1}" }
      result.add(LocalDocument(name, body))
    }
    result
  }
  /** Preserve a bounded original only when its type is understood; never execute its contents. */
  suspend fun original(context:Context,uri:Uri):MimiMedia?=withContext(Dispatchers.IO){
    try{
      if(uri.scheme!="content")return@withContext null
      val raw=context.contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{c->if(c.moveToFirst())c.getString(0)else null}.orEmpty()
      val name=raw.filterNot(Char::isISOControl).replace('/','_').replace('\\','_').take(160).ifBlank{"Tài liệu.txt"}
      val mime=context.contentResolver.getType(uri).orEmpty()
      val type=when{
        mime=="application/pdf"||name.endsWith(".pdf",true)->"application/pdf"
        mime==documentTypes[1]||name.endsWith(".docx",true)->documentTypes[1]
        mime==documentTypes[2]||name.endsWith(".xlsx",true)->documentTypes[2]
        mime.startsWith("text/")->"text/plain"
        else->return@withContext null
      }
      val bytes=context.contentResolver.openInputStream(uri)?.use{DashScopeClient.readBounded(it,MimiMessagePolicy.ORIGINAL_MAX)}?:return@withContext null
      if(bytes.isEmpty())null else MimiMedia("file",name,type,bytes)
    }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){null}
  }
  suspend fun image(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
    require(uri.scheme == "content")
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
      val max = maxOf(info.size.width, info.size.height)
      require(max > 0)
      val scale = minOf(1.0, 1800.0 / max)
      decoder.setTargetSize(maxOf(1, (info.size.width * scale).toInt()), maxOf(1, (info.size.height * scale).toInt()))
      decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    try {
      val out = ByteArrayOutputStream()
      check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out))
      out.toByteArray().also { require(it.size <= AiPolicy.MAX_IMAGE_BYTES) }
    } finally { bitmap.recycle() }
  }

  val documentTypes = arrayOf("text/*", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")

  suspend fun documentText(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    require(uri.scheme == "content")
    val mime = context.contentResolver.getType(uri)
    val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
      null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty().lowercase()
    val excel = mime == documentTypes[2] || name.endsWith(".xlsx")
    val word = mime == documentTypes[1] || name.endsWith(".docx")
    if (!excel && !word) text(context, uri) else {
      val bytes = context.contentResolver.openInputStream(uri)?.use {
        DashScopeClient.readBounded(it, 8_000_000)
      } ?: throw AiFailure("Không mở được tài liệu.")
      OfficeReader.extract(bytes, excel)
    }
  }

  suspend fun text(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    require(uri.scheme == "content")
    val bytes = context.contentResolver.openInputStream(uri)?.use {
      DashScopeClient.readBounded(it, 96_000)
    } ?: throw AiFailure("Không mở được tài liệu.")
    val decoded = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    require(decoded.length <= AiPolicy.MAX_TEXT && '\u0000' !in decoded)
    decoded
  }
}
