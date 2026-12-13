package com.hyperosplus.app.ai

import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Goal data is independent of chat sessions; each claim and transition is atomic. */
internal class GoalStore(ctx:Context):AutoCloseable{
  private val helper=object:SQLiteOpenHelper(ctx.applicationContext,"mimi_goals.db",null,1){
    override fun onCreate(db:SQLiteDatabase){db.execSQL("CREATE TABLE goals(id TEXT PRIMARY KEY,payload TEXT NOT NULL)")}
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){error("Unknown goal database migration")}
  }
  companion object{private val lock=Any()}
  private fun all(db:SQLiteDatabase)=db.rawQuery("SELECT payload FROM goals",null).use{c->
    buildList{while(c.moveToNext())add(GoalPolicy.decode(c.getString(0)))}
  }
  private fun get(db:SQLiteDatabase,id:String)=db.rawQuery("SELECT payload FROM goals WHERE id=?",arrayOf(id)).use{c->if(c.moveToFirst())GoalPolicy.decode(c.getString(0))else null}
  private fun put(db:SQLiteDatabase,g:GoalRecord){
    check(db.insertWithOnConflict("goals",null,ContentValues().apply{put("id",g.id);put("payload",GoalPolicy.encode(g))},SQLiteDatabase.CONFLICT_REPLACE)!=-1L)
  }
  private fun <T> tx(block:(SQLiteDatabase)->T):T=synchronized(lock){
    val db=helper.writableDatabase;db.beginTransaction()
    try{val value=block(db);db.setTransactionSuccessful();value}finally{db.endTransaction()}
  }
  fun list()=synchronized(lock){all(helper.readableDatabase).sortedByDescending{it.updated}}
  fun add(g:GoalRecord)=tx{db->
    require(all(db).size<GoalPolicy.MAX_GOALS&&get(db,g.id)==null&&g.attempts==0&&g.steps.all{it.phase==GoalStepPhase.PENDING})
    put(db,g)
  }
  fun claim(now:Long):GoalRecord?=tx{db->
    val values=all(db).map{g->GoalPolicy.stale(g,now).also{if(it!=g)put(db,it)}}
    if(values.any{g->g.steps.any{it.phase==GoalStepPhase.RUNNING}})return@tx null
    val next=values.filter{it.ready}.minByOrNull{it.updated}?:return@tx null
    GoalPolicy.claim(next,now)?.also{put(db,it)}
  }
  fun current(id:String,run:String)=synchronized(lock){get(helper.readableDatabase,id)?.steps?.any{it.phase==GoalStepPhase.RUNNING&&it.runId==run}==true}
  fun checkpoint(id:String,run:String,raw:String)=tx{db->
    val g=checkNotNull(get(db,id));val s=g.steps.single{it.phase==GoalStepPhase.RUNNING&&it.runId==run}
    put(db,g.copy(steps=g.steps.map{if(it.id==s.id)it.copy(checkpoint=raw)else it}))
  }
  fun finish(id:String,run:String,result:String,ok:Boolean,now:Long)=tx{db->
    val g=get(db,id)?:return@tx false
    val n=GoalPolicy.finish(g,run,result,ok,now)?:return@tx false
    put(db,n);true
  }
  fun repairCandidate(id:String,run:String):GoalRecord?=synchronized(lock){
    val g=get(helper.readableDatabase,id)?:return@synchronized null
    val step=g.steps.firstOrNull{it.phase==GoalStepPhase.RUNNING&&it.runId==run}?:return@synchronized null
    g.takeIf{GoalAdaptive.repairOptions(it,step).isNotEmpty()}
  }
  fun repair(id:String,run:String,alternative:GoalAlternative,failure:String,now:Long)=tx{db->
    val g=get(db,id)?:return@tx false
    val next=GoalAdaptive.repair(g,run,alternative,failure,now)?:return@tx false
    put(db,next);true
  }
  fun review(id:String,run:String,decision:GoalReviewDecision,now:Long)=tx{db->
    val g=get(db,id)?:return@tx false
    val next=GoalAdaptive.review(g,run,decision,now)?:return@tx false
    put(db,next);true
  }
  fun setAdaptive(id:String,expectedUpdated:Long,enabled:Boolean)=tx{db->
    val g=get(db,id)?:return@tx false
    if(g.updated!=expectedUpdated||!g.paused||g.complete||g.steps.any{it.phase==GoalStepPhase.RUNNING})return@tx false
    put(db,g.copy(adaptive=enabled,updated=System.currentTimeMillis()));true
  }
  fun supply(id:String,step:String,data:String)=tx{db->
    val g=get(db,id)?:return@tx false
    val n=GoalPolicy.supply(g,step,data,System.currentTimeMillis())?:return@tx false
    put(db,n);true
  }
  fun change(id:String,action:String)=tx{db->
    val g=get(db,id)?:return@tx false
    val now=System.currentTimeMillis()
    when(action){
      "pause"->put(db,GoalPolicy.pause(g,now))
      "resume"->put(db,GoalPolicy.resume(g,now)?:return@tx false)
      "delete"->db.delete("goals","id=?",arrayOf(id))
      else->return@tx false
    }
    true
  }
  fun clearAlert(id:String,updated:Long)=tx{db->val g=get(db,id)?:return@tx
    if(g.updated==updated&&g.alert)put(db,g.copy(alert=false))
  }
  fun pauseAll()=tx{db->all(db).filter{!it.complete}.forEach{put(db,GoalPolicy.pause(it,System.currentTimeMillis()))}}
  override fun close(){synchronized(lock){helper.close()}}
}
