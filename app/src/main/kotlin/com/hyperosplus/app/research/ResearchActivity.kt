package com.hyperosplus.app.research

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.hyperosplus.app.ai.AppCatalog
import com.hyperosplus.app.ai.AppEntry
import com.hyperosplus.app.ai.CredentialVault
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.OffsetDateTime

class ResearchActivity : ComponentActivity() {
  private var goal by mutableStateOf("")
  private var notes by mutableStateOf("")
  private var model by mutableStateOf("qwen4-max")
  private var result by mutableStateOf<ResearchResult?>(null)
  private var status by mutableStateOf("")
  private var busy by mutableStateOf(false)
  private var job: Job? = null
  private var mapQuery by mutableStateOf("")
  private var apps by mutableStateOf<List<AppEntry>>(emptyList())
  private var filter by mutableStateOf("Morphe")
  private var eventProposals by mutableStateOf<List<com.hyperosplus.app.cloud.EventProposal>>(emptyList())
  private var chosenEvents by mutableStateOf<Set<Int>>(emptySet())
  private var title by mutableStateOf("")
  private var start by mutableStateOf(OffsetDateTime.now().plusHours(1).withNano(0).toString())
  private var end by mutableStateOf(OffsetDateTime.now().plusHours(2).withNano(0).toString())
  private val pdfPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
    val snapshot = result
    if (uri != null && snapshot != null && !busy) {
      busy = true
      job = lifecycleScope.launch {
        try { ReportPdf.write(this@ResearchActivity, uri, goal.take(200), snapshot.text, snapshot.sources); status = "Đã ghi PDF vào vị trí bạn chọn." }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { status = "Không ghi được PDF; kiểm tra tệp đã chọn." }
        finally { busy = false }
      }
    }
  }
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    enableEdgeToEdge()
    setContent { HyperOSPlusTheme { Screen() } }
  }
  override fun onResume() {
    super.onResume()
    apps = runCatching { AppCatalog.list(this) }.getOrDefault(emptyList())
  }
  private fun research() {
    if (busy || goal.isBlank()) return
    val config = CredentialVault(this).load() ?: run { status = "Lưu cấu hình DashScope mã hóa trong Cài đặt AI."; return }
    val task = goal.trim(); val inputNotes = notes; val selectedModel = model.trim()
    result = null; eventProposals = emptyList(); chosenEvents = emptySet(); busy = true; status = "Đang nghiên cứu web..."
    job = lifecycleScope.launch {
      try {
        result = ResearchClient.search(config, selectedModel, task, inputNotes)
        status = "Đã nhận kết quả cùng danh sách nguồn từ API. Cần đối chiếu giờ, giá và tuyến đường."
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { status = "Không có kết quả web có nguồn xác minh. Kiểm tra model Responses, endpoint và quyền web search." }
      finally { busy = false }
    }
  }
  private fun proposeEvents() {
    val report = result ?: return
    if (busy) return
    val config = CredentialVault(this).load() ?: run { status = "Lưu cấu hình DashScope trước."; return }
    busy = true; eventProposals = emptyList(); chosenEvents = emptySet()
    job = lifecycleScope.launch {
      try {
        val proposed = com.hyperosplus.app.cloud.EventProposals.extract(config, report.text)
        eventProposals = proposed.orEmpty()
        status = if (proposed == null) "AI trả lịch không hợp lệ." else if (proposed.isEmpty()) "Chưa có đủ ngày, giờ bắt đầu/kết thúc và múi giờ rõ ràng." else "Đã đề xuất ${proposed.size} sự kiện. Chọn những lịch muốn tạo."
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { status = "Không tạo được đề xuất lịch." }
      finally { busy = false }
    }
  }
  private fun open(uri: Uri) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure { status = "Không có ứng dụng mở liên kết." }
  }
  @Composable private fun Screen() {
    Scaffold { padding ->
      Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = { finish() }) { Text("Quay lại") }
        Text("Nghiên cứu & thực hiện", style = MaterialTheme.typography.headlineMedium)
        Text("Đặt một mục tiêu: nghiên cứu du lịch, so sánh địa điểm, lên lịch hoặc chuẩn bị báo cáo.")
        OutlinedTextField(goal, { goal = it.take(4000) }, enabled = !busy, label = { Text("Mục tiêu") }, minLines = 3, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(notes, { notes = it.take(8000) }, enabled = !busy, label = { Text("Ghi chú / thông tin đã kiểm tra") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(model, { model = it.take(100) }, enabled = !busy, label = { Text("DashScope Responses model") }, modifier = Modifier.fillMaxWidth())
        Text("Gửi mục tiêu và ghi chú tới DashScope. Web search có thể tính phí. Chưa đọc video hoặc Maps trực tiếp.", style = MaterialTheme.typography.bodySmall)
        Button(enabled = !busy && goal.isNotBlank(), onClick = ::research, modifier = Modifier.fillMaxWidth()) { Text("Nghiên cứu web và lập phương án") }
        if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); OutlinedButton(onClick = { job?.cancel(); status = "Đã yêu cầu hủy. API có thể vẫn tính phí." }) { Text("Dừng") } }
        result?.let { report ->
          Text("Kết quả nghiên cứu", style = MaterialTheme.typography.titleLarge)
          SelectionContainer { Text(report.text) }
          Text("Nguồn do API trả về", style = MaterialTheme.typography.titleMedium)
          report.sources.forEach { source ->
            TextButton(onClick = { if (ResearchPolicy.validUrl(source.url)) open(Uri.parse(source.url)) }) { Text(source.title + "\n" + source.url, maxLines = 3) }
          }
          Button(enabled = !busy, onClick = { pdfPicker.launch("HyperOS-AI-report.pdf") }) { Text("Xuất PDF kèm nguồn") }
          OutlinedButton(enabled = !busy, onClick = ::proposeEvents) { Text("AI đề xuất các sự kiện từ lịch trình") }
          eventProposals.forEachIndexed { index, event ->
            Row(Modifier.fillMaxWidth()) {
              Checkbox(checked = index in chosenEvents, enabled = !busy, onCheckedChange = { selected ->
                chosenEvents = if (selected) chosenEvents + index else chosenEvents - index
              })
              Column(Modifier.weight(1f)) { Text(event.title); Text(event.start + " – " + event.end, style = MaterialTheme.typography.bodySmall) }
            }
          }
          if (eventProposals.isNotEmpty()) Button(enabled = !busy && chosenEvents.isNotEmpty(), onClick = {
            val selected = eventProposals.filterIndexed { index, _ -> index in chosenEvents }
            startActivity(Intent(this@ResearchActivity, com.hyperosplus.app.cloud.CloudActivity::class.java)
              .putExtra("event_batch", com.hyperosplus.app.cloud.EventProposals.encode(selected)))
          }) { Text("Duyệt ${chosenEvents.size} sự kiện trên lịch cloud") }
        }
        HorizontalDivider()
        Text("Kiểm tra địa điểm", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(mapQuery, { mapQuery = it.take(300) }, label = { Text("Tên địa điểm / địa chỉ") }, modifier = Modifier.fillMaxWidth())
        OutlinedButton(enabled = mapQuery.isNotBlank(), onClick = {
          open(Uri.Builder().scheme("https").authority("www.google.com").path("/maps/search/")
            .appendQueryParameter("api", "1").appendQueryParameter("query", mapQuery).build())
        }) { Text("Mở Google Maps") }
        Text("Morphe / TikTok / ứng dụng video", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(filter, { filter = it.take(100) }, label = { Text("Tìm app trên máy") }, modifier = Modifier.fillMaxWidth())
        if (filter.isNotBlank()) apps.filter { it.label.contains(filter, true) || it.component.substringBefore('/').contains(filter, true) }.take(10).forEach { entry ->
          OutlinedButton(onClick = { if (!AppCatalog.launch(this@ResearchActivity, entry.component)) status = "Không mở được app." },
            modifier = Modifier.fillMaxWidth()) { Text(entry.label + " · " + entry.component.substringBefore('/')) }
        }
        Text("Kiểm tra video/bản đồ trong app bạn chọn rồi bổ sung ghi chú. Chưa tự xem video hoặc trích xuất nhận xét.", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Text("Đưa vào lịch", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(title, { title = it.take(200) }, label = { Text("Tiêu đề sự kiện") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(start, { start = it.take(40) }, label = { Text("Bắt đầu ISO 8601") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(end, { end = it.take(40) }, label = { Text("Kết thúc ISO 8601") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = !busy && com.hyperosplus.app.cloud.CloudPolicy.validEvent(title, start, end), onClick = {
          startActivity(Intent(this@ResearchActivity, com.hyperosplus.app.cloud.CloudActivity::class.java)
            .putExtra("title", title).putExtra("start", start).putExtra("end", end))
        }) { Text("Duyệt trên lịch Google / Outlook") }
        if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary)
      }
    }
  }
}
