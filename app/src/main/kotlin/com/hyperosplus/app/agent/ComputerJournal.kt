package com.hyperosplus.app.agent

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class ComputerTask(
  val id:String=UUID.randomUUID().toString(),val owner:String,val goal:String,val packages:List<String>,
  val query:String,val vision:Boolean,val model:String,val endpoint:String,val visionModel:String="",
  val index:Int=0,val steps:Int=0,val pending:String="",val log:List<String> = emptyList(),
  val phase:String="paused",val status:String="Chưa chạy",val result:String="",val scoped:Boolean=false
)
internal object ComputerSession{
  val state=MutableStateFlow<ComputerTask?>(null)
  val storageError=MutableStateFlow(false)
  private var loaded=false
  /** Main-thread callers only. Never start an action if the durable pre-action record fails. */
  fun restore(ctx:Context){
    if(loaded)return
    loaded=true
    try{
      state.value=ComputerJournal.read(ctx)?.let{t->
        if(t.phase=="done")t.copy(status="Đã kết thúc. Nội dung màn hình không lưu trong checkpoint.")
        else t.copy(phase="paused",status=if(t.pending.isNotBlank())"Bước trước chưa xác định kết quả. Kiểm tra màn hình trước khi tiếp tục." else "Tiến độ đã lưu. Cần bạn tiếp tục.")
      }
    }catch(_:Exception){storageError.value=true;loaded=false}
  }
  fun save(ctx:Context,task:ComputerTask):Boolean=try{
    ComputerJournal.write(ctx,task);state.value=task;storageError.value=false;loaded=true;true
  }catch(_:Exception){storageError.value=true;false}
  fun discard(ctx:Context):Boolean=try{
    ComputerJournal.remove(ctx);state.value=null;storageError.value=false;loaded=true;true
  }catch(_:Exception){storageError.value=true;false}
}

internal object ComputerJournal{
  private const val ALIAS="mimi_computer_journal_v1"
  private const val LIMIT=64_000
  private fun file(ctx:Context)=AtomicFile(File(ctx.applicationContext.noBackupFilesDir,"mimi_computer_journal.bin"))
  private fun key(create:Boolean):SecretKey{
    val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    (store.getKey(ALIAS,null) as? SecretKey)?.let{return it}
    check(create)
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run{
      init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
      generateKey()
    }
  }
  internal fun encode(t:ComputerTask):ByteArray=JSONObject().put("version",1).put("id",t.id).put("owner",t.owner)
    .put("goal",t.goal).put("packages",JSONArray(t.packages)).put("query",t.query).put("vision",t.vision)
    .put("model",t.model).put("endpoint",t.endpoint).put("visionModel",t.visionModel).put("index",t.index).put("steps",t.steps)
    .put("pending",t.pending).put("log",JSONArray(t.log.takeLast(ComputerPolicy.MAX_STEPS+4)))
    .put("phase",t.phase).put("scoped",t.scoped).toString().toByteArray(Charsets.UTF_8).also{require(it.size<=LIMIT)}
  internal fun decode(bytes:ByteArray):ComputerTask{
    require(bytes.size<=LIMIT)
    val o=JSONObject(bytes.toString(Charsets.UTF_8));require(o.getInt("version")==1)
    val p=o.getJSONArray("packages");require(p.length() in 1..ComputerPolicy.MAX_APPS)
    val scoped=o.optBoolean("scoped",false)
    val packages=List(p.length()){p.getString(it)};require(packages.distinct().size==packages.size&&packages.all{if(scoped)ComputerPolicy.validPackage(it) else it in ComputerPolicy.apps})
    val logs=o.getJSONArray("log");require(logs.length()<=ComputerPolicy.MAX_STEPS+4)
    val t=ComputerTask(o.getString("id"),o.getString("owner"),o.getString("goal"),packages,o.getString("query"),o.getBoolean("vision"),
      o.getString("model"),o.getString("endpoint"),o.optString("visionModel",""),o.getInt("index"),o.getInt("steps"),o.getString("pending"),
      List(logs.length()){logs.getString(it).take(180)},o.getString("phase"),scoped=scoped)
    require(UUID.fromString(t.id).toString()==t.id&&t.owner.length in 1..100&&ComputerPolicy.validGoal(t.goal)&&ComputerPolicy.validQuery(t.query))
    require(t.index in packages.indices&&t.steps in 0..ComputerPolicy.MAX_STEPS&&t.pending.length<=180&&t.phase in setOf("paused","running","done"))
    require(com.hyperosplus.app.ai.AiPolicy.validModel(t.model)&&com.hyperosplus.app.ai.AiPolicy.endpoint(t.endpoint)!=null)
    require(!t.vision||com.hyperosplus.app.ai.AiPolicy.validModel(t.visionModel))
    return t
  }
  fun read(ctx:Context):ComputerTask?{
    val atomic=file(ctx)
    val encrypted=try{atomic.openRead().use{com.hyperosplus.app.ai.DashScopeClient.readBounded(it,LIMIT+64)}}catch(e:java.io.FileNotFoundException){
      if(atomic.baseFile.exists())throw e else return null
    }
    require(encrypted.size>29&&encrypted[0]==1.toByte())
    val cipher=Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,encrypted.copyOfRange(1,13)))
    val clear=cipher.doFinal(encrypted,13,encrypted.size-13)
    return try{decode(clear)}finally{clear.fill(0)}
  }
  fun write(ctx:Context,t:ComputerTask){
    val clear=encode(t);val cipher=Cipher.getInstance("AES/GCM/NoPadding")
    val data=try{cipher.init(Cipher.ENCRYPT_MODE,key(true));require(cipher.iv.size==12);byteArrayOf(1)+cipher.iv+cipher.doFinal(clear)}finally{clear.fill(0)}
    val atomic=file(ctx);val out=atomic.startWrite()
    try{out.write(data);atomic.finishWrite(out)}catch(e:Exception){atomic.failWrite(out);throw e}
  }
  fun remove(ctx:Context){val atomic=file(ctx);atomic.delete();check(!atomic.baseFile.exists())}
}
