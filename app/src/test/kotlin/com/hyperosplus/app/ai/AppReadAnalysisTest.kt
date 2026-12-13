package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
class AppReadAnalysisTest{
 @Test fun groupsPreserveAllApprovedSnapshots(){
   val inputs=List(10){i->"App "+i+"\n"+"x".repeat(3500)}
   val groups=AppReadAnalysis.groups(inputs,"Tóm tắt")
   assertTrue(groups.size>1)
   assertEquals(inputs.joinToString("\n\n"),groups.joinToString("\n\n"))
   assertTrue(groups.all{it.length<AiPolicy.MAX_TEXT})
 }
 @Test fun oversizedSnapshotRetainsTailAndUnicode(){
   val query="Tóm tắt"
   val raw="🙂".repeat(15000)+"TAIL"
   val batches=AppReadAnalysis.groups(listOf(raw),query)
   assertTrue(batches.size>1)
   assertEquals(raw,batches.joinToString(""))
   assertTrue(batches.all{it.length+query.length+256<=AiPolicy.MAX_TEXT})
   assertTrue(batches.none{Character.isHighSurrogate(it.last())})
 }
 @Test fun manyNotesReduceToOneBoundedBatch(){
   val query="Tổng hợp"
   var batches=AppReadAnalysis.groups(List(150){"x".repeat(20000)},query)
   var rounds=0
   while(batches.size>1){
     val notes=batches.mapIndexed{index,_->"Phần "+index+":\n"+"y".repeat(AppReadAnalysis.noteLimit(query))}
     val next=AppReadAnalysis.groups(notes,query)
     assertTrue(next.size<batches.size)
     batches=next
     rounds++
     assertTrue(rounds<10)
   }
   assertTrue(rounds>1)
   assertTrue(batches.single().length+query.length+256<=AiPolicy.MAX_TEXT)
 }
 @Test fun longModelNoteHasExplicitShorteningMarker(){
   val query="Tóm tắt"
   val note=AppReadAnalysis.boundedNote("nội dung ".repeat(5000),query)
   assertTrue(note.length<=AppReadAnalysis.noteLimit(query))
   assertTrue(note.contains("ghi chú tổng hợp đã rút gọn"))
 }
}
