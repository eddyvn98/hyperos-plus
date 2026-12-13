package com.hyperosplus.app.ai

/** State names match the bundled 360i SVGs. Use actual operation events, not generated claims. */
internal enum class MascotState(val asset:String,val label:String) {
  IDLE("idle","Sẵn sàng"), RECEIVE("receive","Đã nhận yêu cầu"),
  THINK("think","Đang chờ phản hồi AI"), SEARCH("search","Đang tìm kiếm"),
  READ("read","Đang đọc nội dung"), PLAN("plan","Đang lập kế hoạch"),
  TOOL("tool","Đang gọi công cụ"), CODE("code","Đang viết code"),
  WORK("work","Đang xử lý"), IDEA("idea","Đã tìm ra cách"),
  VERIFY("verify","Đang kiểm tra nguồn"), WRITE("write","Đang trả lời"),
  WAIT("wait","Chờ bạn xác nhận"), RETRY("retry","Đang thử lại"),
  ERROR("error","Chưa hoàn thành"), DONE("done","Đã hoàn thành"), SLEEP("sleep","Đang nghỉ");

  companion object {
    fun webProgress(message:String):MascotState=when(message){
      "Đang tìm kiếm trên web…"->SEARCH
      "Đang đọc trang web…"->READ
      else->TOOL
    }
    fun media(phase:String,progress:String):MascotState=when(phase){
      "done"->DONE
      "failed","interrupted"->ERROR
      "cancelled"->IDLE
      "running"->when{
        progress.startsWith("Đang đối chiếu nguồn")||progress.startsWith("Đã kiểm tra video")->VERIFY
        progress.startsWith("Đang tải video")->TOOL
        progress.startsWith("Đang đọc video")||progress.startsWith("Phân tích hình")||progress.startsWith("Chép lời")->READ
        progress.startsWith("Đang tổng hợp")->THINK
        progress=="Đang tìm kiếm trên web…"->SEARCH
        progress=="Đang đọc trang web…"->READ
        else->WORK
      }
      else->IDLE
    }
    fun visible(chat: MascotState, busy: Boolean, needsReview:Boolean, controlsScreen:Boolean, mediaRunning:Boolean, mediaProgress:String):MascotState=when {
      controlsScreen->WORK
      busy->chat
      needsReview->WAIT
      mediaRunning->media("running",mediaProgress)
      else->chat
    }
  }
}
