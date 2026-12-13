package com.hyperosplus.app.ai

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoRecoveryTest {
 @Test fun persistsTaskAndUnknownSubmissionSeparately(){
   val instrumentation=InstrumentationRegistry.getInstrumentation()
   val context=IsolatedTestContext(instrumentation.targetContext)
   val id=UUID.randomUUID().toString()
   val job=VideoJob(id,"test-owner","tạo video","https://dashscope-intl.aliyuncs.com",0)
   try{
     VideoRecovery.save(context,job)
     assertFalse(VideoRecovery.list(context).first{it.id==id}.canQuery)
     val sent=job.copy(task=UUID.randomUUID().toString())
     VideoRecovery.save(context,sent)
     assertEquals(sent,VideoRecovery.list(context).first{it.id==id})
     assertTrue(sent.canQuery)
     VideoRecovery.save(context,sent.copy(terminal="FAILED"))
     assertFalse(VideoRecovery.list(context).first{it.id==id}.canQuery)
   }finally{VideoRecovery.forget(context,id);context.clean()}
   assertFalse(VideoRecovery.list(context).any{it.id==id})
 }
}
