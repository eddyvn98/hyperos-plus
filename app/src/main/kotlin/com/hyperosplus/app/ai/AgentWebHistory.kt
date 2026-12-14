package com.hyperosplus.app.ai

import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.util.AtomicFile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

private const val LEGACY_MAX_BYTES = 16_000_000

internal data class AgentWebConversation(
  val id: String = UUID.randomUUID().toString(),
  val title: String = "New chat",
  val titleLocked: Boolean = false,
  val pinned: Boolean = false,
  val updatedAt: Long = System.currentTimeMillis(),
  val draft: String = "",
  val turns: List<ChatTurn> = emptyList(),
  val activeUser: String = "",
  val activeAnswer: String = "",
  val digest:SessionDigest=SessionDigest(),
  val queued:List<String> = emptyList(),
)

internal object AgentWebHistoryCodec {
  fun encode(items: List<AgentWebConversation>): String {
    val array = JSONArray()
    items.forEach { item ->
      val turns = JSONArray()
      item.turns.forEach { turn ->
        turns.put(JSONObject().put("user", turn.user)
          .put("assistant", turn.assistant).put("webQuery",turn.webQuery))
      }
      array.put(JSONObject()
        .put("id", item.id).put("title", item.title.take(80))
        .put("titleLocked", item.titleLocked).put("pinned", item.pinned)
        .put("updatedAt", item.updatedAt).put("draft", item.draft)
        .put("activeUser", item.activeUser)
        .put("activeAnswer", item.activeAnswer).put("turns", turns)
        .put("digestThrough",item.digest.through).put("digestText",item.digest.text))
    }
    return JSONObject().put("version", 1).put("items", array).toString()
  }

  fun decode(value: String): List<AgentWebConversation> {
    val root = JSONObject(value)
    require(root.getInt("version") == 1)
    val array = root.getJSONArray("items")
    val ids = mutableSetOf<String>()
    val result = mutableListOf<AgentWebConversation>()
    for (index in 0 until array.length()) {
      val item = array.getJSONObject(index)
      val id = item.getString("id")
      if (id.isBlank() || id.length > 64 || !ids.add(id)) continue
      val turns = mutableListOf<ChatTurn>()
      val encodedTurns = item.optJSONArray("turns") ?: JSONArray()
      for (turnIndex in 0 until encodedTurns.length()) {
        val turn = encodedTurns.getJSONObject(turnIndex)
        turns.add(ChatTurn(turn.optString("user"),
          turn.optString("assistant"),turn.optString("webQuery")))
      }
      result.add(AgentWebConversation(
        id = id, title = item.optString("title", "New chat").ifBlank { "New chat" }.take(80),
        titleLocked = item.optBoolean("titleLocked"), pinned = item.optBoolean("pinned"),
        updatedAt = item.optLong("updatedAt"), draft = item.optString("draft"),
        turns = turns, activeUser = item.optString("activeUser"),
        activeAnswer = item.optString("activeAnswer"),digest=SessionDigest(item.optInt("digestThrough").coerceIn(0,turns.size),item.optString("digestText"))))
    }
    return result.sortedAgentWeb()
  }
}

internal fun List<AgentWebConversation>.sortedAgentWeb() = sortedWith(
  compareByDescending<AgentWebConversation> { it.pinned }.thenByDescending { it.updatedAt })

/** Per-session SQLite rows, no automatic count eviction. Legacy JSON migration is atomic. */
internal class AgentWebHistoryStore(context: Context) {
  private val ctx=context.applicationContext
  private val helper=Database(ctx)
  companion object {
    private val mutex=Mutex()
    val timelineChanges=kotlinx.coroutines.flow.MutableStateFlow(0L)
    val timelineInvalidations=kotlinx.coroutines.flow.MutableStateFlow(0L)
  }
  private class Database(ctx:Context):SQLiteOpenHelper(ctx,"agent_sessions.db",null,15){
    override fun onConfigure(db:SQLiteDatabase){db.setForeignKeyConstraintsEnabled(true)}
    override fun onCreate(db:SQLiteDatabase){
      db.execSQL("CREATE TABLE sessions(id TEXT PRIMARY KEY,title TEXT NOT NULL,locked INTEGER NOT NULL,pinned INTEGER NOT NULL,updated INTEGER NOT NULL,draft TEXT NOT NULL,active_user TEXT NOT NULL,active_answer TEXT NOT NULL,digest_through INTEGER NOT NULL,digest_text TEXT NOT NULL,queued_text TEXT NOT NULL DEFAULT '[]')")
      db.execSQL("CREATE TABLE turns(session_id TEXT NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,position INTEGER NOT NULL,user_text TEXT NOT NULL,assistant_text TEXT NOT NULL,web_query TEXT NOT NULL,PRIMARY KEY(session_id,position))")
      db.execSQL("CREATE TABLE meta(name TEXT PRIMARY KEY,value TEXT NOT NULL)")
      db.execSQL("CREATE INDEX sessions_updated ON sessions(pinned,updated)")
      createRecall(db)
      createResearch(db)
      createRecipes(db)
      createTaskJournal(db)
      createUiState(db)
      createSemantic(db)
      createWorkLinks(db)
      createTimelineIndex(db)
      createMessageEvents(db)
      createMessageReplies(db)
      createMessageExtras(db)
    }
    private fun createWorkLinks(db:SQLiteDatabase){
      db.execSQL("CREATE TABLE IF NOT EXISTS work_links(owner TEXT PRIMARY KEY REFERENCES sessions(id) ON DELETE CASCADE,parent TEXT NOT NULL,question TEXT NOT NULL,created INTEGER NOT NULL,mode INTEGER NOT NULL DEFAULT 0,delivered INTEGER NOT NULL DEFAULT 0)")
      db.execSQL("CREATE INDEX IF NOT EXISTS work_links_parent ON work_links(parent,created)")
      db.execSQL("CREATE TABLE IF NOT EXISTS timeline_receipts(event_id TEXT PRIMARY KEY,owner TEXT NOT NULL)")
      db.execSQL("CREATE TABLE IF NOT EXISTS timeline_commits(seq INTEGER PRIMARY KEY AUTOINCREMENT,owner TEXT NOT NULL,position INTEGER NOT NULL,UNIQUE(owner,position),FOREIGN KEY(owner,position) REFERENCES turns(session_id,position) ON DELETE CASCADE)")
      db.execSQL("INSERT OR IGNORE INTO timeline_commits(owner,position) SELECT t.session_id,t.position FROM turns t JOIN sessions s ON s.id=t.session_id ORDER BY s.updated,t.session_id,t.position")
      db.execSQL("CREATE TRIGGER IF NOT EXISTS timeline_turn_insert AFTER INSERT ON turns BEGIN INSERT OR IGNORE INTO timeline_commits(owner,position) VALUES(new.session_id,new.position); END")
      db.execSQL("CREATE TRIGGER IF NOT EXISTS timeline_turn_delete AFTER DELETE ON turns BEGIN DELETE FROM meta WHERE name IN ('timeline_digest','timeline_through'); END")
    }
    private fun createTimelineIndex(db:SQLiteDatabase){
      db.execSQL("CREATE TABLE IF NOT EXISTS timeline_keys(owner TEXT NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,pos INTEGER NOT NULL,at INTEGER NOT NULL,complete INTEGER NOT NULL,answered INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(owner,pos))")
      db.execSQL("CREATE INDEX IF NOT EXISTS timeline_order ON timeline_keys(at DESC,owner DESC,pos DESC)")
      db.execSQL("CREATE INDEX IF NOT EXISTS timeline_pending ON timeline_keys(complete,at)")
      db.execSQL("CREATE TABLE IF NOT EXISTS work_activity(owner TEXT NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,pos INTEGER NOT NULL,events TEXT NOT NULL,PRIMARY KEY(owner,pos))")
      val at="CASE WHEN s.id GLOB 'mimi_run_[0-9]*' OR s.id GLOB 'mimi_evt_[0-9]*' THEN CAST(substr(s.id,10,13) AS INTEGER) ELSE s.updated END"
      db.execSQL("INSERT OR IGNORE INTO timeline_keys(owner,pos,at,complete,answered) SELECT t.session_id,t.position,"+at+",1,s.updated FROM turns t JOIN sessions s ON s.id=t.session_id")
      db.execSQL("INSERT OR IGNORE INTO timeline_keys(owner,pos,at,complete) SELECT s.id,COALESCE((SELECT MAX(position)+1 FROM turns WHERE session_id=s.id),0),"+at+",0 FROM sessions s WHERE s.active_user<>'' AND NOT EXISTS(SELECT 1 FROM turns t WHERE t.session_id=s.id AND t.position=(SELECT MAX(position) FROM turns WHERE session_id=s.id) AND t.user_text=s.active_user AND t.assistant_text=s.active_answer)")
      val stamp="CASE WHEN new.id GLOB 'mimi_run_[0-9]*' OR new.id GLOB 'mimi_evt_[0-9]*' THEN CAST(substr(new.id,10,13) AS INTEGER) ELSE new.updated END"
      val pending="DELETE FROM timeline_keys WHERE owner=new.id AND complete=0; INSERT OR IGNORE INTO timeline_keys(owner,pos,at,complete) SELECT new.id,COALESCE((SELECT MAX(position)+1 FROM turns WHERE session_id=new.id),0),"+stamp+",0 WHERE new.active_user<>'' AND NOT EXISTS(SELECT 1 FROM turns t WHERE t.session_id=new.id AND t.position=(SELECT MAX(position) FROM turns WHERE session_id=new.id) AND t.user_text=new.active_user AND t.assistant_text=new.active_answer);"
      db.execSQL("CREATE TRIGGER IF NOT EXISTS timeline_session_insert AFTER INSERT ON sessions BEGIN "+pending+" END")
      db.execSQL("CREATE TRIGGER IF NOT EXISTS timeline_session_update AFTER UPDATE OF active_user,active_answer ON sessions BEGIN "+pending+" END")
      val accepted="CASE WHEN s.id GLOB 'mimi_run_[0-9]*' OR s.id GLOB 'mimi_evt_[0-9]*' THEN CAST(substr(s.id,10,13) AS INTEGER) ELSE s.updated END"
      db.execSQL("CREATE TRIGGER IF NOT EXISTS timeline_key_insert AFTER INSERT ON turns BEGIN INSERT OR REPLACE INTO timeline_keys(owner,pos,at,complete,answered) SELECT new.session_id,new.position,"+accepted+",1,s.updated FROM sessions s WHERE s.id=new.session_id; DELETE FROM timeline_keys WHERE owner=new.session_id AND complete=0 AND EXISTS(SELECT 1 FROM sessions s WHERE s.id=new.session_id AND s.active_user=new.user_text AND s.active_answer=new.assistant_text); END")
      db.execSQL("CREATE TRIGGER IF NOT EXISTS timeline_key_delete AFTER DELETE ON turns BEGIN DELETE FROM timeline_keys WHERE owner=old.session_id AND pos=old.position; DELETE FROM work_activity WHERE owner=old.session_id AND pos=old.position; END")
    }
    /** Derived, transactionally maintained event keys; never duplicate message bodies. */
    private fun createMessageEvents(db:SQLiteDatabase){
      db.execSQL("CREATE TABLE IF NOT EXISTS message_events(owner TEXT NOT NULL,pos INTEGER NOT NULL,role INTEGER NOT NULL,event_at INTEGER NOT NULL,PRIMARY KEY(owner,pos,role),FOREIGN KEY(owner,pos) REFERENCES timeline_keys(owner,pos) ON DELETE CASCADE)")
      db.execSQL("CREATE INDEX IF NOT EXISTS message_event_order ON message_events(event_at DESC,owner DESC,pos DESC,role DESC)")
      db.execSQL("CREATE INDEX IF NOT EXISTS message_reply_order ON message_events(role,event_at DESC,owner DESC,pos DESC)")
      db.execSQL("INSERT OR REPLACE INTO message_events SELECT owner,pos,0,at FROM timeline_keys WHERE owner NOT GLOB 'mimi_evt_*'")
      db.execSQL("INSERT OR REPLACE INTO message_events SELECT owner,pos,1,MAX(at,answered) FROM timeline_keys")
      val sync="INSERT OR REPLACE INTO message_events(owner,pos,role,event_at) SELECT new.owner,new.pos,0,new.at WHERE new.owner NOT GLOB 'mimi_evt_*'; INSERT OR REPLACE INTO message_events(owner,pos,role,event_at) VALUES(new.owner,new.pos,1,MAX(new.at,new.answered));"
      db.execSQL("CREATE TRIGGER IF NOT EXISTS message_event_insert AFTER INSERT ON timeline_keys BEGIN "+sync+" END")
      db.execSQL("CREATE TRIGGER IF NOT EXISTS message_event_update AFTER UPDATE OF at,answered ON timeline_keys BEGIN "+sync+" END")
    }
    private fun createMessageReplies(db:SQLiteDatabase){
      db.execSQL("CREATE TABLE IF NOT EXISTS message_replies(owner TEXT PRIMARY KEY REFERENCES sessions(id) ON DELETE CASCADE,target_owner TEXT NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,target_pos INTEGER NOT NULL,target_role INTEGER NOT NULL)")
      db.execSQL("CREATE INDEX IF NOT EXISTS message_replies_target ON message_replies(target_owner)")
    }
    private fun createMessageExtras(db:SQLiteDatabase){
      db.execSQL("CREATE TABLE IF NOT EXISTS message_flags(owner TEXT NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,pos INTEGER NOT NULL,role INTEGER NOT NULL,pinned INTEGER NOT NULL DEFAULT 0,reaction TEXT NOT NULL DEFAULT '',hidden INTEGER NOT NULL DEFAULT 0,deleted INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(owner,pos,role))")
      val hasDeleted=db.rawQuery("PRAGMA table_info(message_flags)",null).use{c->var found=false;while(c.moveToNext())if(c.getString(1)=="deleted")found=true;found}
      if(!hasDeleted)db.execSQL("ALTER TABLE message_flags ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
      db.execSQL("CREATE INDEX IF NOT EXISTS message_flags_pinned ON message_flags(pinned,hidden)")
      db.execSQL("CREATE TABLE IF NOT EXISTS message_media(owner TEXT NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,pos INTEGER NOT NULL,kind TEXT NOT NULL,name TEXT NOT NULL,mime TEXT NOT NULL,size INTEGER NOT NULL,PRIMARY KEY(owner,pos,kind))")
      db.execSQL("CREATE TABLE IF NOT EXISTS message_media_chunks(owner TEXT NOT NULL,pos INTEGER NOT NULL,kind TEXT NOT NULL,part INTEGER NOT NULL,data BLOB NOT NULL,PRIMARY KEY(owner,pos,kind,part),FOREIGN KEY(owner,pos,kind) REFERENCES message_media(owner,pos,kind) ON DELETE CASCADE)")
    }
    private fun createSemantic(db:SQLiteDatabase){
      db.execSQL("CREATE TABLE semantic_recall(session_id TEXT NOT NULL,position INTEGER NOT NULL,namespace TEXT NOT NULL,fingerprint TEXT NOT NULL,vector TEXT NOT NULL,PRIMARY KEY(session_id,position,namespace),FOREIGN KEY(session_id,position) REFERENCES turns(session_id,position) ON DELETE CASCADE)")
      db.execSQL("CREATE INDEX semantic_namespace ON semantic_recall(namespace)")
    }
    private fun createUiState(db:SQLiteDatabase){db.execSQL("CREATE TABLE interactive_state(owner TEXT NOT NULL,position INTEGER NOT NULL,block_key TEXT NOT NULL,payload TEXT NOT NULL,PRIMARY KEY(owner,position,block_key),FOREIGN KEY(owner,position) REFERENCES turns(session_id,position) ON DELETE CASCADE)")}
    private fun createTaskJournal(db:SQLiteDatabase){db.execSQL("CREATE TABLE task_journal(id TEXT PRIMARY KEY,owner TEXT NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,question TEXT NOT NULL,kind TEXT NOT NULL,stage TEXT NOT NULL,model TEXT NOT NULL,endpoint TEXT NOT NULL,web INTEGER NOT NULL,notified INTEGER NOT NULL DEFAULT 0,notes TEXT NOT NULL DEFAULT '',updated INTEGER NOT NULL)");db.execSQL("CREATE INDEX task_journal_owner ON task_journal(owner,updated)")}
    private fun createRecipes(db:SQLiteDatabase){db.execSQL("CREATE TABLE research_recipes(id TEXT PRIMARY KEY,owner TEXT NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,question TEXT NOT NULL,normalized TEXT NOT NULL,queries TEXT NOT NULL,updated INTEGER NOT NULL)");db.execSQL("CREATE INDEX recipe_question ON research_recipes(normalized)")}
    private fun createResearch(db:SQLiteDatabase){db.execSQL("CREATE TABLE research_jobs(id TEXT PRIMARY KEY,owner TEXT NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,question TEXT NOT NULL,model TEXT NOT NULL,stage TEXT NOT NULL,done INTEGER NOT NULL,total INTEGER NOT NULL,updated INTEGER NOT NULL,payload TEXT NOT NULL)")}
    private fun createRecall(db:SQLiteDatabase){db.execSQL("CREATE VIRTUAL TABLE recall_index USING fts4(session_id,position,terms,tokenize=unicode61)")}
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){
      require(oldVersion in 1..14&&newVersion==15)
      if(oldVersion==1){createRecall(db);db.rawQuery("SELECT session_id,position,user_text,assistant_text FROM turns",null).use{c->while(c.moveToNext())index(db,c.getString(0),c.getInt(1),ChatTurn(c.getString(2),c.getString(3)))}}
      if(oldVersion<3)db.execSQL("ALTER TABLE sessions ADD COLUMN queued_text TEXT NOT NULL DEFAULT '[]'")
      if(oldVersion<4)createResearch(db)
      if(oldVersion<5)createRecipes(db)
      if(oldVersion<6)createTaskJournal(db)
      if(oldVersion<7)createUiState(db)
      if(oldVersion<8)createSemantic(db)
      if(oldVersion<9)createWorkLinks(db)
      else if(oldVersion==9){
        db.execSQL("ALTER TABLE work_links ADD COLUMN mode INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE work_links ADD COLUMN delivered INTEGER NOT NULL DEFAULT 0")
      }
      if(oldVersion<10)createTimelineIndex(db)
      if(oldVersion<11)createMessageEvents(db)
      createMessageReplies(db)
      createMessageExtras(db)
    }
    companion object{
      fun index(db:SQLiteDatabase,id:String,position:Int,turn:ChatTurn){
        if(!SessionRecall.searchable(turn))return
        db.insertOrThrow("recall_index",null,ContentValues().apply{put("session_id",id);put("position",position.toString());put("terms",SessionRecall.indexText(turn))})
      }
    }
  }
  private fun db():SQLiteDatabase{
    val db=helper.writableDatabase
    val migrated=db.rawQuery("SELECT value FROM meta WHERE name='legacy_migrated'",null).use{it.moveToFirst()}
    if(!migrated){
      val file=AtomicFile(File(ctx.filesDir,"agentweb_history.json"))
      val data=try{file.openRead().use{AgentWebHistoryCodec.decode(DashScopeClient.readBounded(it,LEGACY_MAX_BYTES).toString(Charsets.UTF_8))}}
      catch(e:java.io.FileNotFoundException){if(file.baseFile.exists()||File(file.baseFile.path+".bak").exists())throw e;emptyList()}
      db.beginTransaction()
      try{
        data.forEach{put(db,it)}
        db.execSQL("INSERT INTO meta(name,value) VALUES('legacy_migrated','1')")
        db.setTransactionSuccessful()
      }finally{db.endTransaction()}
      file.delete()
    }
    return db
  }
  private fun summaries(db:SQLiteDatabase):List<AgentWebConversation> =
    db.rawQuery("SELECT id,title,locked,pinned,updated FROM sessions ORDER BY pinned DESC,updated DESC",null).use{c->
      buildList{while(c.moveToNext())add(AgentWebConversation(id=c.getString(0),title=c.getString(1),titleLocked=c.getInt(2)!=0,pinned=c.getInt(3)!=0,updatedAt=c.getLong(4)))}
    }
  private fun get(db:SQLiteDatabase,id:String):AgentWebConversation? {
    val base=db.rawQuery("SELECT id,title,locked,pinned,updated,draft,active_user,active_answer,digest_through,digest_text,queued_text FROM sessions WHERE id=?",arrayOf(id)).use{c->
      if(!c.moveToFirst())null else AgentWebConversation(id=c.getString(0),title=c.getString(1),titleLocked=c.getInt(2)!=0,pinned=c.getInt(3)!=0,updatedAt=c.getLong(4),draft=c.getString(5),activeUser=c.getString(6),activeAnswer=c.getString(7),digest=SessionDigest(c.getInt(8),c.getString(9)),queued=JSONArray(c.getString(10)).let{q->(0 until q.length()).map{q.getString(it)}})
    }?:return null
    val turns=db.rawQuery("SELECT user_text,assistant_text,web_query FROM turns WHERE session_id=? ORDER BY position",arrayOf(id)).use{c->
      buildList{while(c.moveToNext())add(ChatTurn(c.getString(0),c.getString(1),c.getString(2)))}
    }
    return base.copy(turns=turns,digest=base.digest.takeIf{it.through in 0..turns.size}?:SessionDigest())
  }
  private fun put(db:SQLiteDatabase,item:AgentWebConversation){
    require(item.id.isNotBlank()&&item.id.length<=64)
    val previous=get(db,item.id)
    val old=previous?.turns.orEmpty()
    var prefix=0
    while(prefix<old.size&&prefix<item.turns.size&&old[prefix]==item.turns[prefix])prefix++
    val digest=item.digest.takeIf{it.through in 0..item.turns.size && (previous==null || it.through<=prefix || prefix==old.size)}?:SessionDigest()
    val values=ContentValues().apply{
      put("id",item.id);put("title",if(previous?.titleLocked==true)previous.title else item.title)
      put("locked",if(previous?.titleLocked?:item.titleLocked)1 else 0);put("pinned",if(previous?.pinned?:item.pinned)1 else 0)
      put("updated",item.updatedAt);put("draft",item.draft);put("active_user",item.activeUser);put("active_answer",item.activeAnswer)
      put("digest_through",digest.through);put("digest_text",digest.text);put("queued_text",JSONArray(item.queued).toString())
    }
    if(previous==null)db.insertOrThrow("sessions",null,values) else db.update("sessions",values,"id=?",arrayOf(item.id))
    if(prefix<old.size){
      timelineInvalidations.value=timelineInvalidations.value+1
      db.delete("message_flags","owner=? AND pos>=?",arrayOf(item.id,prefix.toString()))
      db.delete("message_media","owner=? AND pos>=?",arrayOf(item.id,prefix.toString()))
      db.delete("message_replies","target_owner=? AND target_pos>=?",arrayOf(item.id,prefix.toString()))
      db.delete("recall_index","session_id=? AND CAST(position AS INTEGER)>=?",arrayOf(item.id,prefix.toString()))
      db.delete("turns","session_id=? AND position>=?",arrayOf(item.id,prefix.toString()))
    }
    for(index in prefix until item.turns.size){
      val turn=item.turns[index]
      db.insertOrThrow("turns",null,ContentValues().apply{
        put("session_id",item.id);put("position",index);put("user_text",turn.user);put("assistant_text",turn.assistant);put("web_query",turn.webQuery)
      })
      Database.index(db,item.id,index,turn)
    }
    refreshPending(db,item.id)
  }
  private fun refreshPending(db:SQLiteDatabase,owner:String){
    db.delete("timeline_keys","owner=? AND complete=0",arrayOf(owner))
    val at="CASE WHEN s.id GLOB 'mimi_run_[0-9]*' OR s.id GLOB 'mimi_evt_[0-9]*' THEN CAST(substr(s.id,10,13) AS INTEGER) ELSE s.updated END"
    db.execSQL("INSERT OR IGNORE INTO timeline_keys(owner,pos,at,complete) SELECT s.id,COALESCE((SELECT MAX(position)+1 FROM turns WHERE session_id=s.id),0),"+at+",0 FROM sessions s WHERE s.id=? AND s.active_user<>'' AND NOT EXISTS(SELECT 1 FROM turns t WHERE t.session_id=s.id AND t.position=(SELECT MAX(position) FROM turns WHERE session_id=s.id) AND t.user_text=s.active_user AND t.assistant_text=s.active_answer)",arrayOf(owner))
  }
  suspend fun uiState(owner:String,position:Int,blockKey:String):Map<String,String> = mutex.withLock{
    require(position>=0&&InteractiveStateCodec.validKey(blockKey))
    db().rawQuery("SELECT payload FROM interactive_state WHERE owner=? AND position=? AND block_key=?",
      arrayOf(owner,position.toString(),blockKey)).use{c->if(c.moveToFirst())InteractiveStateCodec.decode(c.getString(0)) else emptyMap()}
  }
  suspend fun saveUiState(owner:String,position:Int,blockKey:String,values:Map<String,String>)=mutex.withLock{
    require(position>=0&&InteractiveStateCodec.validKey(blockKey))
    val database=db();val payload=InteractiveStateCodec.encode(values)
    database.beginTransaction()
    try{
      check(database.rawQuery("SELECT 1 FROM turns WHERE session_id=? AND position=?",arrayOf(owner,position.toString())).use{it.moveToFirst()})
      if(values.isEmpty())database.delete("interactive_state","owner=? AND position=? AND block_key=?",arrayOf(owner,position.toString(),blockKey))
      else{
        // Persist per-turn state without a fixed count ceiling.
        check(database.insertWithOnConflict("interactive_state",null,ContentValues().apply{
          put("owner",owner);put("position",position);put("block_key",blockKey);put("payload",payload)
        },SQLiteDatabase.CONFLICT_REPLACE)!=-1L)
      }
      database.setTransactionSuccessful()
    }finally{database.endTransaction()}
  }
  suspend fun list():List<AgentWebConversation> = mutex.withLock{summaries(db())}
  internal data class Startup(val conversations:List<AgentWebConversation>,val active:AgentWebConversation)
  /** Read summaries and the selected complete conversation under one store lock.
   * No writes, and no fallback from a failed full read to a summary. */
  suspend fun startup(requested:String?,incomingShare:Boolean,startRecent:Boolean):Startup=mutex.withLock{
    val database=db()
    val loaded=summaries(database)
    val selected=loaded.firstOrNull{it.id==requested} ?: if(incomingShare||!startRecent)null else loaded.maxByOrNull{it.updatedAt}
    val active=if(selected==null)AgentWebConversation() else
      checkNotNull(get(database,selected.id)){"Selected history changed"}
    Startup(loaded,active)
  }
  suspend fun continuousStartup(requested:String?):Startup=mutex.withLock{
    val database=db()
    val loaded=summaries(database)
    val active=requested?.let{get(database,it)}?:get(database,ContinuousTimeline.MAIN)?:ContinuousTimeline.main()
    Startup(loaded,active)
  }
  suspend fun callHistoryPage(before:TimelineRow?=null,limit:Int=ContinuousTimeline.PAGE):List<TimelineRow> = mutex.withLock{
    val database=db()
    val filters=mutableListOf("k.owner LIKE 'mimi_call_%'","k.complete=1");val args=mutableListOf<String>()
    if(before!=null){
      filters.add("(k.at<CAST(? AS INTEGER) OR (k.at=CAST(? AS INTEGER) AND (k.owner<? OR (k.owner=? AND k.pos<CAST(? AS INTEGER)))))")
      args.add(before.at.toString());args.add(before.at.toString());args.add(before.owner);args.add(before.owner);args.add(before.position.toString())
    }
    args.add(limit.coerceIn(1,100).toString())
    val sql="SELECT k.owner,k.pos,t.user_text,t.assistant_text,COALESCE(t.web_query,''),k.at,k.complete,k.answered FROM timeline_keys k JOIN turns t ON t.session_id=k.owner AND t.position=k.pos WHERE "+filters.joinToString(" AND ")+" ORDER BY k.at DESC,k.owner DESC,k.pos DESC LIMIT ?"
    database.rawQuery(sql,args.toTypedArray()).use{c->
      buildList{while(c.moveToNext())add(TimelineRow(c.getString(0),c.getInt(1),c.getString(2),c.getString(3),c.getString(4),c.getLong(5),c.getInt(6)!=0,c.getLong(7)))}
    }
  }
  /** Legacy turns lack timestamps; their old session update time is the ordering hint. */
  suspend fun timelinePage(before:TimelineRow?=null,query:String="",limit:Int=ContinuousTimeline.PAGE):List<TimelineRow> = mutex.withLock{
    val database=db()
    val union="SELECT k.owner AS owner,k.pos AS pos,CASE WHEN k.complete=1 THEN t.user_text ELSE s.active_user END AS user,CASE WHEN k.complete=1 THEN t.assistant_text ELSE s.active_answer END AS answer,COALESCE(t.web_query,'') AS web,k.at AS at,k.complete AS complete,k.answered AS answered FROM timeline_keys k JOIN sessions s ON s.id=k.owner LEFT JOIN turns t ON t.session_id=k.owner AND t.position=k.pos"
    val filters=mutableListOf("owner NOT LIKE 'mimi_call_%'");val args=mutableListOf<String>()
    if(before!=null){
      filters.add("(at<CAST(? AS INTEGER) OR (at=CAST(? AS INTEGER) AND (owner<? OR (owner=? AND pos<CAST(? AS INTEGER)))))")
      args.add(before.at.toString());args.add(before.at.toString());args.add(before.owner);args.add(before.owner);args.add(before.position.toString())
    }
    if(query.isNotBlank()){
      val pattern="%"+query.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%"
      filters.add("(user LIKE ? ESCAPE '\\' OR answer LIKE ? ESCAPE '\\')")
      args.add(pattern);args.add(pattern)
    }
    val where=if(filters.isEmpty())
      ""
    else
      " WHERE "+filters.joinToString(" AND ")
    args.add(limit.coerceIn(1,100).toString())
    val sql="SELECT owner,pos,user,answer,web,at,complete,answered FROM ("+union+")"+where+" ORDER BY at DESC,owner DESC,pos DESC LIMIT ?"
    database.rawQuery(sql,args.toTypedArray()).use{c->
      buildList{while(c.moveToNext())add(TimelineRow(c.getString(0),c.getInt(1),c.getString(2),c.getString(3),c.getString(4),c.getLong(5),c.getInt(6)!=0,c.getLong(7)))}
    }.asReversed()
  }
  /** Keyset page of actual chat messages: a late reply is not tied to its old question page. */
  suspend fun timelineMessagesPage(before:TimelineMessage?=null,query:String="",limit:Int=ContinuousTimeline.PAGE,through:MimiMessageRef?=null,pinnedOnly:Boolean=false):List<TimelineMessage> = mutex.withLock{
    val database=db()
    val user="CASE WHEN k.complete=1 THEN t.user_text ELSE s.active_user END"
    val answer="CASE WHEN k.complete=1 THEN t.assistant_text ELSE s.active_answer END"
    val filters=mutableListOf("COALESCE(f.hidden,0)=0","e.owner NOT LIKE 'mimi_call_%'");val args=mutableListOf<String>()
    if(pinnedOnly)filters.add("f.pinned=1")
    if(through!=null){
      filters.add("(e.event_at,e.owner,e.pos,e.role)<=(SELECT event_at,owner,pos,role FROM message_events WHERE owner=? AND pos=? AND role=?)")
      args.addAll(listOf(through.owner,through.position.toString(),if(through.assistant)"1" else "0"))
    }
    if(before!=null){
      filters.add("(e.event_at,e.owner,e.pos,e.role)<(CAST(? AS INTEGER),?,CAST(? AS INTEGER),CAST(? AS INTEGER))")
      args.addAll(listOf(before.at.toString(),before.row.owner,before.row.position.toString(),if(before.assistant)"1" else "0"))
    }
    if(query.isNotBlank()){
      val pattern="%"+query.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%"
      filters.add("(CASE WHEN e.role=0 THEN "+user+" ELSE "+answer+" END) LIKE ? ESCAPE '\\'")
      args.add(pattern)
    }
    val where=if(filters.isEmpty())
      ""
    else
      " WHERE "+filters.joinToString(" AND ")
    args.add(limit.coerceIn(1,100).toString())
    val sql="SELECT e.owner,e.pos,"+user+","+answer+",COALESCE(t.web_query,''),k.at,k.complete,k.answered,e.role,e.event_at FROM message_events e INDEXED BY message_event_order JOIN timeline_keys k ON k.owner=e.owner AND k.pos=e.pos JOIN sessions s ON s.id=e.owner LEFT JOIN turns t ON t.session_id=e.owner AND t.position=e.pos LEFT JOIN message_flags f ON f.owner=e.owner AND f.pos=e.pos AND f.role=e.role"+where+" ORDER BY e.event_at DESC,e.owner DESC,e.pos DESC,e.role DESC LIMIT ?"
    val rows=database.rawQuery(sql,args.toTypedArray()).use{c->
      buildList{while(c.moveToNext()){
        val row=TimelineRow(c.getString(0),c.getInt(1),c.getString(2),c.getString(3),c.getString(4),c.getLong(5),c.getInt(6)!=0,c.getLong(7))
        add(TimelineMessage(row,c.getInt(8)!=0,c.getLong(9)))
      }}
    }
    ContinuousTimeline.mergeMessages(rows)
  }
  private fun quote(db:SQLiteDatabase,ref:MimiMessageRef):MimiMessageQuote?{
    val body=if(ref.assistant)"CASE WHEN k.complete=1 THEN t.assistant_text ELSE s.active_answer END" else "CASE WHEN k.complete=1 THEN t.user_text ELSE s.active_user END"
    val sql="SELECT "+body+" FROM message_events e JOIN timeline_keys k ON k.owner=e.owner AND k.pos=e.pos JOIN sessions s ON s.id=e.owner LEFT JOIN turns t ON t.session_id=e.owner AND t.position=e.pos WHERE e.owner=? AND e.pos=? AND e.role=? AND NOT EXISTS(SELECT 1 FROM message_flags f WHERE f.owner=e.owner AND f.pos=e.pos AND f.role=e.role AND f.deleted=1)"
    return db.rawQuery(sql,arrayOf(ref.owner,ref.position.toString(),if(ref.assistant)"1" else "0")).use{cursor->
      if(cursor.moveToFirst())cursor.getString(0)?.let{MimiMessageQuote(ref,if(ref.assistant)RichResponse.plain(it)else it)}else null
    }
  }
  suspend fun messageQuote(ref:MimiMessageRef):MimiMessageQuote?=mutex.withLock{quote(db(),ref)}
  suspend fun messageFlags(ref:MimiMessageRef):MimiMessageFlags=mutex.withLock{
    db().rawQuery("SELECT pinned,reaction,hidden FROM message_flags WHERE owner=? AND pos=? AND role=?",arrayOf(ref.owner,ref.position.toString(),if(ref.assistant)"1" else "0")).use{c->
      if(c.moveToFirst())MimiMessageFlags(c.getInt(0)!=0,c.getString(1),c.getInt(2)!=0)else MimiMessageFlags()
    }
  }
  suspend fun setMessageFlags(refs:List<MimiMessageRef>,pinned:Boolean?=null,reaction:String?=null,hidden:Boolean?=null)=mutex.withLock{
    require(reaction==null||reaction.isEmpty()||reaction in MimiMessagePolicy.reactions)
    val database=db();database.beginTransaction()
    try{
      for(ref in refs.distinct()){
        val keys=arrayOf(ref.owner,ref.position.toString(),if(ref.assistant)"1" else "0")
        val exists=database.rawQuery("SELECT 1 FROM message_events e JOIN timeline_keys k ON k.owner=e.owner AND k.pos=e.pos WHERE e.owner=? AND e.pos=? AND e.role=? AND k.complete=1 AND NOT EXISTS(SELECT 1 FROM message_flags f WHERE f.owner=e.owner AND f.pos=e.pos AND f.role=e.role AND f.deleted=1)",keys).use{it.moveToFirst()}
        if(!exists)continue
        database.execSQL("INSERT OR IGNORE INTO message_flags(owner,pos,role) VALUES(?,?,?)",keys)
        val values=ContentValues().apply{
          pinned?.let{put("pinned",if(it)1 else 0)}
          reaction?.let{put("reaction",it)}
          hidden?.let{put("hidden",if(it)1 else 0);if(it)put("pinned",0)}
        }
        if(values.size()>0)database.update("message_flags",values,"owner=? AND pos=? AND role=?",keys)
      }
      database.setTransactionSuccessful()
    }finally{database.endTransaction()}
    if(hidden!=null||pinned!=null)timelineInvalidations.value=timelineInvalidations.value+1
    timelineChanges.value=timelineChanges.value+1
  }
  suspend fun redactMessages(refs:List<MimiMessageRef>):Set<String> = mutex.withLock{
    val database=db();val owners=linkedSetOf<String>()
    database.beginTransaction()
    try{
      for(ref in refs.distinct()){
        val turnKeys=arrayOf(ref.owner,ref.position.toString())
        val keys=turnKeys+arrayOf(if(ref.assistant)"1" else "0")
        val old=database.rawQuery("SELECT user_text,assistant_text,web_query FROM turns WHERE session_id=? AND position=?",turnKeys).use{c->if(c.moveToFirst())ChatTurn(c.getString(0),c.getString(1),c.getString(2))else null}
        if(old==null){
          // The continuous timeline also displays incomplete requests before a turn exists.
          // Delete that pending request atomically, not an unrelated completed conversation.
          // Caller holds the shared runtime history lock and excludes active/unsaved runs.
          val pending=database.rawQuery("SELECT 1 FROM timeline_keys WHERE owner=? AND pos=? AND complete=0",turnKeys).use{it.moveToFirst()}
          if(!pending||ref.assistant)continue
          val question=database.rawQuery("SELECT active_user FROM sessions WHERE id=?",arrayOf(ref.owner)).use{if(it.moveToFirst())it.getString(0) else "" }
          if(question.isBlank())continue
          val other=database.rawQuery("SELECT 1 FROM task_journal WHERE owner=? AND question<>? LIMIT 1",arrayOf(ref.owner,question)).use{it.moveToFirst()}
          check(!other){"Pending work"}
          database.delete("task_journal","owner=? AND question=?",arrayOf(ref.owner,question))
          database.delete("work_activity","owner=? AND pos=?",turnKeys)
          database.delete("message_media","owner=? AND pos=?",turnKeys)
          database.delete("message_flags","owner=? AND pos=?",turnKeys)
          database.delete("message_replies","owner=? OR (target_owner=? AND target_pos=?)",arrayOf(ref.owner,ref.owner,ref.position.toString()))
          database.delete("work_links","owner=?",arrayOf(ref.owner))
          database.update("sessions",ContentValues().apply{put("active_user","");put("active_answer","");put("queued_text","[]")},"id=?",arrayOf(ref.owner))
          refreshPending(database,ref.owner)
          owners.add(ref.owner)
          continue
        }
        check(!database.rawQuery("SELECT 1 FROM task_journal WHERE owner=? LIMIT 1",arrayOf(ref.owner)).use{it.moveToFirst()}){"Pending work"}
        if(database.rawQuery("SELECT deleted FROM message_flags WHERE owner=? AND pos=? AND role=?",keys).use{it.moveToFirst()&&it.getInt(0)==1})continue
        val field=if(ref.assistant)
          "assistant_text"
        else
          "user_text"
        database.update("turns",ContentValues().apply{put(field,MimiMessagePolicy.DELETED);put("web_query","")},"session_id=? AND position=?",turnKeys)
        val last=database.rawQuery("SELECT MAX(position) FROM turns WHERE session_id=?",arrayOf(ref.owner)).use{it.moveToFirst();it.getInt(0)}
        if(last==ref.position){
          val active=if(ref.assistant)
            "active_answer"
          else
            "active_user"
          database.update("sessions",ContentValues().apply{put(active,MimiMessagePolicy.DELETED)},"id=? AND active_user=? AND active_answer=?",arrayOf(ref.owner,old.user,old.assistant))
          refreshPending(database,ref.owner)
        }
        database.update("sessions",ContentValues().apply{put("digest_through",0);put("digest_text","")},"id=?",arrayOf(ref.owner))
        database.delete("recall_index","session_id=? AND CAST(position AS INTEGER)=?",turnKeys)
        database.delete("semantic_recall","session_id=? AND position=?",turnKeys)
        database.delete("interactive_state","owner=? AND position=?",turnKeys)
        database.delete("work_activity","owner=? AND pos=?",turnKeys)
        database.delete("message_replies","target_owner=? AND target_pos=? AND target_role=?",keys)
        if(!ref.assistant){
          database.delete("message_media","owner=? AND pos=?",turnKeys)
          database.delete("message_replies","owner=?",arrayOf(ref.owner))
          database.delete("work_links","owner=?",arrayOf(ref.owner))
        }
        database.delete("research_jobs","owner=?",arrayOf(ref.owner))
        database.delete("research_recipes","owner=?",arrayOf(ref.owner))
        database.execSQL("INSERT OR IGNORE INTO message_flags(owner,pos,role) VALUES(?,?,?)",keys)
        database.update("message_flags",ContentValues().apply{put("deleted",1);put("hidden",1);put("pinned",0);put("reaction","")},"owner=? AND pos=? AND role=?",keys)
        owners.add(ref.owner)
      }
      if(owners.isNotEmpty())database.delete("meta","name IN ('timeline_digest','timeline_through')",null)
      database.setTransactionSuccessful()
    }finally{database.endTransaction()}
    if(owners.isNotEmpty()){timelineInvalidations.value=timelineInvalidations.value+1;timelineChanges.value=timelineChanges.value+1}
    owners
  }
  private fun saveMedia(db:SQLiteDatabase,owner:String,pos:Int,media:List<MimiMedia>){
    for(m in media.distinctBy{it.kind}){
      val keys=arrayOf(owner,pos.toString(),m.kind)
      if(db.rawQuery("SELECT 1 FROM message_media WHERE owner=? AND pos=? AND kind=?",keys).use{it.moveToFirst()})continue
      db.insertOrThrow("message_media",null,ContentValues().apply{
        put("owner",owner);put("pos",pos);put("kind",m.kind);put("name",m.name);put("mime",m.mime);put("size",m.bytes.size)
      })
      var offset=0;var part=0
      while(offset<m.bytes.size){
        val end=minOf(offset+128_000,m.bytes.size)
        db.insertOrThrow("message_media_chunks",null,ContentValues().apply{
          put("owner",owner);put("pos",pos);put("kind",m.kind);put("part",part++);put("data",m.bytes.copyOfRange(offset,end))
        });offset=end
      }
    }
  }
  suspend fun mediaInfo(owner:String?=null,pos:Int=0,limit:Int=100):List<MimiMediaInfo> = mutex.withLock{
    val ownerFilter=if(owner==null)
        ""
      else
        " WHERE owner=? AND pos=?"
      val sql="SELECT owner,pos,kind,name,mime,size FROM message_media"+ownerFilter+" ORDER BY owner DESC,pos DESC,kind LIMIT "+limit.coerceIn(1,500)
    db().rawQuery(sql,if(owner==null)null else arrayOf(owner,pos.toString())).use{c->buildList{while(c.moveToNext())add(MimiMediaInfo(c.getString(0),c.getInt(1),c.getString(2),c.getString(3),c.getString(4),c.getInt(5)))}}
  }
  /** Chronological keyset pages; extracted text and PDF previews are not duplicate files. */
  suspend fun profileMediaPage(tab:Int,before:MimiMediaInfo?=null):List<MimiMediaInfo> = mutex.withLock{
    val type=when(tab){
      0->"(m.kind='image' OR m.kind GLOB 'image_[2-8]') AND NOT (m.kind='image' AND EXISTS(SELECT 1 FROM message_media x WHERE x.owner=m.owner AND x.pos=m.pos AND x.kind='file' AND x.mime='application/pdf'))"
      1->"(m.kind='file' OR (m.kind='text' AND NOT EXISTS(SELECT 1 FROM message_media x WHERE x.owner=m.owner AND x.pos=m.pos AND x.kind='file')))"
      3->"m.kind='voice'"
      else->return@withLock emptyList()
    }
    val cursor=if(before==null)"" else " AND (e.event_at,m.owner,m.pos,m.kind)<(CAST(? AS INTEGER),?,CAST(? AS INTEGER),?)"
    val args=before?.let{arrayOf(it.at.toString(),it.owner,it.position.toString(),it.kind)}
    val sql="SELECT m.owner,m.pos,m.kind,m.name,m.mime,m.size,e.event_at FROM message_events e INDEXED BY message_reply_order JOIN message_media m ON m.owner=e.owner AND m.pos=e.pos LEFT JOIN message_flags f ON f.owner=m.owner AND f.pos=m.pos AND f.role=0 WHERE e.role=0 AND COALESCE(f.hidden,0)=0 AND "+type+cursor+" ORDER BY e.event_at DESC,m.owner DESC,m.pos DESC,m.kind DESC LIMIT 60"
    db().rawQuery(sql,args).use{c->buildList{while(c.moveToNext())add(MimiMediaInfo(c.getString(0),c.getInt(1),c.getString(2),c.getString(3),c.getString(4),c.getInt(5),c.getLong(6)))}}
  }
  suspend fun mediaBytes(info:MimiMediaInfo):ByteArray=mutex.withLock{
    require(info.size in 1..(if(info.kind=="file"||info.kind=="video")MimiMessagePolicy.ORIGINAL_MAX else 4_000_000))
    val out=java.io.ByteArrayOutputStream(info.size)
    db().rawQuery("SELECT data FROM message_media_chunks WHERE owner=? AND pos=? AND kind=? ORDER BY part",arrayOf(info.owner,info.position.toString(),info.kind)).use{c->
      while(c.moveToNext()){val bytes=c.getBlob(0);check(out.size()+bytes.size<=info.size);out.write(bytes)}
    }
    out.toByteArray().also{check(it.size==info.size)}
  }
  suspend fun hiddenMessages():List<MimiMessageQuote> = mutex.withLock{
    val database=db()
    val refs=database.rawQuery("SELECT owner,pos,role FROM message_flags WHERE hidden=1 AND deleted=0 ORDER BY owner DESC,pos DESC LIMIT 100",null).use{c->buildList{while(c.moveToNext())add(MimiMessageRef(c.getString(0),c.getInt(1),c.getInt(2)!=0))}}
    refs.mapNotNull{quote(database,it)}
  }
  suspend fun replyQuote(owner:String):MimiMessageQuote?=mutex.withLock{
    val database=db()
    val ref=database.rawQuery("SELECT target_owner,target_pos,target_role FROM message_replies WHERE owner=?",arrayOf(owner)).use{c->
      if(c.moveToFirst())MimiMessageRef(c.getString(0),c.getInt(1),c.getInt(2)!=0)else null
    }
    ref?.let{quote(database,it)}
  }
  suspend fun workActivity(owner:String,position:Int):List<WorkEvent> = mutex.withLock{
    db().rawQuery("SELECT events FROM work_activity WHERE owner=? AND pos=?",arrayOf(owner,position.toString())).use{c->if(c.moveToFirst())WorkActivity.decode(c.getString(0))else emptyList()}
  }
  suspend fun readTurn(owner:String,position:Int):ChatTurn?=mutex.withLock{
    db().rawQuery("SELECT user_text,assistant_text,web_query FROM turns WHERE session_id=? AND position=?",arrayOf(owner,position.toString())).use{c->if(c.moveToFirst())ChatTurn(c.getString(0),c.getString(1),c.getString(2))else null}
  }
  private suspend fun recentContextRows(owner:String,budgetBytes:Int):List<TimelineRow> = mutex.withLock{
    val result=mutableListOf<TimelineRow>()
    var used=0L
    val sql="SELECT e.owner,e.pos,t.user_text,t.assistant_text,t.web_query,k.at,k.answered FROM message_events e INDEXED BY message_reply_order JOIN timeline_keys k ON k.owner=e.owner AND k.pos=e.pos JOIN turns t ON t.session_id=e.owner AND t.position=e.pos WHERE e.role=1 AND k.complete=1 AND e.owner<>? ORDER BY e.event_at DESC,e.owner DESC,e.pos DESC LIMIT 4096"
    db().rawQuery(sql,arrayOf(owner)).use{c->
      while(c.moveToNext()){
        val row=TimelineRow(c.getString(0),c.getInt(1),c.getString(2),c.getString(3),c.getString(4),c.getLong(5),true,c.getLong(6))
        if(!SessionRecall.searchable(row.turn())||row.user.startsWith("[Đính kèm]"))continue
        val cost=SessionContext.estimate(row.turn())*3
        if(used+cost>budgetBytes&&result.isNotEmpty())break
        result.add(row);used+=cost
        if(used>=budgetBytes)break
      }
    }
    result.asReversed()
  }
  suspend fun contextRows(owner:String,query:String,parent:String?,budgetBytes:Int=600_000):List<ChatTurn>{
    val budget=budgetBytes.coerceIn(48_000,1_200_000)
    // Retrieve recent completed replies by indexed completion order, then related evidence.
    val recent=recentContextRows(owner,budget*3/4)
    val related=mutex.withLock{
      val keys=SessionRecall.queryTerms(query,emptyList())
      if(keys.isEmpty())return@withLock emptyList<TimelineRow>()
      val database=db()
      val found=linkedMapOf<String,TimelineRow>()
      fun collect(match:String,limit:Int){
        val sql="SELECT k.owner,k.pos,t.user_text,t.assistant_text,t.web_query,k.at,k.answered FROM recall_index JOIN timeline_keys k ON k.owner=recall_index.session_id AND k.pos=CAST(recall_index.position AS INTEGER) JOIN turns t ON t.session_id=k.owner AND t.position=k.pos WHERE recall_index.terms MATCH ? AND k.owner<>? AND k.complete=1 ORDER BY k.at DESC LIMIT ?"
        database.rawQuery(sql,arrayOf(match,owner,limit.toString())).use{c->
          while(c.moveToNext()){
            val row=TimelineRow(c.getString(0),c.getInt(1),c.getString(2),c.getString(3),c.getString(4),c.getLong(5),true,c.getLong(6))
            found[row.key]=row
          }
        }
      }
      val quoted=keys.map(SessionRecall::ftsTerm)
      if(quoted.size>1)collect(quoted.joinToString(" AND "),32)
      for(term in quoted)collect(term,12)
      val words=keys.toSet()
      found.values.sortedWith(compareByDescending<TimelineRow>{SessionRecall.terms(it.user).intersect(words).size*3+SessionRecall.terms(it.answer).intersect(words).size}.thenByDescending{it.at}).take(36)
    }
    val parentRows=if(parent!=null&&parent!=owner)mutex.withLock{
      val database=db()
      val chain=linkedSetOf<String>()
      var cursor:String?=parent
      repeat(8){
        val current=cursor
        if(current!=null&&current!=owner&&chain.add(current)){
          cursor=database.rawQuery("SELECT parent FROM work_links WHERE owner=?",arrayOf(current)).use{c->if(c.moveToFirst())c.getString(0)else null}
        }
      }
      val result=mutableListOf<TimelineRow>()
      for(id in chain){
        database.rawQuery("SELECT k.owner,k.pos,t.user_text,t.assistant_text,t.web_query,k.at,k.answered FROM timeline_keys k JOIN turns t ON t.session_id=k.owner AND t.position=k.pos WHERE k.owner=? AND k.complete=1 ORDER BY k.pos DESC LIMIT 4",arrayOf(id)).use{c->
          while(c.moveToNext())result.add(TimelineRow(c.getString(0),c.getInt(1),c.getString(2),c.getString(3),c.getString(4),c.getLong(5),true,c.getLong(6)))
        }
      }
      result
    }else emptyList()
    return ContinuousTimeline.contextual(ContinuousTimeline.merge(recent,related,parentRows),query,parent,parentRows.map{it.owner}.toSet(),budget)
  }
  suspend fun compactContinuous()=mutex.withLock{
    val database=db()
    fun value(name:String)=database.rawQuery("SELECT value FROM meta WHERE name=?",arrayOf(name)).use{c->if(c.moveToFirst())c.getString(0)else ""}
    val through=value("timeline_through").toLongOrNull()?:0L
    val prior=value("timeline_digest")
    val remaining=database.rawQuery("SELECT COALESCE(SUM((length(CAST(t.user_text AS BLOB))+26)/3+(length(CAST(t.assistant_text AS BLOB))+26)/3),0) FROM timeline_commits c JOIN turns t ON t.session_id=c.owner AND t.position=c.position WHERE c.seq>?",arrayOf(through.toString())).use{c->c.moveToFirst();c.getLong(0)}
    if(remaining+SessionContext.estimate(prior)<SessionContext.COMPACT_AT)return@withLock
    val ids=mutableListOf<Long>();val turns=mutableListOf<ChatTurn>()
    var cost=SessionContext.estimate(prior)
    database.rawQuery("SELECT c.seq,t.user_text,t.assistant_text FROM timeline_commits c JOIN turns t ON t.session_id=c.owner AND t.position=c.position WHERE c.seq>? ORDER BY c.seq",arrayOf(through.toString())).use{c->
      while(c.moveToNext()){
        val turn=ChatTurn(c.getString(1),c.getString(2))
        val safe=SessionRecall.searchable(turn)&&com.hyperosplus.app.memory.MemoryPolicy.safe(turn.user)&&com.hyperosplus.app.memory.MemoryPolicy.safe(turn.assistant)
        val selected=if(safe)turn else ChatTurn("[Nội dung không dùng để nén]","[Giữ trong lịch sử gốc]")
        ids.add(c.getLong(0));turns.add(selected);cost+=SessionContext.estimate(selected)
        if(cost>=SessionContext.COMPACT_AT+SessionContext.KEEP_RECENT)break
      }
    }
    val digest=SessionContext.afterCompleted(turns,SessionDigest(0,prior))
    if(digest.through==0)return@withLock
    val checkpoint=ids[digest.through-1]
    database.beginTransaction()
    try{
      database.execSQL("INSERT OR REPLACE INTO meta(name,value) VALUES(?,?)",arrayOf("timeline_digest",digest.text))
      database.execSQL("INSERT OR REPLACE INTO meta(name,value) VALUES(?,?)",arrayOf("timeline_through",checkpoint.toString()))
      database.setTransactionSuccessful()
    }finally{database.endTransaction()}
  }
  suspend fun continuousDigest(query:String):String=mutex.withLock{
    val text=db().rawQuery("SELECT value FROM meta WHERE name='timeline_digest'",null).use{c->if(c.moveToFirst())c.getString(0)else ""}
    if(text.isBlank())return@withLock ""
    val keys=SessionRecall.terms(query)
    val blocks=text.split("\nLượt ")
    val selected=blocks.mapIndexed{i,b->Triple(i,b,SessionRecall.terms(b).intersect(keys).size)}
      .filter{it.third>0}.sortedByDescending{it.third}.take(12).sortedBy{it.first}
    selected.joinToString("\n"){it.second}.take(12_000)
  }
  suspend fun parentFor(owner:String):String?=mutex.withLock{
    db().rawQuery("SELECT parent FROM work_links WHERE owner=?",arrayOf(owner)).use{c->if(c.moveToFirst())c.getString(0).takeIf{it.isNotBlank()}else null}
  }
  suspend fun steeringInputs(owner:String):List<SteeringInput> = mutex.withLock{
    db().rawQuery("SELECT w.owner,w.question FROM work_links w JOIN task_journal j ON j.owner=w.owner WHERE w.parent=? AND w.mode=1 AND w.delivered=0 AND j.stage IN ('queued','running') ORDER BY w.created DESC LIMIT 12",arrayOf(owner)).use{c->
      val result=mutableListOf<SteeringInput>()
      var size=0
      while(c.moveToNext()){
        val q=c.getString(1)
        if(com.hyperosplus.app.memory.MemoryPolicy.safe(q)&&q.length<=1500&&size+q.length<=6000){
          result.add(SteeringInput(c.getString(0),q))
          size+=q.length
        }
      }
      result.asReversed()
    }
  }
  suspend fun steeringDelivered(owner:String):Boolean=mutex.withLock{
    db().rawQuery("SELECT delivered FROM work_links WHERE owner=? AND mode=1",arrayOf(owner)).use{c->c.moveToFirst()&&c.getInt(0)==1}
  }
  suspend fun additions(owner:String):String=mutex.withLock{
    db().rawQuery("SELECT w.question FROM work_links w JOIN task_journal j ON j.owner=w.owner WHERE w.parent=? AND j.stage IN ('queued','running') ORDER BY w.created DESC LIMIT 12",arrayOf(owner)).use{c->
      val lines=mutableListOf<String>()
      while(c.moveToNext()){
        val q=c.getString(0)
        if(com.hyperosplus.app.memory.MemoryPolicy.safe(q))lines.add(q.take(1000))
      }
      lines.asReversed().joinToString("\n").take(6000)
    }
  }
  suspend fun appendSystemReport(eventId:String,title:String,text:String,at:Long)=mutex.withLock{
    require(eventId.isNotBlank()&&text.isNotBlank()&&at>0)
    val database=db()
    val owner=ContinuousTimeline.eventOwner(eventId,at)
    database.beginTransaction()
    try{
      val receipt=database.insertWithOnConflict("timeline_receipts",null,ContentValues().apply{
        put("event_id",eventId);put("owner",owner)
      },SQLiteDatabase.CONFLICT_IGNORE)
      if(receipt!=-1L){
        val turn=ChatTurn("[Mimi chủ động] "+title.take(300),text)
        put(database,AgentWebConversation(id=owner,title="Mimi",titleLocked=true,updatedAt=at,turns=listOf(turn)))
      }
      database.setTransactionSuccessful()
    }finally{database.endTransaction()}
    timelineChanges.value=timelineChanges.value+1
  }
  suspend fun saveResearch(job:ResearchJob)=mutex.withLock{
    val db=db()
    db.insertWithOnConflict("research_jobs",null,ContentValues().apply{
      put("id",job.id);put("owner",job.owner);put("question",job.question);put("model",job.model);put("stage",job.stage)
      put("done",job.findings.size);put("total",job.queries.size);put("updated",job.updated);put("payload",DeepResearch.encode(job))
    },SQLiteDatabase.CONFLICT_REPLACE).also{check(it!=-1L)}
    Unit
  }
  suspend fun research(id:String):ResearchJob?=mutex.withLock{
    db().rawQuery("SELECT payload FROM research_jobs WHERE id=?",arrayOf(id)).use{c->if(c.moveToFirst())DeepResearch.decode(c.getString(0)) else null}
  }
  suspend fun researchJobs():List<ResearchSummary> = mutex.withLock{
    db().rawQuery("SELECT id,owner,question,model,stage,done,total FROM research_jobs ORDER BY updated DESC",null).use{c->
      buildList{while(c.moveToNext())add(ResearchSummary(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getInt(5),c.getInt(6)))}
    }
  }
  suspend fun forgetResearch(id:String)=mutex.withLock{db().delete("research_jobs","id=?",arrayOf(id));Unit}
  /** Commit recipe and remove the finished research checkpoint together, after its report is in chat. */
  suspend fun finishResearch(job:ResearchJob)=mutex.withLock{
    val db=db();db.beginTransaction()
    try{
      WorkflowSkills.learn(job)?.let{recipe->
        db.insertWithOnConflict("research_recipes",null,ContentValues().apply{
          put("id",recipe.id);put("owner",recipe.owner);put("question",recipe.question);put("normalized",WorkflowSkills.key(recipe.question))
          put("queries",WorkflowSkills.encode(recipe.queries));put("updated",recipe.updated)
        },SQLiteDatabase.CONFLICT_REPLACE).also{check(it!=-1L)}
      }
      db.delete("research_jobs","id=?",arrayOf(job.id));db.setTransactionSuccessful()
    }finally{db.endTransaction()}
  }
  suspend fun researchRecipe(question:String):ResearchRecipe?=mutex.withLock{
    val db=db()
    fun find(where:String,args:Array<String>):List<ResearchRecipe>{
      return db.rawQuery("SELECT id,owner,question,queries,updated FROM research_recipes WHERE "+where+" ORDER BY updated DESC LIMIT 40",args).use{c->
        buildList{while(c.moveToNext())add(ResearchRecipe(c.getString(0),c.getString(1),c.getString(2),WorkflowSkills.decode(c.getString(3)),c.getLong(4)))}
      }
    }
    val exact=find("normalized=?",arrayOf(WorkflowSkills.key(question))).firstOrNull()
    if(exact!=null)return@withLock exact
    val keys=SessionRecall.queryTerms(question,emptyList()).filter{it.length>=4&&it !in setOf("nghien","research","chuyen","deep")}
    if(keys.isEmpty())return@withLock null
    // Terms are normalized lexical words, supplied as bound parameters.
    find(keys.joinToString(" OR "){"normalized LIKE ?"},keys.map{"%"+it.replace("%","").replace("_","")+"%"}.toTypedArray())
      .firstOrNull{WorkflowSkills.related(it,question)}
  }
  suspend fun get(id:String):AgentWebConversation? = mutex.withLock{get(db(),id)}
  suspend fun load():List<AgentWebConversation> = mutex.withLock{val db=db();summaries(db).mapNotNull{get(db,it.id)}}
  suspend fun search(query:String):Set<String> = mutex.withLock{
    val db=db();val q=query.trim()
    if(q.isEmpty())return@withLock emptySet()
    val pattern="%"+q.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%"
    db.rawQuery("SELECT id FROM sessions WHERE title LIKE ? ESCAPE '\\' OR EXISTS(SELECT 1 FROM turns WHERE session_id=sessions.id AND (user_text LIKE ? ESCAPE '\\' OR assistant_text LIKE ? ESCAPE '\\'))",arrayOf(pattern,pattern,pattern)).use{c->buildSet{while(c.moveToNext())add(c.getString(0))}}
  }
  suspend fun recall(owner:String,query:String,current:List<ChatTurn>,force:Boolean=false):String = mutex.withLock{
    if(!force&&!SessionRecall.needed(query,current))return@withLock ""
    val keys=SessionRecall.queryTerms(query,current)
    if(keys.isEmpty())return@withLock ""
    val db=db();val hits=linkedMapOf<Pair<String,Int>,RecallHit>()
    fun collect(match:String,limit:Int){
      db.rawQuery("SELECT t.session_id,s.title,s.updated,t.position,t.user_text,t.assistant_text FROM recall_index JOIN turns t ON t.session_id=recall_index.session_id AND t.position=CAST(recall_index.position AS INTEGER) JOIN sessions s ON s.id=t.session_id WHERE recall_index.terms MATCH ? ORDER BY s.updated DESC,t.position DESC LIMIT ?",arrayOf(match,limit.toString())).use{c->
        while(c.moveToNext()){
          val id=c.getString(0);val pos=c.getInt(3)
          hits.putIfAbsent(id to pos,RecallHit(id,c.getString(1),c.getLong(2),pos,ChatTurn(c.getString(4),c.getString(5))))
        }
      }
    }
    val quoted=keys.map(SessionRecall::ftsTerm)
    if(quoted.size>1)collect(quoted.joinToString(" AND "),60)
    // Search each term independently so older exact facts are not crowded out by generic recent matches.
    quoted.forEach{collect(it,40)}
    SessionRecall.context(query,current,hits.values.toList())
  }
  suspend fun semanticCandidates(ns:String,owner:String,authorized:()->Boolean={true}):List<RecallCandidate> = mutex.withLock{
    if(!authorized())return@withLock emptyList()
    val database=db();val output=mutableListOf<RecallCandidate>();val skipped=mutableSetOf<Pair<String,Int>>()
    // Alternate older and recent rows, excluding rows already indexed or explicitly skipped.
    fun collect(order:String,limit:Int){
      database.rawQuery("SELECT t.session_id,t.position,t.user_text,t.assistant_text FROM turns t JOIN sessions s ON s.id=t.session_id WHERE NOT EXISTS(SELECT 1 FROM semantic_recall v WHERE v.session_id=t.session_id AND v.position=t.position AND v.namespace=?) ORDER BY s.updated "+order+",t.position "+order+" LIMIT 48",arrayOf(ns)).use{c->
        var added=0
        while(c.moveToNext()&&added<limit){
          val id=c.getString(0);val pos=c.getInt(1);if(output.any{it.session==id&&it.position==pos})continue
          val turn=ChatTurn(c.getString(2),c.getString(3))
          val candidate=HistorySemantic.candidate(id,pos,turn)
          if(candidate!=null){output.add(candidate);added++}
          else skipped.add(id to pos)
        }
      }
    }
    collect("DESC",5);collect("ASC",HistorySemantic.BATCH-output.size)
    if(!authorized())return@withLock emptyList()
    // Skip markers contain no turn content and are inserted after the read cursors close.
    database.beginTransaction()
    try{
      skipped.forEach{(id,pos)->database.insertWithOnConflict("semantic_recall",null,ContentValues().apply{
        put("session_id",id);put("position",pos);put("namespace",ns);put("fingerprint","");put("vector","")
      },SQLiteDatabase.CONFLICT_IGNORE)}
      database.setTransactionSuccessful()
    }finally{database.endTransaction()}
    output
  }
  suspend fun hasSemantic(ns:String,owner:String):Boolean=mutex.withLock{
    db().rawQuery("SELECT 1 FROM semantic_recall WHERE namespace=? AND vector<>'' LIMIT 1",arrayOf(ns)).use{it.moveToFirst()}
  }
  suspend fun saveSemantic(ns:String,rows:List<Pair<RecallCandidate,String>>,authorized:()->Boolean)=mutex.withLock{
    if(!authorized())return@withLock
    val database=db();database.beginTransaction()
    try{
      rows.forEach{(r,v)->
        require(com.hyperosplus.app.memory.MemoryVectors.valid(v))
        val unchanged=database.rawQuery("SELECT user_text,assistant_text FROM turns WHERE session_id=? AND position=?",arrayOf(r.session,r.position.toString())).use{c->
          c.moveToFirst()&&ProactivePolicy.hash(c.getString(0)+"\u0000"+c.getString(1))==r.fingerprint
        }
        if(unchanged)database.insertWithOnConflict("semantic_recall",null,ContentValues().apply{
          put("session_id",r.session);put("position",r.position);put("namespace",ns);put("fingerprint",r.fingerprint);put("vector",v)
        },SQLiteDatabase.CONFLICT_REPLACE)
      }
      database.setTransactionSuccessful()
    }finally{database.endTransaction()}
  }
  suspend fun clearSemantic()=mutex.withLock{db().delete("semantic_recall",null,null)}
  suspend fun semanticContext(ns:String,owner:String,queryVector:String,query:String):String=mutex.withLock{
    val database=db()
    val matches=database.rawQuery("SELECT session_id,position,fingerprint,vector FROM semantic_recall WHERE namespace=? AND vector<>''",arrayOf(ns)).use{c->
      HistorySemantic.rank(queryVector,sequence{while(c.moveToNext())yield(RecallVector(c.getString(0),c.getInt(1),c.getString(2),c.getString(3)))})
    }
    val keys=SessionRecall.terms(query)
    val out=mutableListOf<String>()
    for(m in matches){
      database.rawQuery("SELECT s.title,s.updated,t.user_text,t.assistant_text FROM turns t JOIN sessions s ON s.id=t.session_id WHERE t.session_id=? AND t.position=?",arrayOf(m.session,m.position.toString())).use{c->
        if(c.moveToFirst()){
          val turn=ChatTurn(c.getString(2),c.getString(3))
          if(HistorySemantic.candidate(m.session,m.position,turn)!=null){
            val title=c.getString(0).takeIf{com.hyperosplus.app.memory.MemoryPolicy.safe(it)}?.take(80)?:"Hội thoại cũ"
            out.add("Hội thoại: "+title+" · lượt "+(m.position+1)+" (khớp ngữ nghĩa, chưa xác minh)\nNgười dùng: "+SessionRecall.relevantExcerpt(turn.user,keys,650)+"\nTrợ lý cũ: "+SessionRecall.relevantExcerpt(turn.assistant,keys,1200))
          }
        }
      }
    }
    out.joinToString("\n\n").take(24_000)
  }
  suspend fun recentContinuation(owner:String):String=mutex.withLock{
    db().rawQuery("SELECT s.title,s.updated,t.position,t.user_text,t.assistant_text FROM turns t JOIN sessions s ON s.id=t.session_id WHERE t.session_id<>? ORDER BY s.updated DESC,t.position DESC LIMIT 12",arrayOf(owner)).use{c->
      val out=mutableListOf<String>()
      while(c.moveToNext()&&out.size<2){
        val turn=ChatTurn(c.getString(3),c.getString(4))
        if(!turn.user.startsWith("[")&&SessionRecall.searchable(turn)&&com.hyperosplus.app.memory.MemoryPolicy.safe(turn.user)&&com.hyperosplus.app.memory.MemoryPolicy.safe(turn.assistant)){
          val title=c.getString(0).takeIf{com.hyperosplus.app.memory.MemoryPolicy.safe(it)}?.take(80)?:"Hội thoại cũ"
          out.add("Hội thoại gần đây: "+title+" · lượt "+(c.getInt(2)+1)+"\nNgười dùng: "+turn.user.take(800)+"\nTrợ lý cũ: "+turn.assistant.takeLast(1500))
        }
      }
      out.joinToString("\n\n")
    }
  }
  private suspend fun mutate(block:(SQLiteDatabase)->Unit):List<AgentWebConversation> = mutex.withLock{
    val db=db();db.beginTransaction()
    try{block(db);db.setTransactionSuccessful()}finally{db.endTransaction()}
    timelineChanges.value=timelineChanges.value+1
    summaries(db)
  }
  suspend fun upsert(item:AgentWebConversation)=mutate{put(it,item)}
  /** Atomic commit of conversation, pending requests and completed request retirement. */
  suspend fun saveRuntime(item:AgentWebConversation,workingOnly:Boolean,tasks:List<TaskCheckpoint>,finishedId:String?,parent:String?=null,steer:Boolean=false,deliveredInputs:List<String> = emptyList(),activityPosition:Int=-1,events:List<WorkEvent> = emptyList(),replyRef:MimiMessageRef?=null,media:List<MimiMedia> = emptyList(),mediaPosition:Int=0)=mutate{db->
    if(workingOnly)working(db,item) else put(db,item)
    if(media.isNotEmpty())saveMedia(db,item.id,mediaPosition,media)
    if(parent!=null&&parent!=item.id){
      val question=tasks.firstOrNull()?.question.orEmpty()
      if(question.isNotBlank())db.insertWithOnConflict("work_links",null,ContentValues().apply{
        put("owner",item.id);put("parent",parent);put("question",question);put("created",ContinuousTimeline.time(item.id,item.updatedAt));put("mode",if(steer)1 else 0)
      },SQLiteDatabase.CONFLICT_IGNORE)
    }
    if(replyRef!=null&&replyRef.owner!=item.id&&db.rawQuery("SELECT 1 FROM message_events WHERE owner=? AND pos=? AND role=?",arrayOf(replyRef.owner,replyRef.position.toString(),if(replyRef.assistant)"1" else "0")).use{it.moveToFirst()}){
      db.insertWithOnConflict("message_replies",null,ContentValues().apply{
        put("owner",item.id);put("target_owner",replyRef.owner);put("target_pos",replyRef.position);put("target_role",if(replyRef.assistant)1 else 0)
      },SQLiteDatabase.CONFLICT_IGNORE)
    }
    for(task in tasks){
      require(task.owner==item.id)
      val values=ContentValues().apply{
        put("owner",task.owner);put("question",task.question);put("kind",task.kind);put("stage",task.stage)
        put("model",task.model);put("endpoint",task.endpoint);put("web",if(task.web)1 else 0)
        put("notified",if(task.notified)1 else 0);put("updated",System.currentTimeMillis())
      }
      if(db.update("task_journal",values,"id=? AND owner=?",arrayOf(task.id,task.owner))==0){
        values.put("id",task.id);db.insertOrThrow("task_journal",null,values)
      }
    }
    if(activityPosition>=0&&events.isNotEmpty())db.insertWithOnConflict("work_activity",null,ContentValues().apply{
      put("owner",item.id);put("pos",activityPosition);put("events",WorkActivity.encode(events))
    },SQLiteDatabase.CONFLICT_REPLACE)
    finishedId?.let{
      db.delete("task_journal","id=? AND owner=?",arrayOf(it,item.id))
      for(child in deliveredInputs.distinct())db.execSQL("UPDATE work_links SET delivered=1 WHERE owner=? AND parent=? AND mode=1",arrayOf(child,item.id))
    }
  }
  suspend fun taskJournal():List<TaskCheckpoint> = mutex.withLock{
    db().rawQuery("SELECT id,owner,question,kind,stage,model,endpoint,web,notified FROM task_journal ORDER BY updated",null).use{c->
      buildList{while(c.moveToNext())add(TaskCheckpoint(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getString(6),c.getInt(7)!=0,c.getInt(8)!=0))}
    }
  }
  suspend fun graphNotes(id:String,owner:String):String=mutex.withLock{
    db().rawQuery("SELECT notes FROM task_journal WHERE id=? AND owner=? AND kind='graph'",arrayOf(id,owner)).use{c->if(c.moveToFirst())c.getString(0) else ""}
  }
  suspend fun checkpointGraph(id:String,owner:String,notes:String)=mutex.withLock{
    require(notes.length<=AgentGraph.MAX_CHECKPOINT)
    check(db().update("task_journal",ContentValues().apply{put("notes",notes);put("updated",System.currentTimeMillis())},"id=? AND owner=? AND kind='graph'",arrayOf(id,owner))==1)
  }
  suspend fun browserNotes(id:String,owner:String):String=mutex.withLock{
    db().rawQuery("SELECT notes FROM task_journal WHERE id=? AND owner=? AND kind='browser-agent'",arrayOf(id,owner)).use{c->if(c.moveToFirst())c.getString(0) else ""}
  }
  suspend fun checkpointBrowser(id:String,owner:String,notes:String)=mutex.withLock{
    require(notes.length<=BrowserAgent.MAX_CHECKPOINT)
    check(db().update("task_journal",ContentValues().apply{put("notes",notes);put("updated",System.currentTimeMillis())},"id=? AND owner=? AND kind='browser-agent'",arrayOf(id,owner))==1)
  }
  suspend fun skillNotes(id:String,owner:String):String=mutex.withLock{
    db().rawQuery("SELECT notes FROM task_journal WHERE id=? AND owner=? AND kind='skill'",arrayOf(id,owner)).use{c->if(c.moveToFirst())c.getString(0) else ""}
  }
  suspend fun checkpointSkill(id:String,owner:String,notes:String)=mutex.withLock{
    require(notes.length<=GeneralSkillEngine.MAX_NOTES)
    check(db().update("task_journal",ContentValues().apply{put("notes",notes);put("updated",System.currentTimeMillis())},"id=? AND owner=? AND kind='skill'",arrayOf(id,owner))==1)
  }
  suspend fun markTaskNotified(id:String,owner:String)=mutex.withLock{
    db().update("task_journal",ContentValues().apply{put("notified",1)},"id=? AND owner=?",arrayOf(id,owner));Unit
  }
  suspend fun forgetTask(id:String,owner:String)=mutex.withLock{db().delete("task_journal","id=? AND owner=?",arrayOf(id,owner));Unit}
  /** Draft/partial checkpoints need not scan or reindex unchanged historical turns. */
  suspend fun updateWorkingState(item:AgentWebConversation)=mutate{db->working(db,item)}
  private fun working(db:SQLiteDatabase,item:AgentWebConversation){
    val values=ContentValues().apply{
      put("draft",item.draft);put("active_user",item.activeUser);put("active_answer",item.activeAnswer)
      put("updated",item.updatedAt);put("queued_text",JSONArray(item.queued).toString())
    }
    check(db.update("sessions",values,"id=?",arrayOf(item.id))==1){"Session missing"}
    db.update("sessions",ContentValues().apply{put("title",item.title)},"id=? AND locked=0",arrayOf(item.id))
  }
  suspend fun remove(id:String)=mutate{it.delete("recall_index","session_id=?",arrayOf(id));it.delete("sessions","id=?",arrayOf(id));timelineInvalidations.value=timelineInvalidations.value+1}
  suspend fun clear()=mutate{it.delete("recall_index",null,null);it.delete("sessions",null,null);timelineInvalidations.value=timelineInvalidations.value+1}
  suspend fun rename(id:String,title:String)=mutate{db->
    val clean=title.trim().take(80)
    if(clean.isNotEmpty())db.update("sessions",ContentValues().apply{put("title",clean);put("locked",1);put("updated",System.currentTimeMillis())},"id=?",arrayOf(id))
  }
  suspend fun setPinned(id:String,pinned:Boolean)=mutate{it.update("sessions",ContentValues().apply{put("pinned",if(pinned)1 else 0);put("updated",System.currentTimeMillis())},"id=?",arrayOf(id))}
  fun close(){helper.close()}
}
