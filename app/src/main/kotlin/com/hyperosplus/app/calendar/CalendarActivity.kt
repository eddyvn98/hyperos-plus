package com.hyperosplus.app.calendar

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import com.hyperosplus.app.ai.AgentSettingsTopBar
import com.hyperosplus.app.ai.AgentSettingsGroup
import com.hyperosplus.app.ai.AgentSettingValue
import com.hyperosplus.app.ai.SettingsDivider
import java.time.format.DateTimeFormatter
import com.hyperosplus.app.memory.MemoryEngine
import com.hyperosplus.app.memory.MemoryKind
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.OffsetDateTime

class CalendarActivity : ComponentActivity() {
  private data class Target(val id: Long, val name: String, val account: String)
  private var loading by mutableStateOf(false)
  private var calendars by mutableStateOf<List<Target>>(emptyList())
  private var selected by mutableStateOf<Target?>(null)
  private var title by mutableStateOf("")
  private var start by mutableStateOf("")
  private var end by mutableStateOf("")
  private var status by mutableStateOf("")
  private var confirm by mutableStateOf(false)
  private var busy by mutableStateOf(false)
  private var saved by mutableStateOf(false)
  private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { load() }
  private fun granted() = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR).all {
    ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
  }
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    title = intent.getStringExtra("title").orEmpty().take(200)
    val now = OffsetDateTime.now().plusHours(1).withSecond(0).withNano(0)
    start = intent.getStringExtra("start")?.take(40) ?: now.toString()
    end = intent.getStringExtra("end")?.take(40) ?: now.plusHours(1).toString()
    setContent { HyperOSPlusTheme { Screen() } }
    load()
  }
  private fun query(): List<Target> {
    if (!granted()) return emptyList()
    val result = mutableListOf<Target>()
    contentResolver.query(Calendars.CONTENT_URI,
      arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME),
      "${Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${Calendars.VISIBLE} = ?",
      arrayOf(Calendars.CAL_ACCESS_CONTRIBUTOR.toString(), "1"), null)?.use { c ->
      while (c.moveToNext() && result.size < 100) result.add(Target(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty()))
    }
    return result
  }
  private fun load() {
    if (!granted()||loading) return
    loading=true
    lifecycleScope.launch {
      calendars = withContext(Dispatchers.IO) { runCatching { query() }.getOrDefault(emptyList()) }
      selected = calendars.firstOrNull { it.id == selected?.id } ?: calendars.singleOrNull()
      loading=false
      if (calendars.isEmpty()) status = "Không có lịch ghi được. Kiểm tra tài khoản đồng bộ Android."
    }
  }
  private fun dates(): Pair<OffsetDateTime, OffsetDateTime>? = runCatching {
    val a = OffsetDateTime.parse(start); val b = OffsetDateTime.parse(end)
    require(a.year in 2000..2100 && b.year in 2000..2100 && b.toInstant().isAfter(a.toInstant()))
    a to b
  }.getOrNull()
  private fun save() {
    confirm = false
    if (busy || saved || !granted()) return
    val target = selected ?: return
    val pair = dates() ?: return
    val name = title.trim().takeIf { it.isNotBlank() && it.length <= 200 } ?: return
    busy = true
    lifecycleScope.launch {
      val revision = MemoryEngine.revision(this@CalendarActivity)
      val uri = withContext(Dispatchers.IO) {
        runCatching {
          if (query().none { it == target }) return@runCatching null
          val values = ContentValues().apply {
            put(Events.CALENDAR_ID, target.id)
            put(Events.TITLE, name)
            put(Events.DTSTART, pair.first.toInstant().toEpochMilli())
            put(Events.DTEND, pair.second.toInstant().toEpochMilli())
            put(Events.EVENT_TIMEZONE, pair.first.offset.id)
          }
          contentResolver.insert(Events.CONTENT_URI, values)
        }.getOrNull()
      }
      saved = uri != null
      status = if (saved) "Đã tạo sự kiện trên lịch Android. Đồng bộ lên máy chủ chưa được xác minh." else "Không tạo được lịch. Kiểm tra quyền và tài khoản."
      busy = false
      if (saved && revision >= 0) MemoryEngine.record(this@CalendarActivity,MemoryKind.EPISODE,
        "Lịch: "+name.take(55)+" "+pair.first.toLocalDate(),
        "Đã tạo sự kiện Android: $name, "+pair.first+" đến "+pair.second+". Chưa xác minh đồng bộ cloud.", "operation:calendar",revision)
    }
  }
  private fun editDate(isStart:Boolean,date:Boolean){
    if(busy||saved)return
    val current=runCatching{OffsetDateTime.parse(if(isStart)start else end)}.getOrElse{OffsetDateTime.now()}
    fun update(value:OffsetDateTime){if(isStart)start=value.toString()else end=value.toString()}
    if(date)DatePickerDialog(this,{_,y,m,d->update(current.withDayOfMonth(1).withYear(y).withMonth(m+1).withDayOfMonth(d))},current.year,current.monthValue-1,current.dayOfMonth).show()
    else TimePickerDialog(this,{_,h,m->update(current.withHour(h).withMinute(m).withSecond(0).withNano(0))},current.hour,current.minute,true).show()
  }
  private fun displayDate(value:String,pattern:String)=runCatching{OffsetDateTime.parse(value).format(DateTimeFormatter.ofPattern(pattern))}.getOrDefault("Chọn lại")
  @Composable private fun Screen() {
    var chooseCalendar by remember{mutableStateOf(false)}
    Scaffold(topBar={AgentSettingsTopBar("Tạo lịch"){finish()}}) { padding ->
      Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Chọn lịch sẽ lưu sự kiện. Không gửi lời mời.",style=MaterialTheme.typography.bodySmall)
        if (!granted()) Button(onClick = { permissions.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) }) { Text("Cho phép truy cập lịch") }
        else {
          if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
          else if(calendars.isEmpty())TextButton(onClick=::load){Text("Tải lại danh sách lịch")}
          else Box{
            AgentSettingsGroup{AgentSettingValue("Lịch",selected?.let{it.name+" · "+it.account}?:"Chọn",!busy&&!saved){chooseCalendar=true}}
            DropdownMenu(chooseCalendar,{chooseCalendar=false}){
              calendars.forEach{target->DropdownMenuItem(text={Text(target.name+" · "+target.account)},onClick={selected=target;chooseCalendar=false})}
            }
          }
        }
        OutlinedTextField(title, { title = it.take(200) }, enabled = !busy && !saved, label = { Text("Tiêu đề") }, modifier = Modifier.fillMaxWidth())
        AgentSettingsGroup{
          AgentSettingValue("Ngày bắt đầu",displayDate(start,"dd/MM/yyyy"),!busy&&!saved){editDate(true,true)}
          SettingsDivider();AgentSettingValue("Giờ bắt đầu",displayDate(start,"HH:mm XXX"),!busy&&!saved){editDate(true,false)}
          SettingsDivider();AgentSettingValue("Ngày kết thúc",displayDate(end,"dd/MM/yyyy"),!busy&&!saved){editDate(false,true)}
          SettingsDivider();AgentSettingValue("Giờ kết thúc",displayDate(end,"HH:mm XXX"),!busy&&!saved){editDate(false,false)}
        }
        if(dates()==null)Text("Giờ kết thúc phải sau giờ bắt đầu.",color=MaterialTheme.colorScheme.error)
        Button(enabled = !busy && !saved && selected != null && dates() != null && title.isNotBlank() && granted(), onClick = { confirm = true }) { Text("Tạo sự kiện") }
        if (status.isNotBlank()) Text(status)
        if(saved)Button(onClick={finish()},modifier=Modifier.fillMaxWidth()){Text("Xong")}
      }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Xác nhận tạo lịch") },
      text = { Text("${selected?.name} · ${selected?.account}\n$title\n${displayDate(start,"dd/MM/yyyy HH:mm XXX")} – ${displayDate(end,"dd/MM/yyyy HH:mm XXX")}") },
      confirmButton = { TextButton(onClick = ::save) { Text("Tạo") } },
      dismissButton = { TextButton(onClick = { confirm = false }) { Text("Hủy") } })
  }
}
