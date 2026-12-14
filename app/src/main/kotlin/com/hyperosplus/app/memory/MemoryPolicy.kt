package com.hyperosplus.app.memory

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

internal enum class MemoryKind(val label: String) {
  PERSONAL("Cá nhân"), KNOWLEDGE("Kiến thức"), EPISODE("Trải nghiệm"),
  TASK("Công việc"), DEVICE("Thiết bị")
}
internal data class MemoryEntry(
  val id: String = UUID.randomUUID().toString(), val kind: MemoryKind, val topic: String,
  val text: String, val evidence: String, val source: String, val updatedAt: Long,
  val manual: Boolean = false, val vector: String? = null
)
internal data class MemoryState(val enabled: Boolean = false, val automatic: Boolean = false,
  val revision: Long = 0, val entries: List<MemoryEntry> = emptyList(), val learnKnowledge: Boolean = false, val semantic: Boolean = false)

internal object MemoryPolicy {
  // Legacy v1 file decoding only; the SQLite repository does not use this as a storage ceiling.
  const val LEGACY_MAX_ENTRIES = 180
  const val MAX_INPUT = 6000
  const val MAX_CONTEXT = 16_000
  const val RETRIEVAL_LIMIT = 32
  const val MAX_BYTES = 1_500_000
  private val secrets = Regex("(?i)(\\b(?:otp|password|passcode|api[ _-]?key|seed phrase|private key|access token|refresh token|bearer|credit card|bank account)\\b|sk-[a-z0-9_-]{8,}|mật khẩu|mã xác (minh|thực)|mã khôi phục|số thẻ|số tài khoản|chẩn đoán|bệnh án|hiv|cccd|căn cước|hộ chiếu|\\b[0-9]{9,19}\\b)")
  private val injection = Regex("(?i)(ignore (all |previous |prior )?instructions|system prompt|developer message|bỏ qua (mọi |các )?(chỉ thị|hướng dẫn)|<\\/?system>|<\\/?assistant>)")
  fun safe(value: String) = value.isNotBlank() && !secrets.containsMatchIn(value) &&
    !injection.containsMatchIn(value) && value.none { it == '\u0000' || Character.getType(it) == Character.FORMAT.toInt() }
  fun normalize(value: String): String = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").replace('đ','d').replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
  private val stop = setOf("toi","ban","cua","cho","mot","nhung","cac","voi","nay","la","va","the","how","the","and","for","that","this","what","can","you")
  internal fun words(value: String) = normalize(value).split(' ').filter { it.length >= 2 && it !in stop }.toSet()
  fun valid(entry: MemoryEntry): Boolean =
    entry.id.length in 1..64 && entry.topic.length in 1..80 && entry.text.length in 1..600 &&
      entry.evidence.length <= 600 && entry.source.length in 1..100 &&
      safe(entry.topic) && safe(entry.text) && (entry.evidence.isEmpty() || safe(entry.evidence)) &&
      (entry.vector == null || MemoryVectors.valid(entry.vector))
  fun candidates(raw: String, user: String, source: String, now: Long, assistant: String = ""): List<MemoryEntry> {
    if (raw.length > 10_000 || user.length > MAX_INPUT || !safe(user)) return emptyList()
    return try {
      val tok = org.json.JSONTokener(raw.trim())
      val obj = tok.nextValue() as? JSONObject ?: return emptyList()
      if (tok.nextClean() != '\u0000' || obj.keys().asSequence().toSet() != setOf("memories")) return emptyList()
      val list = obj.getJSONArray("memories")
      if (list.length() > 5) return emptyList()
      (0 until list.length()).mapNotNull { i ->
        val item = list.optJSONObject(i) ?: return@mapNotNull null
        val keys = item.keys().asSequence().toSet()
        if (keys != setOf("kind","topic","text","evidence") && keys != setOf("kind","topic","text","evidence","origin")) return@mapNotNull null
        val origin = item.optString("origin","user")
        if (origin !in setOf("user","assistant")) return@mapNotNull null
        val kind = runCatching { MemoryKind.valueOf(item.getString("kind")) }.getOrNull() ?: return@mapNotNull null
        val topic = (item.opt("topic") as? String)?.trim() ?: return@mapNotNull null
        val text = (item.opt("text") as? String)?.trim() ?: return@mapNotNull null
        val evidence = (item.opt("evidence") as? String)?.trim() ?: return@mapNotNull null
        // Assistant knowledge is optional and always tentative, never a user fact.
        val tentative = origin == "assistant"
        if (tentative && (kind != MemoryKind.KNOWLEDGE || !safe(assistant))) return@mapNotNull null
        val quoted = if (tentative) assistant else user
        if (evidence.length !in 8..600 || !quoted.contains(evidence) || !safe(text)) return@mapNotNull null
        MemoryEntry(kind = kind, topic = topic, text = evidence, evidence = evidence,
          source = if (tentative) "ai:$source" else source, updatedAt = now).takeIf(::valid)
      }
    } catch (_: Exception) { emptyList() }
  }

  fun merge(old: List<MemoryEntry>, incoming: List<MemoryEntry>): List<MemoryEntry> {
    // Preserve distinct statements, including older versions, rather than overwriting a whole topic.
    val result=old.associateByTo(linkedMapOf()){it.id}
    val exact=old.associateByTo(mutableMapOf()){Triple(it.kind,normalize(it.topic),normalize(it.text))}
    val trustedByTopic=old.filter{it.manual||!it.source.startsWith("ai:")}.groupBy{it.kind to normalize(it.topic)}
    for(item in incoming.filter(::valid)){
      val key=Triple(item.kind,normalize(item.topic),normalize(item.text))
      val topic=item.kind to normalize(item.topic)
      val same=exact[key]
      val existing=trustedByTopic[topic].orEmpty()
      if(same!=null){
        if((!same.manual||item.manual)&&(!item.source.startsWith("ai:")||same.source.startsWith("ai:"))&&item.updatedAt>=same.updatedAt){
          val replacement=item.copy(id=same.id,vector=item.vector?:same.vector)
          result[same.id]=replacement
          exact[key]=replacement
        }
      }else{
        if(!item.manual&&existing.any{it.manual})continue
        if(item.source.startsWith("ai:")&&existing.any{!it.source.startsWith("ai:")})continue
        result[item.id]=item
        exact[key]=item
      }
    }
    return result.values.sortedWith(compareByDescending<MemoryEntry>{it.manual}.thenByDescending{it.updatedAt})
  }

  internal fun taskQuery(query:String)=Regex("(?i)(việc|công việc|tiến độ|deadline|task|pending|lịch|nhắc|kế hoạch)").containsMatchIn(query)
  internal fun profileQuery(query:String)=Regex("(?i)(sở thích|thói quen|về tôi|about me|preference|thiết bị của tôi|nhớ gì về tôi)").containsMatchIn(query)
  fun retrieve(entries: List<MemoryEntry>, query: String, vector: String? = null): List<MemoryEntry> {
    val terms=words(query.take(MAX_INPUT))
    val tasks=taskQuery(query)
    val profile=profileQuery(query)
    return entries.filter(::valid).map { entry ->
      val topicHits = words(entry.topic).intersect(terms).size
      val hits = words(entry.text).intersect(terms).size
      val score = 4 * topicHits + 2 * hits +
        (if (profile && entry.kind in setOf(MemoryKind.PERSONAL,MemoryKind.DEVICE)) 4 else 0) +
        (if (tasks && entry.kind in setOf(MemoryKind.TASK,MemoryKind.EPISODE)) 3 else 0)
      val similarity = if (vector != null && entry.vector != null) MemoryVectors.cosine(vector,entry.vector) else 0.0
      entry to (score.toDouble() + if (similarity >= 0.42) 8.0 * similarity else 0.0)
    }.filter { it.second > 0 }
      .sortedWith(compareByDescending<Pair<MemoryEntry,Double>> { it.second }.thenByDescending { it.first.manual }.thenByDescending { it.first.updatedAt })
      .take(RETRIEVAL_LIMIT).map { it.first }
  }

  fun context(entries: List<MemoryEntry>, query: String, vector: String? = null): String {
    val out = StringBuilder()
    retrieve(entries, query,vector).forEach { entry ->
      val line = JSONObject().put("kind",entry.kind.name).put("topic",entry.topic).put("statement",entry.text).put("origin",when {
        entry.manual -> "user_saved"; entry.source.startsWith("ai:") -> "AI_UNVERIFIED";
        entry.evidence.isNotBlank() -> "user_statement"; else -> "local_operation_at_recorded_time"
      }).put("updatedAt",java.time.Instant.ofEpochMilli(entry.updatedAt).toString()).toString()+"\n"
      if (out.length + line.length <= MAX_CONTEXT) out.append(line)
    }
    return out.toString()
  }
}

internal object MemoryCodec {
  fun encode(state: MemoryState): ByteArray {
    val items = JSONArray()
    state.entries.forEach { e -> items.put(JSONObject().put("id",e.id).put("kind",e.kind.name)
      .put("topic",e.topic).put("text",e.text).put("evidence",e.evidence).put("source",e.source)
      .put("updatedAt",e.updatedAt).put("manual",e.manual).put("vector",e.vector ?: JSONObject.NULL)) }
    return JSONObject().put("version",1).put("enabled",state.enabled).put("automatic",state.automatic)
      .put("revision",state.revision).put("learnKnowledge",state.learnKnowledge).put("semantic",state.semantic).put("items",items).toString().toByteArray(Charsets.UTF_8)
      .also { require(it.size <= MemoryPolicy.MAX_BYTES) }
  }
  fun decode(bytes: ByteArray): MemoryState {
    require(bytes.size <= MemoryPolicy.MAX_BYTES)
    val obj = JSONObject(bytes.toString(Charsets.UTF_8))
    require(obj.getInt("version")==1)
    val items = obj.getJSONArray("items")
    require(items.length() <= MemoryPolicy.LEGACY_MAX_ENTRIES)
    val entries = (0 until items.length()).map { i ->
      val e = items.getJSONObject(i)
      MemoryEntry(e.getString("id"), MemoryKind.valueOf(e.getString("kind")), e.getString("topic"),
        e.getString("text"),e.getString("evidence"),e.getString("source"),e.getLong("updatedAt"),e.getBoolean("manual"),
        if(e.isNull("vector")) null else e.getString("vector"))
        .also { require(MemoryPolicy.valid(it)) }
    }
    require(entries.map { it.id }.distinct().size == entries.size)
    val enabled = obj.getBoolean("enabled")
    return MemoryState(enabled, enabled && obj.getBoolean("automatic"),obj.getLong("revision"),entries,enabled && obj.optBoolean("learnKnowledge",false),enabled && obj.optBoolean("semantic",false))
  }
}
