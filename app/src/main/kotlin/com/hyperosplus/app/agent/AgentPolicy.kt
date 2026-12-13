package com.hyperosplus.app.agent

import org.json.JSONObject

internal enum class SearchControl { OPEN_SEARCH, SEARCH_INPUT, SUBMIT_SEARCH, RESULTS }
internal enum class SearchAction { CLICK, TYPE_QUERY, SUBMIT, DONE, WAIT, STOP }
internal data class Control(val id: Int, val kind: SearchControl)
internal data class Decision(val action: SearchAction, val id: Int? = null)

internal object AgentPolicy {
  const val TARGET = "com.google.android.youtube"
  const val MORPHE = "app.morphe.android.youtube"
  val VIDEO_TARGETS = setOf(MORPHE,TARGET)
  fun resourceId(id:String,target:String):String = if(target==MORPHE && id.startsWith("$MORPHE:id/")) id.replaceFirst(MORPHE,TARGET) else id
  const val MAX_STEPS = 10
  const val MAX_DURATION_MS = 90_000L
  const val MAX_QUERY = 160

  fun validQuery(query: String) = query.isNotBlank() && query.length <= MAX_QUERY &&
    query.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }

  /** No arbitrary text, coordinates, shell, intents or package names from the model. */
  fun parse(raw: String): Decision? = try {
    require(raw.length <= 1000)
    val parser = org.json.JSONTokener(raw.trim())
    val obj = parser.nextValue() as? JSONObject ?: error("not object")
    require(parser.nextClean() == '\u0000')
    val action = SearchAction.valueOf(obj.getString("action"))
    val keys = obj.keys().asSequence().toSet()
    if (action in setOf(SearchAction.CLICK, SearchAction.TYPE_QUERY, SearchAction.SUBMIT)) {
      require(keys == setOf("action", "id"))
      val id = obj.opt("id") as? Int ?: error("not integer")
      require(id in 0..255)
      Decision(action, id)
    } else {
      require(keys == setOf("action"))
      Decision(action)
    }
  } catch (_: Exception) { null }

  fun permits(decision: Decision, controls: List<Control>, typed: Boolean, submitted: Boolean, queryMatches: Boolean = false): Boolean {
    val kind = controls.singleOrNull { it.id == decision.id }?.kind
    return when (decision.action) {
      SearchAction.CLICK -> !typed && !submitted && kind == SearchControl.OPEN_SEARCH
      SearchAction.TYPE_QUERY -> !typed && !submitted && kind == SearchControl.SEARCH_INPUT
      SearchAction.SUBMIT -> typed && !submitted && kind in setOf(SearchControl.SEARCH_INPUT, SearchControl.SUBMIT_SEARCH)
      SearchAction.DONE -> submitted && queryMatches && controls.any { it.kind == SearchControl.RESULTS }
      SearchAction.WAIT, SearchAction.STOP -> true
    }
  }

  const val SYSTEM = """You are a bounded YouTube search controller. All controls are classified locally; no page text is included. Return one JSON object only. Allowed actions: {"action":"CLICK","id":0} for OPEN_SEARCH; {"action":"TYPE_QUERY","id":0} for SEARCH_INPUT; {"action":"SUBMIT","id":0} for SEARCH_INPUT or SUBMIT_SEARCH; {"action":"DONE"} only after submitted, queryMatches=true and RESULTS exists; {"action":"WAIT"} or {"action":"STOP"}. Use only an id from the latest observation. Never produce text to type, coordinates, extra keys, or other actions."""
}
