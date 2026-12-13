package com.hyperosplus.app.ai

import android.content.Context
import androidx.core.util.AtomicFile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

internal const val AGENTWEB_MAX_CONVERSATIONS = 50
internal const val AGENTWEB_MAX_TURNS = 20
private const val MAX_HISTORY_BYTES = 2_000_000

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
)

internal object AgentWebHistoryCodec {
  fun encode(items: List<AgentWebConversation>): String {
    val array = JSONArray()
    items.forEach { item ->
      val turns = JSONArray()
      item.turns.takeLast(AGENTWEB_MAX_TURNS).forEach { turn ->
        turns.put(JSONObject().put("user", turn.user.take(AiPolicy.MAX_TEXT))
          .put("assistant", turn.assistant.take(32_000)))
      }
      array.put(JSONObject()
        .put("id", item.id).put("title", item.title.take(80))
        .put("titleLocked", item.titleLocked).put("pinned", item.pinned)
        .put("updatedAt", item.updatedAt).put("draft", item.draft.take(AiPolicy.MAX_TEXT))
        .put("activeUser", item.activeUser.take(AiPolicy.MAX_TEXT))
        .put("activeAnswer", item.activeAnswer.take(32_000)).put("turns", turns))
    }
    return JSONObject().put("version", 1).put("items", array).toString()
  }

  fun decode(value: String): List<AgentWebConversation> {
    val root = JSONObject(value)
    require(root.getInt("version") == 1)
    val array = root.getJSONArray("items")
    val ids = mutableSetOf<String>()
    val result = mutableListOf<AgentWebConversation>()
    for (index in 0 until minOf(array.length(), AGENTWEB_MAX_CONVERSATIONS)) {
      val item = array.getJSONObject(index)
      val id = item.getString("id")
      if (id.isBlank() || id.length > 64 || !ids.add(id)) continue
      val turns = mutableListOf<ChatTurn>()
      val encodedTurns = item.optJSONArray("turns") ?: JSONArray()
      for (turnIndex in 0 until minOf(encodedTurns.length(), AGENTWEB_MAX_TURNS)) {
        val turn = encodedTurns.getJSONObject(turnIndex)
        turns.add(ChatTurn(turn.optString("user").take(AiPolicy.MAX_TEXT),
          turn.optString("assistant").take(32_000)))
      }
      result.add(AgentWebConversation(
        id = id, title = item.optString("title", "New chat").ifBlank { "New chat" }.take(80),
        titleLocked = item.optBoolean("titleLocked"), pinned = item.optBoolean("pinned"),
        updatedAt = item.optLong("updatedAt"), draft = item.optString("draft").take(AiPolicy.MAX_TEXT),
        turns = turns, activeUser = item.optString("activeUser").take(AiPolicy.MAX_TEXT),
        activeAnswer = item.optString("activeAnswer").take(32_000)))
    }
    return result.sortedAgentWeb()
  }
}

internal fun List<AgentWebConversation>.sortedAgentWeb() = sortedWith(
  compareByDescending<AgentWebConversation> { it.pinned }.thenByDescending { it.updatedAt })

internal class AgentWebHistoryStore(context: Context) {
  private val file = AtomicFile(File(context.applicationContext.filesDir, "agentweb_history.json"))
  private val mutex = Mutex()
  private var cached: List<AgentWebConversation>? = null

  suspend fun load(): List<AgentWebConversation> = mutex.withLock { current() }

  suspend fun upsert(item: AgentWebConversation): List<AgentWebConversation> = mutate { items ->
    (items.filterNot { it.id == item.id } + item.copy(turns = item.turns.takeLast(AGENTWEB_MAX_TURNS)))
      .sortedAgentWeb().take(AGENTWEB_MAX_CONVERSATIONS)
  }

  suspend fun remove(id: String): List<AgentWebConversation> = mutate { items -> items.filterNot { it.id == id } }

  suspend fun clear(): List<AgentWebConversation> = mutate { emptyList() }

  suspend fun rename(id: String, title: String): List<AgentWebConversation> = mutate { items ->
    val clean = title.trim().take(80)
    if (clean.isEmpty()) return@mutate items
    items.map { if (it.id == id) it.copy(title = clean, titleLocked = true, updatedAt = System.currentTimeMillis()) else it }.sortedAgentWeb()
  }

  suspend fun setPinned(id: String, pinned: Boolean): List<AgentWebConversation> = mutate { items ->
    items.map { if (it.id == id) it.copy(pinned = pinned, updatedAt = System.currentTimeMillis()) else it }.sortedAgentWeb()
  }

  private suspend fun mutate(transform: (List<AgentWebConversation>) -> List<AgentWebConversation>) = mutex.withLock {
    val next = transform(current())
    write(next)
    cached = next
    next
  }

  private fun current(): List<AgentWebConversation> = cached ?: run {
    val loaded = runCatching {
      if (!file.baseFile.exists()) emptyList()
      else file.openRead().use { input ->
        val bytes = DashScopeClient.readBounded(input, MAX_HISTORY_BYTES)
        AgentWebHistoryCodec.decode(bytes.toString(Charsets.UTF_8))
      }
    }.getOrDefault(emptyList())
    cached = loaded
    loaded
  }

  private fun write(items: List<AgentWebConversation>) {
    val bytes = AgentWebHistoryCodec.encode(items).toByteArray(Charsets.UTF_8)
    require(bytes.size <= MAX_HISTORY_BYTES)
    var output: FileOutputStream? = null
    try {
      output = file.startWrite()
      output.write(bytes)
      file.finishWrite(output)
    } catch (error: Exception) {
      output?.let(file::failWrite)
      throw error
    }
  }
}
