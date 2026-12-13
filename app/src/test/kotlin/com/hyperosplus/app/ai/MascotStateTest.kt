package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test

class MascotStateTest {
  @Test fun allAssetNamesUnique(){assertEquals(17,MascotState.entries.map{it.asset}.toSet().size)}
  @Test fun mediaAndWebEvents(){
    assertEquals(MascotState.SEARCH,MascotState.webProgress("Đang tìm kiếm trên web…"))
    assertEquals(MascotState.READ,MascotState.webProgress("Đang đọc trang web…"))
    assertEquals(MascotState.VERIFY,MascotState.media("running","Đang đối chiếu nguồn web công khai…"))
    assertEquals(MascotState.ERROR,MascotState.media("failed",""))
  }
  @Test fun singleCurrentSlot(){
    assertEquals(MascotState.WORK,MascotState.visible(MascotState.WRITE,true,true,true,true,""))
    assertEquals(MascotState.WRITE,MascotState.visible(MascotState.WRITE,true,true,false,true,""))
    assertEquals(MascotState.WAIT,MascotState.visible(MascotState.IDLE,false,true,false,true,""))
    assertEquals(MascotState.READ,MascotState.visible(MascotState.IDLE,false,false,false,true,"Phân tích hình 2/6"))
  }
}
