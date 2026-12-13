package com.hyperosplus.app.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object AttachmentReader {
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
