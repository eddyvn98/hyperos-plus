package com.hyperosplus.app.agent
import org.junit.Assert.*
import org.junit.Test
class ReadScopeTest{
 @Test fun multiPageIsOptIn(){
   assertEquals(1,AppReadPolicy.pages("đọc hộp thư Gmail"))
   assertEquals(6,AppReadPolicy.pages("đọc và cuộn hộp thư Gmail"))
   assertEquals(6,AppReadPolicy.pages("scroll multiple screens"))
 }
}
