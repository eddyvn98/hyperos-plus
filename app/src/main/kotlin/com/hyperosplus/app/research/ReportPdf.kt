package com.hyperosplus.app.research

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Text PDF with Unicode Android fonts and paginated wrapping; no WebView or remote resources. */
internal object ReportPdf {
  suspend fun write(context: Context, uri: Uri, title: String, text: String, sources: List<ResearchSource>) =
    withContext(Dispatchers.IO) {
      require(uri.scheme == "content" && title.length <= 200 && text.length <= 30000 && sources.size <= 30)
      val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f; color = Color.rgb(36, 35, 33); typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
      val header = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = Color.rgb(145, 66, 32); typeface = Typeface.DEFAULT_BOLD }
      val footer = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f; color = Color.DKGRAY }
      val combined = title + "\n\n" + text + "\n\nNGUỒN TÌM KIẾM\n" + sources.mapIndexed { i, s ->
        "${i+1}. ${s.title}\n${s.url}"
      }.joinToString("\n\n")
      val layout = StaticLayout.Builder.obtain(combined, 0, combined.length, body, 507)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).setIncludePad(false).build()
      val pdf = PdfDocument()
      try {
        var line = 0; var number = 1
        while (line < layout.lineCount) {
          require(number <= 60)
          val top = layout.getLineTop(line)
          var end = line + 1
          while (end < layout.lineCount && layout.getLineBottom(end) - top <= 730) end++
          val bottom = layout.getLineBottom(end - 1)
          val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create())
          val canvas: Canvas = page.canvas
          canvas.drawText("HYPEROS AI  /  RESEARCH", 44f, 34f, header)
          canvas.save(); canvas.clipRect(44f, 52f, 551f, 52f + bottom - top)
          canvas.translate(44f, 52f - top); layout.draw(canvas); canvas.restore()
          canvas.drawText("Trang $number · Nguồn cần được đối chiếu", 44f, 812f, footer)
          pdf.finishPage(page)
          line = end; number++
        }
        context.contentResolver.openOutputStream(uri, "w")?.use { pdf.writeTo(it) } ?: error("Cannot write PDF")
      } finally { pdf.close() }
    }
}
