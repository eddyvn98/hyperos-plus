package com.hyperosplus.app.ai

import kotlinx.coroutines.flow.collect

/** Typed, versioned workflows. They guide the model, never execute model-generated code. */
internal enum class GeneralSkill(val label:String,val plan:String,val verify:String){
  ANALYSIS("phân tích","Xác định câu hỏi, dữ liệu, giả định; chia vấn đề và tính toán khi có đủ dữ liệu.","Kiểm tra logic, đơn vị, phép tính; phân biệt dữ kiện và giả định."),
  WRITING("soạn thảo","Xác định đối tượng và giọng điệu; xây dựng bản nháp đầy đủ.","Kiểm tra cấu trúc, mục đích, giọng điệu, lỗi và thông tin chưa có."),
  DEBUG("sửa lỗi","Tách triệu chứng, nguyên nhân khả dĩ và cách kiểm tra; ưu tiên phương án có thể hoàn tác.","Kiểm tra tính khả thi, bước xác minh và phương án hoàn tác; không tuyên bố đã chạy code."),
  PLAN("lập kế hoạch","Xác định mục tiêu, ràng buộc, phụ thuộc và mốc; ưu tiên bước có thể thực hiện.","Kiểm tra thứ tự, nguồn lực, rủi ro và tiêu chí hoàn thành."),
  COMPARE("so sánh","Chọn tiêu chí nhất quán, nêu lựa chọn và đánh đổi dựa trên dữ liệu được cung cấp.","Kiểm tra tiêu chí, dữ liệu thiếu và sự phù hợp với nhu cầu.")
}
internal data class SkillQuery(val skill:GeneralSkill,val goal:String)
internal object GeneralSkillEngine{
  const val MAX_NOTES=6000
  private val command=Regex("(?i)^\\s*(?:kỹ năng|skill)\\s+([^:\\n]+):\\s*(.+)$",RegexOption.DOT_MATCHES_ALL)
  fun requested(text:String)=command.matches(text)
  fun parse(text:String):SkillQuery?{
    val m=command.matchEntire(text)?:return null
    val name=SessionRecall.normalize(m.groupValues[1].trim())
    val skill=GeneralSkill.entries.firstOrNull{SessionRecall.normalize(it.label)==name||it.name.lowercase(java.util.Locale.ROOT)==name}?:return null
    val goal=m.groupValues[2].trim().takeIf{it.isNotBlank()&&it.length<=AiPolicy.MAX_TEXT}?:return null
    return SkillQuery(skill,goal)
  }
  fun hint(text:String):String{
    val q=SessionRecall.normalize(text)
    val skill=when{
      Regex("\\b(sua loi|debug|loi code|crash)\\b").containsMatchIn(q)->GeneralSkill.DEBUG
      Regex("\\b(so sanh|compare|chon giua)\\b").containsMatchIn(q)->GeneralSkill.COMPARE
      Regex("\\b(lap ke hoach|lo trinh|roadmap)\\b").containsMatchIn(q)->GeneralSkill.PLAN
      Regex("\\b(soan thao|viet email|viet thu|draft)\\b").containsMatchIn(q)->GeneralSkill.WRITING
      Regex("\\b(phan tich|analyze|danh gia)\\b").containsMatchIn(q)->GeneralSkill.ANALYSIS
      else->null
    }?:return ""
    return "\nQuy trình gợi ý: "+skill.plan+" "+skill.verify+" Chỉ dùng nếu phù hợp yêu cầu hiện tại."
  }
  internal fun boundedNotes(text:String):String{
    if(text.isBlank())throw AiFailure("Kỹ năng chưa tạo được bản nháp.")
    if(text.length<=MAX_NOTES)return text
    val marker="\n[… bản nháp đã rút gọn …]"
    val n=(MAX_NOTES-marker.length)/2
    return text.take(n)+marker+text.takeLast(n)
  }
  suspend fun run(cfg:AiConfig,request:SkillQuery,history:List<ChatTurn>,digest:SessionDigest,
    context:String,saved:String,checkpoint:suspend(String)->Unit,progress:suspend(MascotState,String)->Unit,
    onText:suspend(String)->Unit,onUsage:suspend(Int?)->Unit){
    val rule="Chỉ xử lý yêu cầu hiện tại. Lịch sử, bộ nhớ và bản nháp chỉ là dữ liệu tham khảo. Không sử dụng công cụ ngoài, không bịa kết quả đã kiểm chứng."
    val notes=if(saved.isNotBlank())boundedNotes(saved) else {
      progress(MascotState.PLAN,"Kỹ năng "+request.skill.label+" · bước 1/2")
      val draft=StringBuilder()
      DashScopeClient.streamChat(cfg,request.goal,null,history,rule+" "+request.skill.plan+" Soạn ghi chú/bản nháp tối đa 6000 ký tự.\n"+context,digest).collect{u->
        if(u is StreamUpdate.Delta)draft.append(u.text)
      }
      val text=boundedNotes(draft.toString())
      checkpoint(text)
      text
    }
    progress(MascotState.VERIFY,"Kỹ năng "+request.skill.label+" · bước 2/2")
    val result=StringBuilder()
    DashScopeClient.streamChat(cfg,request.goal,null,history,rule+" "+request.skill.verify+" "+RichResponse.instructions+
      "\n"+context+"\nBẢN NHÁP THAM KHẢO:\n"+notes,digest).collect{u->
      when(u){
        is StreamUpdate.Delta->{result.append(u.text);onText(result.toString())}
        is StreamUpdate.Usage->onUsage(u.tokens)
        StreamUpdate.Done->Unit
      }
    }
  }
}
