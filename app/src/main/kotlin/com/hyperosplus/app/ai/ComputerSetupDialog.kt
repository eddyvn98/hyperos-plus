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

@Composable internal fun ComputerSetupDialog(goal:String,installed:Set<String>,visionAllowed:Boolean,
  onDismiss:()->Unit,onStart:(List<String>,String,Boolean)->Unit){
  var selected by remember(goal){mutableStateOf(emptyList<String>())}
  var query by remember(goal){mutableStateOf("")}
  var vision by remember(goal){mutableStateOf(false)}
  AlertDialog(onDismissRequest=onDismiss,title={Text("Mimi · Computer Use")},
    text={Column(Modifier.heightIn(max=460.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
      Text(goal)
      Text("Chọn ứng dụng theo thứ tự muốn Mimi mở. Chỉ làm việc khi điện thoại mở khóa và có thông báo dừng.")
      ComputerPolicy.apps.forEach{(pkg,name)->
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
          Checkbox(pkg in selected,{checked->selected=if(checked)selected+pkg else selected-pkg},enabled=pkg in installed)
          Text(name+(if(pkg !in installed)" (chưa cài)" else if(pkg in selected)" · "+(selected.indexOf(pkg)+1) else ""))
        }
      }
      OutlinedTextField(query,{query=it.take(ComputerPolicy.MAX_QUERY)},label={Text("Chuỗi tìm kiếm (tùy chọn)")},
        supportingText={Text("Chỉ nhập đúng chuỗi này vào trường tìm kiếm YouTube/Morphe.")},singleLine=true)
      Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text("Vision · gửi ảnh màn hình ứng dụng",Modifier.weight(1f))
        Switch(checked=vision,onCheckedChange={vision=it},enabled=visionAllowed)
      }
      Text("Nội dung cây giao diện được gửi tới DashScope để chọn bước. Nếu bật Vision, ảnh đã cắt của app cũng có thể được gửi; ảnh có thể chứa thông tin riêng tư không nhận diện được từ cây. Hãy mở nội dung công khai, không dùng màn hình nhạy cảm.")
      Text("Mimi chỉ bấm điều khiển tìm kiếm/điều hướng đã nhận diện và cuộn; bạn tiếp quản nếu cần thao tác khác. Không gửi tin, mua hàng hay đăng nhập. Có thể tính phí API. Mục tiêu và tiến độ lưu mã hóa; ảnh và nhận xét thô chỉ ở RAM.")
    }},
    confirmButton={TextButton(enabled=selected.isNotEmpty()&&ComputerPolicy.validQuery(query)&&(!vision||visionAllowed),
      onClick={onStart(selected,query.trim(),vision)}){Text("Đồng ý và bắt đầu")}},
    dismissButton={TextButton(onClick=onDismiss){Text("Hủy")}})
}
