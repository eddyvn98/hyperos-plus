package com.hyperosplus.app.ai

import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Separate scheduler DB, atomic claim before network, no migration of conversation DB. */
internal class ProactiveStore(ctx:Context):AutoCloseable{
  private val helper=object:SQLiteOpenHelper(ctx.applicationContext,"mimi_proactive.db",null,1){
    override fun onCreate(db:SQLiteDatabase){db.execSQL("CREATE TABLE rules(id TEXT PRIMARY KEY,payload TEXT NOT NULL)")}
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){error("Unsupported scheduler migration")}
  }
  companion object{private val lock=Any()}
  private fun read(db:SQLiteDatabase):List<ProactiveRule> = db.rawQuery("SELECT payload FROM rules",null).use{c->
    buildList{while(c.moveToNext())add(ProactivePolicy.decode(c.getString(0)))}
  }
  private fun put(db:SQLiteDatabase,r:ProactiveRule){
    check(db.insertWithOnConflict("rules",null,ContentValues().apply{put("id",r.id);put("payload",ProactivePolicy.encode(r))},SQLiteDatabase.CONFLICT_REPLACE)!=-1L)
  }
  private fun <T> tx(block:(SQLiteDatabase)->T):T=synchronized(lock){
    val db=helper.writableDatabase;db.beginTransaction()
    try{val result=block(db);db.setTransactionSuccessful();result}finally{db.endTransaction()}
  }
  fun list()=synchronized(lock){read(helper.readableDatabase).sortedBy{it.nextAt}}
  fun add(r:ProactiveRule)=tx{db->
    val all=read(db);require(all.size<ProactivePolicy.MAX_RULES&&all.none{it.id==r.id})
    require(r.attempts==0&&r.phase==ProactivePhase.SCHEDULED);put(db,r)
  }
  fun claim(now:Long):ProactiveRule?=tx{db->
    val rules=read(db).map{r->ProactivePolicy.stale(r,now).also{if(it!=r)put(db,it)}}
    // One active scheduled operation at a time, even if periodic and immediate workers overlap.
    if(rules.any{it.phase==ProactivePhase.RUNNING})return@tx null
    val candidate=rules.filter{it.phase==ProactivePhase.SCHEDULED&&it.nextAt<=now&&it.attempts<it.maxRuns}.minByOrNull{it.nextAt}
      ?:return@tx null
    ProactivePolicy.claim(candidate,now)?.also{put(db,it)}
  }
  fun current(id:String,runId:String):Boolean=synchronized(lock){
    read(helper.readableDatabase).any{it.id==id&&it.phase==ProactivePhase.RUNNING&&it.runId==runId}
  }
  fun finish(id:String,runId:String,now:Long,outcome:ProactiveOutcome?,failure:String=""):Boolean=tx{db->
    val r=read(db).firstOrNull{it.id==id}?:return@tx false
    val next=ProactivePolicy.finish(r,runId,now,outcome,failure)?:return@tx false
    put(db,next);true
  }
  fun change(id:String,action:String,now:Long):Boolean=tx{db->
    val r=read(db).firstOrNull{it.id==id}?:return@tx false
    val next=when(action){
      "pause"->ProactivePolicy.pause(r,now)
      "resume"->ProactivePolicy.resume(r,now)?:return@tx false
      "now"->if(r.phase==ProactivePhase.SCHEDULED&&r.attempts<r.maxRuns)r.copy(nextAt=now) else return@tx false
      "delete"->{db.delete("rules","id=?",arrayOf(id));return@tx true}
      else->return@tx false
    }
    put(db,next);true
  }
  fun clearAlert(id:String,runId:String)=tx{db->
    val r=read(db).firstOrNull{it.id==id}?:return@tx
    if(r.pendingAlert==runId)put(db,r.copy(pendingAlert=""))
  }
  fun pauseAi(now:Long)=tx{db->
    read(db).filter{it.kind.needsAi&&it.phase in setOf(ProactivePhase.RUNNING,ProactivePhase.SCHEDULED)}.forEach{put(db,ProactivePolicy.pause(it,now))}
  }
  fun clear()=tx{db->db.delete("rules",null,null)}
  override fun close(){synchronized(lock){helper.close()}}
}
