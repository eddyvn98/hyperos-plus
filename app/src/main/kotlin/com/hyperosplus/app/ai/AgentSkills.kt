package com.hyperosplus.app.ai

import android.content.Context

internal enum class AgentSkill(val id: String, val title: String, val description: String, val modeName: String) {
  SCREEN("screen", "Màn hình và tài liệu", "Ảnh, PDF từng trang, DOCX và XLSX; chỉ gửi khi bạn xác nhận.", "SCREEN"),
  TEXT("text", "Văn bản", "Dịch, tóm tắt, viết lại và sửa chính tả.", "TEXT"),
  VOICE("voice", "Giọng nói", "Ghi âm tối đa 30 giây và nhận dạng bằng DashScope.", "VOICE"),
  SEARCH("search", "Tìm kiếm local", "Tìm ứng dụng và nội dung trong tài liệu đã chọn trên máy.", "SEARCH"),
  PHONE("phone", "Phone Agent", "Tự mở app rõ ràng; điều hướng nhiều bước theo phạm vi đã duyệt; xác nhận nhắc việc và bản nháp.", "AGENT"),
  COMPUTER("computer", "Thao tác ứng dụng", "Computer Use: duyệt phạm vi app một lần, sau đó Mimi tự quan sát, điều hướng và trả kết quả; Vision tùy chọn.", "COMPUTER"),
  ;

  companion object {
    fun forMode(modeName: String) = entries.firstOrNull { it.modeName == modeName }
  }
}

internal class AgentSkillStore(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences("agent_skills", Context.MODE_PRIVATE)
  fun enabled(skill: AgentSkill) = prefs.getBoolean(skill.id, true)
  fun setEnabled(skill: AgentSkill, enabled: Boolean): Boolean = prefs.edit().putBoolean(skill.id, enabled).commit()
}
