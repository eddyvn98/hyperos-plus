package com.hyperosplus.app.ai

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Bounded OOXML plain-text extraction. No external relationships, formulas, macros or file writes. */
internal object OfficeReader {
  private const val ENTRY_LIMIT = 2_000_000
  private const val TOTAL_LIMIT = 16_000_000
  private const val OUTPUT_LIMIT = 24_000
  private const val WORD_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
  private const val SHEET_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"

  fun extract(bytes: ByteArray, excel: Boolean): String {
    require(bytes.size <= 8_000_000)
    val entries = linkedMapOf<String, ByteArray>()
    var count = 0
    var total = 0
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
      while (true) {
        val entry = zip.nextEntry ?: break
        require(++count <= 512)
        val data = DashScopeClient.readBounded(zip, ENTRY_LIMIT)
        total += data.size
        require(total <= TOTAL_LIMIT)
        val relevant = if (excel) entry.name == "xl/sharedStrings.xml" ||
          Regex("xl/worksheets/sheet[0-9]+\\.xml").matches(entry.name)
          else entry.name == "word/document.xml"
        if (relevant) {
          require(entry.name !in entries)
          entries[entry.name] = data
        }
        zip.closeEntry()
      }
    }
    return if (excel) spreadsheet(entries) else word(entries["word/document.xml"] ?: error("No document"))
  }

  private fun parse(bytes: ByteArray, event: (XmlPullParser, Int) -> Unit) {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    parser.setInput(ByteArrayInputStream(bytes), null)
    var events = 0
    while (true) {
      val type = parser.nextToken()
      require(++events <= 500_000 && parser.depth <= 80)
      if (type == XmlPullParser.END_DOCUMENT) break
      require(type != XmlPullParser.DOCDECL)
      event(parser, type)
    }
  }

  private fun StringBuilder.addBounded(value: String) {
    require(length + value.length <= OUTPUT_LIMIT) { "Document text too large" }
    append(value)
  }

  private fun word(bytes: ByteArray): String {
    val out = StringBuilder()
    var inText = false
    parse(bytes) { x, event ->
      if (event == XmlPullParser.START_TAG && x.namespace == WORD_NS) {
        when (x.name) {
          "t" -> inText = true
          "tab" -> out.addBounded("\t")
          "br" -> out.addBounded("\n")
        }
      } else if (event == XmlPullParser.END_TAG && x.namespace == WORD_NS) {
        when (x.name) {
          "t" -> inText = false
          "p", "tr" -> out.addBounded("\n")
          "tc" -> out.addBounded("\t")
        }
      } else if (inText && event in listOf(XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF)) {
        out.addBounded(x.text.orEmpty())
      }
    }
    return out.toString().trim().also { require(it.isNotBlank()) }
  }

  private fun spreadsheet(entries: Map<String, ByteArray>): String {
    val shared = mutableListOf<String>()
    entries["xl/sharedStrings.xml"]?.let { bytes ->
      val cell = StringBuilder()
      var inText = false
      parse(bytes) { x, event ->
        if (event == XmlPullParser.START_TAG && x.namespace == SHEET_NS) {
          if (x.name == "si") cell.clear()
          if (x.name == "t") inText = true
        } else if (event == XmlPullParser.END_TAG && x.namespace == SHEET_NS) {
          if (x.name == "t") inText = false
          if (x.name == "si") { require(shared.size < 10_000); shared.add(cell.toString()) }
        } else if (inText && event in listOf(XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF)) {
          cell.addBounded(x.text.orEmpty())
        }
      }
    }
    val sheets = entries.filterKeys { it.startsWith("xl/worksheets/") }.toSortedMap()
    require(sheets.isNotEmpty() && sheets.size <= 20)
    val out = StringBuilder()
    sheets.forEach { (name, bytes) ->
      out.addBounded("\n[${name.substringAfterLast('/').substringBefore('.')} — cached values]\n")
      var reference = ""
      var type = ""
      var reading = false
      val value = StringBuilder()
      parse(bytes) { x, event ->
        if (event == XmlPullParser.START_TAG && x.namespace == SHEET_NS) {
          when (x.name) {
            "c" -> { reference = x.getAttributeValue(null, "r").orEmpty(); type = x.getAttributeValue(null, "t").orEmpty(); value.clear() }
            "v", "t" -> reading = true
          }
        } else if (event == XmlPullParser.END_TAG && x.namespace == SHEET_NS) {
          when (x.name) {
            "v", "t" -> reading = false
            "c" -> {
              val raw = value.toString()
              val display = if (type == "s") raw.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty() else raw
              if (display.isNotBlank()) out.addBounded("${reference.take(20)}: $display\t")
            }
            "row" -> out.addBounded("\n")
          }
        } else if (reading && event in listOf(XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF)) {
          value.addBounded(x.text.orEmpty())
        }
      }
    }
    return out.toString().trim()
  }
}
