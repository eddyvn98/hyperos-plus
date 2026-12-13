package com.hyperosplus.app.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream

internal data class PdfPage(val jpeg: ByteArray, val page: Int, val total: Int)

/** Android 13 framework renderer; one page at a time, no PDF text/OCR or cloud upload. */
internal object PdfPageReader {
  suspend fun render(context: Context, uri: Uri, requested: Int): PdfPage = withContext(Dispatchers.IO) {
    require(uri.scheme == "content" && requested >= 1)
    val temp = java.io.File.createTempFile("ai_pdf_", ".pdf", context.cacheDir)
    try {
      context.contentResolver.openInputStream(uri)?.use { input ->
        temp.outputStream().use { output ->
          val buffer = ByteArray(8192)
          var total = 0
          while (true) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            require(total <= 20_000_000)
            output.write(buffer, 0, n)
          }
        }
      } ?: error("Cannot open PDF")
      val descriptor = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
      val renderer = try { PdfRenderer(descriptor) } catch (e: Exception) { descriptor.close(); throw e }
      renderer.use { pdf ->
        require(pdf.pageCount > 0 && requested <= pdf.pageCount)
        pdf.openPage(requested - 1).use { page ->
          val factor = minOf(2.0, 1800.0 / maxOf(page.width, page.height))
          val bitmap = Bitmap.createBitmap(maxOf(1, (page.width * factor).toInt()),
            maxOf(1, (page.height * factor).toInt()), Bitmap.Config.ARGB_8888)
          try {
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val out = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out))
            val bytes = out.toByteArray()
            require(bytes.size <= AiPolicy.MAX_IMAGE_BYTES)
            PdfPage(bytes, requested, pdf.pageCount)
          } finally { bitmap.recycle() }
        }
      }
    } finally { temp.delete() }
  }
}
