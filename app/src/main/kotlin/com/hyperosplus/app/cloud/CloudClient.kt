package com.hyperosplus.app.cloud

import android.net.Uri
import android.text.Html
import android.util.Base64
import com.hyperosplus.app.ai.DashScopeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONObject
import java.net.URL
import java.time.OffsetDateTime
import javax.net.ssl.HttpsURLConnection

internal enum class Provider { GOOGLE, MICROSOFT }
internal class CloudCredential(val provider: Provider, val token: String, val account: String = "")
internal data class MailRow(val id: String, val subject: String, val sender: String, val snippet: String)
internal data class MailDetail(val id: String, val subject: String, val recipient: String, val body: String,
  val threadId: String = "", val messageId: String = "")
internal data class ChatRow(val id: String, val title: String)
internal data class ChatDetail(val id: String, val target: String, val text: String)
internal class CloudFailure(message: String) : Exception(message)

internal object CloudPolicy {
  val googleScopes = listOf("https://www.googleapis.com/auth/gmail.readonly",
    "https://www.googleapis.com/auth/gmail.send", "https://www.googleapis.com/auth/calendar.events")
  val microsoftMailScopes = listOf("User.Read", "Mail.Read", "Mail.Send", "Calendars.ReadWrite")
  val microsoftTeamsScopes = listOf("User.Read", "Chat.Read", "ChatMessage.Send")
  fun email(raw: String): String? {
    val value = raw.trim()
    if (value.any(Char::isISOControl) || value.length > 320) return null
    val candidate = if ('<' in value || '>' in value) {
      val match = Regex("^[^<>]*<([^<>]+)>$").matchEntire(value) ?: return null
      match.groupValues[1]
    } else value
    return candidate.takeIf { Regex("[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,63}").matches(it) }
  }
  fun messageId(value: String) = value.length <= 500 && Regex("<[^<>\\s]+>").matches(value)
  fun safeHeader(value: String) = value.length <= 500 && value.none(Char::isISOControl)
  fun validBody(value: String) = value.isNotBlank() && value.length <= 4000 && '\u0000' !in value
  fun validEvent(title: String, start: String, end: String): Boolean =
    title.isNotBlank() && title.length <= 200 && title.none(Char::isISOControl) &&
      com.hyperosplus.app.ai.AiPolicy.validCalendar(start, end)
}

internal object CloudClient {
  private const val GMAIL = "https://gmail.googleapis.com/gmail/v1/users/me"
  private const val CAL = "https://www.googleapis.com/calendar/v3"
  private const val GRAPH = "https://graph.microsoft.com/v1.0"
  private fun part(value: String): String {
    require(value.isNotBlank() && value.length <= 600 && value.none(Char::isISOControl))
    return Uri.encode(value)
  }
  private fun endpoint(credential: CloudCredential, google: String, graph: String) =
    if (credential.provider == Provider.GOOGLE) google else graph
  private suspend fun request(c: CloudCredential, url: String, payload: JSONObject? = null): JSONObject =
    runInterruptible(Dispatchers.IO) {
      val allowed = if (c.provider == Provider.GOOGLE) url.startsWith("$GMAIL/") || url.startsWith("$CAL/")
        else url.startsWith("$GRAPH/")
      require(allowed && c.token.length in 10..20000 && c.token.none { it.code !in 33..126 })
      val connection = URL(url).openConnection() as HttpsURLConnection
      try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("Authorization", "Bearer ${c.token}")
        connection.setRequestProperty("Accept", "application/json")
        if (c.provider == Provider.MICROSOFT) connection.setRequestProperty("Prefer", "outlook.body-content-type=\"text\"")
        if (payload != null) {
          connection.requestMethod = "POST"; connection.doOutput = true
          connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
          val bytes = payload.toString().toByteArray(Charsets.UTF_8)
          connection.setFixedLengthStreamingMode(bytes.size)
          connection.outputStream.use { it.write(bytes) }
        }
        val status = connection.responseCode
        if (status !in 200..299) throw CloudFailure("API HTTP $status. Kiểm tra quyền, tài khoản và đăng nhập lại nếu cần.")
        if (status == 202 || status == 204) JSONObject() else {
          val bytes = connection.inputStream.use { DashScopeClient.readBounded(it, 1_500_000) }
          if (bytes.isEmpty()) JSONObject() else JSONObject(bytes.toString(Charsets.UTF_8))
        }
      } finally { connection.disconnect() }
    }

  suspend fun identity(c: CloudCredential): String {
    val obj = request(c, endpoint(c, "$GMAIL/profile", "$GRAPH/me?\$select=mail,userPrincipalName,displayName"))
    return if (c.provider == Provider.GOOGLE) obj.optString("emailAddress").takeIf { it.isNotBlank() } ?: error("Missing identity")
    else obj.optString("mail").takeUnless { it.isBlank() || it == "null" }
      ?: obj.optString("userPrincipalName").takeIf { it.isNotBlank() } ?: error("Missing identity")
  }

  private fun objects(obj: JSONObject, key: String, cap: Int): List<JSONObject> {
    val a = obj.optJSONArray(key) ?: return emptyList()
    return (0 until minOf(a.length(), cap)).mapNotNull { a.optJSONObject(it) }
  }
  private fun headers(payload: JSONObject): Map<String, String> = objects(payload, "headers", 100)
    .groupBy { it.optString("name").lowercase() }
    .mapNotNull { (name, values) -> values.singleOrNull()?.let { name to it.optString("value") } }.toMap()
  private fun graphAddress(obj: JSONObject?) = obj?.optJSONObject("emailAddress")?.optString("address").orEmpty()

  suspend fun mail(c: CloudCredential): List<MailRow> {
    if (c.provider == Provider.GOOGLE) {
      val list = request(c, "$GMAIL/messages?maxResults=10&q=" + Uri.encode("in:inbox"))
      return objects(list, "messages", 10).map { item ->
        val id = item.getString("id")
        val obj = request(c, "$GMAIL/messages/${part(id)}?format=metadata&metadataHeaders=Subject&metadataHeaders=From")
        val h = headers(obj.optJSONObject("payload") ?: JSONObject())
        MailRow(id, h["subject"].orEmpty().take(200), h["from"].orEmpty().take(200), obj.optString("snippet").take(300))
      }
    }
    val list = request(c, "$GRAPH/me/mailFolders/inbox/messages?\$top=10&\$select=id,subject,from,bodyPreview")
    return objects(list, "value", 10).map {
      MailRow(it.getString("id"), it.optString("subject").take(200), graphAddress(it.optJSONObject("from")), it.optString("bodyPreview").take(300))
    }
  }

  private fun plain(payload: JSONObject, depth: Int = 0): String {
    if (depth > 8) return ""
    if (payload.optString("mimeType") == "text/plain") {
      val data = payload.optJSONObject("body")?.optString("data").orEmpty()
      if (data.length <= 100_000 && data.isNotBlank()) return runCatching {
        Base64.decode(data, Base64.URL_SAFE).toString(Charsets.UTF_8).take(12000)
      }.getOrDefault("")
    }
    return objects(payload, "parts", 30).asSequence().map { plain(it, depth + 1) }
      .firstOrNull { it.isNotBlank() }.orEmpty()
  }
  suspend fun detail(c: CloudCredential, id: String): MailDetail {
    if (c.provider == Provider.GOOGLE) {
      val obj = request(c, "$GMAIL/messages/${part(id)}?format=full")
      val payload = obj.getJSONObject("payload")
      val h = headers(payload)
      val recipient = CloudPolicy.email(h["reply-to"] ?: h["from"].orEmpty()).orEmpty()
      val body = plain(payload).ifBlank { "[Chỉ đoạn trích; không có phần plain text]\n" + obj.optString("snippet") }
      return MailDetail(id, h["subject"].orEmpty().take(500), recipient, body.take(12000),
        obj.optString("threadId"), h["message-id"].orEmpty())
    }
    val obj = request(c, "$GRAPH/me/messages/${part(id)}?\$select=id,subject,from,replyTo,body,bodyPreview")
    val replies = obj.optJSONArray("replyTo")
    val target = when {
      replies == null || replies.length() == 0 -> graphAddress(obj.optJSONObject("from"))
      replies.length() == 1 -> graphAddress(replies.optJSONObject(0))
      else -> ""
    }
    val body = obj.optJSONObject("body")
    val content = body?.optString("content").orEmpty()
    val plain = if (body?.optString("contentType")?.equals("html", true) == true)
      Html.fromHtml(content.take(50000), Html.FROM_HTML_MODE_LEGACY).toString() else content
    return MailDetail(id, obj.optString("subject").take(500), CloudPolicy.email(target).orEmpty(),
      plain.ifBlank { obj.optString("bodyPreview") }.take(12000))
  }
  fun canReply(c: CloudCredential, item: MailDetail): Boolean =
    CloudPolicy.email(item.recipient) == item.recipient && CloudPolicy.safeHeader(item.subject) &&
      (c.provider == Provider.MICROSOFT || (item.threadId.isNotBlank() && CloudPolicy.messageId(item.messageId)))
  suspend fun reply(c: CloudCredential, item: MailDetail, draft: String) {
    require(canReply(c, item) && CloudPolicy.validBody(draft))
    // Re-read target before sending; no model-provided address, ID or recipients.
    val fresh = detail(c, item.id)
    require(fresh.recipient == item.recipient && fresh.subject == item.subject &&
      fresh.threadId == item.threadId && fresh.messageId == item.messageId)
    if (c.provider == Provider.MICROSOFT) {
      request(c, "$GRAPH/me/messages/${part(item.id)}/reply", JSONObject().put("comment", draft))
      return
    }
    val subject = item.subject
    val encodedSubject = if (subject.all { it.code in 32..126 }) subject
      else "=?UTF-8?B?" + Base64.encodeToString(subject.toByteArray(Charsets.UTF_8), Base64.NO_WRAP) + "?="
    val body = Base64.encodeToString(draft.toByteArray(Charsets.UTF_8), Base64.CRLF)
    val raw = "To: ${item.recipient}\r\nSubject: $encodedSubject\r\nIn-Reply-To: ${item.messageId}\r\nReferences: ${item.messageId}\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n$body"
    request(c, "$GMAIL/messages/send", JSONObject().put("threadId", item.threadId)
      .put("raw", Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)))
  }
  suspend fun chats(c: CloudCredential): List<ChatRow> {
    require(c.provider == Provider.MICROSOFT)
    return objects(request(c, "$GRAPH/me/chats?\$top=10"), "value", 10).map {
      ChatRow(it.getString("id"), it.optString("topic").takeUnless { s -> s.isBlank() || s == "null" } ?: "Chat ${it.optString("chatType")}")
    }
  }
  suspend fun chatDetail(c: CloudCredential, row: ChatRow): ChatDetail {
    require(c.provider == Provider.MICROSOFT)
    val base = "$GRAPH/chats/${part(row.id)}"
    val memberResult = request(c, "$base/members")
    require(!memberResult.has("@odata.nextLink"))
    val members = objects(memberResult, "value", 50).map { it.optString("displayName").take(100) }
    require(members.isNotEmpty() && members.all { it.isNotBlank() } && memberResult.optJSONArray("value")?.length() == members.size)
    val messages = objects(request(c, "$base/messages?\$top=10"), "value", 10).asReversed().map {
      val who = it.optJSONObject("from")?.optJSONObject("user")?.optString("displayName").orEmpty()
      val body = it.optJSONObject("body")?.optString("content").orEmpty()
      "$who: " + Html.fromHtml(body.take(10000), Html.FROM_HTML_MODE_LEGACY).toString().take(1200)
    }
    return ChatDetail(row.id, row.title + " · " + members.sorted().joinToString(", "), messages.joinToString("\n").take(12000))
  }
  suspend fun sendChat(c: CloudCredential, row: ChatRow, detail: ChatDetail, draft: String) {
    require(c.provider == Provider.MICROSOFT && row.id == detail.id && CloudPolicy.validBody(draft))
    require(chatDetail(c, row).target == detail.target)
    request(c, "$GRAPH/chats/${part(row.id)}/messages", JSONObject().put("body",
      JSONObject().put("contentType", "text").put("content", draft)))
  }
  suspend fun calendar(c: CloudCredential, title: String, start: String, end: String) {
    require(CloudPolicy.validEvent(title, start, end))
    val from = OffsetDateTime.parse(start)
    val to = OffsetDateTime.parse(end)
    val body = if (c.provider == Provider.GOOGLE) JSONObject().put("summary", title)
      .put("start", JSONObject().put("dateTime", from.toString()))
      .put("end", JSONObject().put("dateTime", to.toString()))
    else JSONObject().put("subject", title)
      .put("start", JSONObject().put("dateTime", from.toInstant().toString().removeSuffix("Z")).put("timeZone", "UTC"))
      .put("end", JSONObject().put("dateTime", to.toInstant().toString().removeSuffix("Z")).put("timeZone", "UTC"))
    request(c, endpoint(c, "$CAL/calendars/primary/events?sendUpdates=none", "$GRAPH/me/events"), body)
  }
}
