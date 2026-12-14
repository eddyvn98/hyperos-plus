package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class MimiImageAnnotatorTest{
  @Test fun normalizesTouchCoordinatesWithinLetterboxedImage(){
    // Box 1000x1000, image 1000x500 -> drawn at y=[250..750], x=[0..1000]
    val center=MimiImageAnnotator.normalize(500f,500f,1000f,1000f,1000f,500f)
    assertNotNull(center)
    assertEquals(0.5f,center!!.x,0.001f)
    assertEquals(0.5f,center.y,0.001f)

    // Above the image clamps to y=0
    val topOut=MimiImageAnnotator.normalize(200f,100f,1000f,1000f,1000f,500f)
    assertNotNull(topOut)
    assertEquals(0.2f,topOut!!.x,0.001f)
    assertEquals(0f,topOut.y,0.001f)
  }

  @Test fun rejectsZeroDimensions(){
    assertNull(MimiImageAnnotator.normalize(10f,10f,0f,100f,100f,100f))
    assertNull(MimiImageAnnotator.normalize(10f,10f,100f,100f,0f,100f))
  }

  @Test fun paletteContainsDistinctColors(){
    assertTrue(MimiImageAnnotator.palette.size>=6)
    assertEquals(MimiImageAnnotator.palette.size,MimiImageAnnotator.palette.distinct().size)
  }

  @Test fun computesPowerOfTwoSampleSizeForLargeBitmaps(){
    assertEquals(1,MimiImageAnnotator.sampleSize(1280,720,2048))
    assertEquals(2,MimiImageAnnotator.sampleSize(4000,3000,2048))
    assertEquals(4,MimiImageAnnotator.sampleSize(8000,6000,2048))
    assertEquals(1,MimiImageAnnotator.sampleSize(0,0,2048))
  }
}
