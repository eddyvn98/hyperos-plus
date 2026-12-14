package com.hyperosplus.app.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hyperosplus.app.memory.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EncryptedMemoryStoreTest{
  private val context=IsolatedTestContext(InstrumentationRegistry.getInstrumentation().targetContext)
  @Before @After fun clean(){context.clean()}
  // Reversible test-only envelope exercises transactional row migration, not production crypto.
  private fun store()=EncryptedMemoryStore(context,{_,bytes->bytes.reversedArray()},{_,bytes->bytes.reversedArray()})
  @Test fun migrationAndGrowthHaveNoCountEviction(){
    val old=MemoryState(enabled=true,automatic=true,revision=1,entries=listOf(
      MemoryEntry(kind=MemoryKind.PERSONAL,topic="Preference",text="Example",evidence="",source="manual",updatedAt=1,manual=true)))
    var migrated=0
    store().use{db->
      val initial=db.read({old},{migrated++})
      assertEquals(old,initial)
      val more=List(600){i->MemoryEntry(kind=MemoryKind.TASK,topic="Task "+i,text="Result "+i,evidence="",source="chat:test",updatedAt=i.toLong()+2)}
      val next=initial.copy(entries=MemoryPolicy.merge(initial.entries,more))
      db.write(initial,next)
    }
    store().use{db->
      val restored=db.read({error("must not import again")},{})
      assertEquals(601,restored.entries.size)
      assertEquals(1,migrated)
      assertTrue(restored.entries.any{it.manual})
      val cleared=restored.copy(entries=emptyList(),revision=2)
      db.write(restored,cleared)
      assertTrue(db.read({error("no migration")},{}).entries.isEmpty())
    }
  }
}
