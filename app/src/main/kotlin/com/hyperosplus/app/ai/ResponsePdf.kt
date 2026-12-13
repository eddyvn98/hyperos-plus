package com.hyperosplus.app.ai

import android.graphics.Paint
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream

/** Local, paginated text PDF export; visual chart values and flows are preserved as text. */
internal object ResponsePdf {
 fun write(text:String,out:OutputStream){
   val pdf=PdfDocument()
   val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(32,36,43);textSize=11f;typeface=Typeface.create("sans-serif",Typeface.NORMAL)}
   val head=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(68,77,90);textSize=10f}
   val layout=StaticLayout.Builder.obtain(text,0,text.length,paint,507).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(3f,1f).build()
   try{
     var line=0;var number=1
     while(line<layout.lineCount){
       val top=layout.getLineTop(line)
       var end=line+1
       while(end<layout.lineCount&&layout.getLineBottom(end)-top<=744)end++
       val page=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,number).create())
       val canvas=page.canvas;canvas.drawColor(Color.WHITE);canvas.drawText("HyperOS AI",44f,32f,head)
       canvas.save();canvas.translate(44f,49f);canvas.clipRect(0f,0f,507f,(layout.getLineBottom(end-1)-top).toFloat());canvas.translate(0f,-top.toFloat());layout.draw(canvas);canvas.restore()
       canvas.drawText(number.toString(),530f,813f,head);pdf.finishPage(page)
       line=end;number++
     }
     pdf.writeTo(out)
   }finally{pdf.close()}
 }
}
