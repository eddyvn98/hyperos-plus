package com.hyperosplus.app.ai

import org.json.JSONObject
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Minimal local OOXML packages. No macros, external links, or executable formulas. */
internal object OfficeArtifacts {
 private val header="<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
 private val rel="http://schemas.openxmlformats.org/package/2006/relationships"
 private val office="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
 private fun esc(s:String)=buildString{for(c in s)when(c){
   '&'->append("&amp;");'<'->append("&lt;");'>'->append("&gt;");'"'->append("&quot;");'\''->append("&apos;")
   else->if(c=='\t'||c=='\n'||c=='\r'||(c.code>=32&&c.code!=0xfffe&&c.code!=0xffff))append(c)
 }}
 private fun pack(out:OutputStream,entries:Map<String,String>){ZipOutputStream(out).use{zip->entries.forEach{(name,text)->zip.putNextEntry(ZipEntry(name));zip.write((header+text).toByteArray(Charsets.UTF_8));zip.closeEntry()}}}
 private fun content(part:String,mime:String,extra:String="")="<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/$part\" ContentType=\"$mime\"/>$extra</Types>"
 private fun root(part:String)="<Relationships xmlns=\"$rel\"><Relationship Id=\"rId1\" Type=\"$office/officeDocument\" Target=\"$part\"/></Relationships>"
 fun word(text:String,out:OutputStream){
   val ns="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
   val body=text.lineSequence().joinToString(""){line->
     val level=line.takeWhile{it=='#'}.length
     val heading=level in 1..3&&line.getOrNull(level)==' '
     val clean=if(heading)line.drop(level+1)else line
     val size=if(level==1)36 else 28
     val props=if(heading)"<w:rPr><w:b/><w:color w:val=\"B85616\"/><w:sz w:val=\"$size\"/></w:rPr>" else "<w:rPr><w:sz w:val=\"22\"/></w:rPr>"
     "<w:p><w:pPr><w:spacing w:after=\"120\"/></w:pPr><w:r>$props<w:t xml:space=\"preserve\">"+esc(clean)+"</w:t></w:r></w:p>"
   }
   pack(out,linkedMapOf("[Content_Types].xml" to content("word/document.xml","application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"),"_rels/.rels" to root("word/document.xml"),"word/document.xml" to "<w:document xmlns:w=\"$ns\"><w:body>$body<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"850\" w:right=\"850\" w:bottom=\"850\" w:left=\"850\"/></w:sectPr></w:body></w:document>"))
 }
 internal fun col(n:Int):String{require(n>=0);var k=n+1;var out="";while(k>0){k--;out=('A'.code+k%26).toChar()+out;k/=26};return out}
 fun sheet(raw:String,out:OutputStream){
   val o=JSONObject(raw.trim().removePrefix("\u0060\u0060\u0060json").removePrefix("\u0060\u0060\u0060").removeSuffix("\u0060\u0060\u0060").trim())
   val headers=o.getJSONArray("headers");val rows=o.getJSONArray("rows")
   require(headers.length() in 1..100&&rows.length()<=5000)
   val ns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
   fun cell(index:Int,row:Int,value:Any?,head:Boolean):String{
     val ref=col(index)+row;val style=if(head)" s=\"1\"" else ""
     val plain=if(value==null||value==JSONObject.NULL)"" else value.toString().take(32767)
     return when{
       value is Number&&value.toDouble().isFinite()&&!head->"<c r=\"$ref\"><v>$value</v></c>"
       value is Boolean&&!head->"<c r=\"$ref\" t=\"b\"><v>"+(if(value)1 else 0)+"</v></c>"
       else->"<c r=\"$ref\"$style t=\"inlineStr\"><is><t xml:space=\"preserve\">"+esc(plain)+"</t></is></c>"
     }
   }
   val data=buildString{
     append("<row r=\"1\">");for(i in 0 until headers.length())append(cell(i,1,headers.getString(i),true));append("</row>")
     for(i in 0 until rows.length()){
       val r=rows.getJSONArray(i);require(r.length()==headers.length());append("<row r=\""+(i+2)+"\">")
       for(j in 0 until r.length()){val v=r.opt(j);require(v==JSONObject.NULL||v is String||v is Number||v is Boolean);append(cell(j,i+2,v,false))};append("</row>")
     }
   }
   val styles="<styleSheet xmlns=\"$ns\"><fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><color rgb=\"FFFFFFFF\"/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFB85616\"/><bgColor indexed=\"64\"/></patternFill></fill></fills><borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/></cellXfs></styleSheet>"
   val extra="<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
   val count=headers.length()
   pack(out,linkedMapOf("[Content_Types].xml" to content("xl/workbook.xml","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml",extra),"_rels/.rels" to root("xl/workbook.xml"),"xl/workbook.xml" to "<workbook xmlns=\"$ns\" xmlns:r=\"$office\"><sheets><sheet name=\"Data\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>","xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"$rel\"><Relationship Id=\"rId1\" Type=\"$office/worksheet\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Type=\"$office/styles\" Target=\"styles.xml\"/></Relationships>","xl/styles.xml" to styles,"xl/worksheets/sheet1.xml" to "<worksheet xmlns=\"$ns\"><sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews><cols><col min=\"1\" max=\"$count\" width=\"22\" customWidth=\"1\"/></cols><sheetData>$data</sheetData></worksheet>"))
 }
}
