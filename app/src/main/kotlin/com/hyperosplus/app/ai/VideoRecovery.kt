package com.hyperosplus.app.ai

import android.content.Context
import androidx.core.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** No credentials or signed URLs are persisted. A record exists before the paid POST. */
internal data class VideoJob(val id:String,val owner:String,val question:String,val origin:String,
  val created:Long,val task:String="",val terminal:String=""){
  val artifact get()=LocalArtifact(id,CreativeKind.VIDEO)
  val canQuery get()=task.isNotBlank()&&terminal.isBlank()
}
internal object VideoRecovery {
  private fun dir(ctx:Context)=File(ctx.noBackupFilesDir,"video_jobs").apply{mkdirs()}
  private fun record(ctx:Context,id:String):AtomicFile{
    require(UUID.fromString(id).toString()==id)
    return AtomicFile(File(dir(ctx),"$id.json"))
  }
  fun validTask(value:String)=Regex("[A-Za-z0-9_-]{8,100}").matches(value)
  fun save(ctx:Context,job:VideoJob){
    require(job.task.isBlank()||validTask(job.task))
    val file=record(ctx,job.id)
    val out=file.startWrite()
    try{
      out.write(JSONObject().put("id",job.id).put("owner",job.owner).put("question",job.question)
        .put("origin",job.origin).put("created",job.created).put("task",job.task)
        .put("terminal",job.terminal).toString().toByteArray(Charsets.UTF_8))
      file.finishWrite(out)
    }catch(e:Exception){file.failWrite(out);throw e}
  }
  fun list(ctx:Context):List<VideoJob> =
    dir(ctx).listFiles().orEmpty().mapNotNull{file->
      val id=file.name.removeSuffix(".bak").removeSuffix(".json")
      if(runCatching{UUID.fromString(id).toString()==id}.getOrDefault(false))id else null
    }.distinct().map{ id->
      val o=JSONObject(record(ctx,id).openRead().use{DashScopeClient.readBounded(it,64_000)}.toString(Charsets.UTF_8))
      require(o.getString("id")==id)
      VideoJob(id,o.getString("owner"),o.getString("question"),o.getString("origin"),o.getLong("created"),
        o.optString("task"),o.optString("terminal")).also{require(it.task.isBlank()||validTask(it.task))}
    }.sortedByDescending{it.created}
  fun forget(ctx:Context,id:String){val file=record(ctx,id);file.delete();check(!file.baseFile.exists())}
}
