package com.hyperosplus.app.memory

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Per-record ciphertext; no fixed entry count or whole-file byte ceiling. */
internal class EncryptedMemoryStore(ctx:Context,
  private val seal:(String,ByteArray)->ByteArray,private val unseal:(String,ByteArray)->ByteArray):AutoCloseable{
  private val helper=object:SQLiteOpenHelper(ctx.applicationContext,"mimi_memory.db",null,1){
    override fun onCreate(db:SQLiteDatabase){
      db.execSQL("CREATE TABLE settings(id TEXT PRIMARY KEY,payload BLOB NOT NULL)")
      db.execSQL("CREATE TABLE memories(id TEXT PRIMARY KEY,payload BLOB NOT NULL)")
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){error("Unknown memory migration")}
  }
  private fun encode(id:String,state:MemoryState):ByteArray{
    val clear=MemoryCodec.encode(state)
    return try{seal(id,clear)}finally{clear.fill(0)}
  }
  private fun decode(id:String,blob:ByteArray):MemoryState{
    val clear=unseal(id,blob)
    return try{MemoryCodec.decode(clear)}finally{clear.fill(0)}
  }
  private fun put(db:SQLiteDatabase,table:String,id:String,state:MemoryState){
    val blob=encode(table+":"+id,state)
    check(db.insertWithOnConflict(table,null,ContentValues().apply{put("id",id);put("payload",blob)},SQLiteDatabase.CONFLICT_REPLACE)!=-1L)
  }
  private fun metadata(db:SQLiteDatabase):MemoryState?=
    db.rawQuery("SELECT payload FROM settings WHERE id='state'",null).use{c->
      if(c.moveToFirst())decode("settings:state",c.getBlob(0)).also{require(it.entries.isEmpty())}else null
    }
  fun settings(legacy:()->MemoryState,onMigrated:()->Unit):MemoryState{
    val db=helper.writableDatabase
    val current=metadata(db)
    if(current!=null)return current
    return read(legacy,onMigrated).copy(entries=emptyList())
  }
  fun read(legacy:()->MemoryState,onMigrated:()->Unit):MemoryState{
    val db=helper.writableDatabase
    if(metadata(db)==null){
      val old=legacy() // fail closed if legacy ciphertext cannot be decrypted
      db.beginTransaction()
      try{
        check(metadata(db)==null)
        for(entry in old.entries)put(db,"memories",entry.id,MemoryState(entries=listOf(entry)))
        put(db,"settings","state",old.copy(entries=emptyList()))
        db.setTransactionSuccessful()
      }finally{db.endTransaction()}
    }
    val state=checkNotNull(metadata(db))
    val entries=db.rawQuery("SELECT id,payload FROM memories",null).use{c->
      buildList{
        while(c.moveToNext()){
          val id=c.getString(0)
          val entry=decode("memories:"+id,c.getBlob(1)).entries.single()
          require(entry.id==id)
          add(entry)
        }
      }
    }.sortedWith(compareByDescending<MemoryEntry>{it.manual}.thenByDescending{it.updatedAt})
    onMigrated()
    return state.copy(entries=entries)
  }
  fun write(before:MemoryState,after:MemoryState){
    val db=helper.writableDatabase
    val prior=before.entries.associateBy{it.id}
    val next=after.entries.associateBy{it.id}
    require(next.size==after.entries.size&&after.entries.all(MemoryPolicy::valid))
    db.beginTransaction()
    try{
      checkNotNull(metadata(db))
      for(id in prior.keys-next.keys)db.delete("memories","id=?",arrayOf(id))
      for(entry in after.entries){
        if(prior[entry.id]!=entry)put(db,"memories",entry.id,MemoryState(entries=listOf(entry)))
      }
      if(before.copy(entries=emptyList())!=after.copy(entries=emptyList()))put(db,"settings","state",after.copy(entries=emptyList()))
      db.setTransactionSuccessful()
    }finally{db.endTransaction()}
  }
  override fun close(){helper.close()}
}
