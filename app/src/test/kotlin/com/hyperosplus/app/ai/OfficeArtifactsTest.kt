package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
class OfficeArtifactsTest{
 private fun read(out:ByteArrayOutputStream):Map<String,String> = ZipInputStream(ByteArrayInputStream(out.toByteArray())).use{z->buildMap{while(true){val e=z.nextEntry?:break;put(e.name,z.readBytes().toString(Charsets.UTF_8))}}}
 @Test fun wordPackageAndEscape(){val out=ByteArrayOutputStream();OfficeArtifacts.word("# Tiêu đề\nA & B < C",out);val p=read(out);assertTrue(p.getValue("word/document.xml").contains("A &amp; B &lt; C"));assertTrue(p.containsKey("[Content_Types].xml"))}
 @Test fun excelNumbersAndInertFormula(){val out=ByteArrayOutputStream();OfficeArtifacts.sheet("""{"headers":["Tên","Giá"],"rows":[["=1+1",20]]}""",out);val xml=read(out).getValue("xl/worksheets/sheet1.xml");assertTrue(xml.contains("=1+1"));assertFalse(xml.contains("<f>"));assertTrue(xml.contains("<v>20</v>"));assertEquals("AA",OfficeArtifacts.col(26))}
}
