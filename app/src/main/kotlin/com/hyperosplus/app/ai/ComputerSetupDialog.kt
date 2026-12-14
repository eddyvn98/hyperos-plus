package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hyperosplus.app.agent.ComputerPolicy

/** Resolve names against the actual launcher catalog, never guess an alias or package. */
internal fun suggestedComputerPackages(catalog:Map<String,String>,names:List<String>):List<String> =
  names.mapNotNull{name->
    catalog.filter{(pkg,label)->pkg.equals(name,true)||label.equals(name,true)}.keys.singleOrNull()
  }.distinct().take(ComputerPolicy.MAX_APPS)

@Composable internal fun ComputerSetupDialog(goal:String,installed:Map<String,String>,visionAllowed:Boolean,
  suggested:List<String> = emptyList(),initialQuery:String="",onDismiss:()->Unit,onCancelTask:()->Unit=onDismiss,onStart:(List<String>,String,Boolean)->Unit){
  var selected by remember(goal,suggested,installed){mutableStateOf(suggestedComputerPackages(installed,suggested))}
  var query by remember(goal,initialQuery){mutableStateOf(initialQuery)}
  var vision by remember(goal){mutableStateOf(false)}
  var search by remember(goal){mutableStateOf("")}
  val ordered=selected.mapNotNull{pkg->installed[pkg]?.let{pkg to it}}+
    installed.entries.filter{it.key !in selected&&(search.isBlank()||it.key.contains(search,true)||it.value.contains(search,true))}
      .sortedBy{it.value.lowercase()}.map{it.key to it.value}
  AlertDialog(onDismissRequest=onDismiss,title={Text("Mimi · Duyệt phạm vi một lần")},
    text={Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
      Text(goal)
      if(suggested.isNotEmpty())Text("Mimi đề xuất: "+suggested.joinToString(" → "))
      Text("Chọn app theo thứ tự. Mimi tự mở, quan sát và thực hiện các bước trong phạm vi này, không hỏi lại từng lần bấm.")
      OutlinedTextField(search,{search=it},label={Text("Tìm ứng dụng đã cài")},singleLine=true,modifier=Modifier.fillMaxWidth())
      ordered.forEach{(pkg,name)->
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
          Checkbox(pkg in selected,{checked->selected=if(checked)selected+pkg else selected-pkg},enabled=pkg in selected||selected.size<ComputerPolicy.MAX_APPS)
          Text(name+(if(pkg in selected)" · "+(selected.indexOf(pkg)+1) else ""))
        }
      }
      OutlinedTextField(query,{query=it.take(ComputerPolicy.MAX_QUERY)},label={Text("Chuỗi tìm kiếm (tùy chọn)")},
        supportingText={Text("Mimi chỉ nhập chuỗi đã duyệt vào trường tìm kiếm; không tự nhập dữ liệu vào form khác.")},singleLine=true)
      Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text("Vision · gửi ảnh màn hình ứng dụng",Modifier.weight(1f))
        Switch(checked=vision,onCheckedChange={vision=it},enabled=visionAllowed)
      }
      Text("Cây giao diện và kết quả quan sát trong app được gửi tới DashScope để chọn bước và tổng hợp. Nếu bật Vision, ảnh đã cắt cũng có thể được gửi. Chỉ chọn app/nội dung bạn đồng ý chia sẻ, không dùng màn hình nhạy cảm.")
      Text("Mimi điều hướng, cuộn, tìm kiếm trong phạm vi đã duyệt. Không gửi tin, mua hàng, xóa, đăng nhập hoặc đổi cài đặt. Dừng bất cứ lúc nào qua thông báo. Có thể tính phí API.")
    }},
    confirmButton={TextButton(enabled=selected.isNotEmpty()&&ComputerPolicy.validQuery(query)&&(!vision||visionAllowed),
      onClick={onStart(selected,query.trim(),vision)}){Text("Đồng ý và bắt đầu")}},
    dismissButton={Column{TextButton(onClick=onDismiss){Text("Đóng")};TextButton(onClick=onCancelTask){Text("Hủy tác vụ")}}})
}
