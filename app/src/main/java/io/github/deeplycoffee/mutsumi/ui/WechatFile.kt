package io.github.deeplycoffee.mutsumi.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.capture.*
import kotlinx.coroutines.*

@Composable
internal fun WechatFile(model: BookModel) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<SheetPreview?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            status = ""
            try {
                preview = withContext(Dispatchers.IO) {
                    requireNotNull(resolver.openInputStream(uri)).use { WechatSheet.read(it) }
                }
            } catch (_: Exception) { status = "请选解压后的微信支付流水 XLSX，检查表头及文件大小" }
            finally { busy = false }
        }
    }
    OutlinedButton({ open.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth(),
        enabled = !busy && !model.display.privateMode) {
        Text(if (busy) "处理中…" else if (model.display.privateMode) "隐私模式下暂停导入" else "微信账单补全 · XLSX")
    }
    if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
    if (!model.display.privateMode) preview?.let { sheet ->
        val selected = remember(sheet) { mutableStateMapOf<String, Boolean>() }
        AlertDialog(onDismissRequest = { if (!busy) preview = null }, title = { Text("微信支出核对") },
            text = {
                LazyColumn {
                    item {
                        Text("仅商户与扫码支出。跳过 ${sheet.skipped} 行，不改已有流水。重复订单会跳过，近似项仍需核对。")
                        if (sheet.invalid.isNotEmpty()) Text("格式异常行 " + sheet.invalid.take(8).joinToString())
                        TextButton({ if (selected.isEmpty()) sheet.payments.forEach { selected[it.id] = true }
                            else selected.clear() }, enabled = !busy) { Text(if (selected.isEmpty()) "全选" else "清除选择") }
                    }
                    items(sheet.payments, key = { it.id }) { p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(selected.containsKey(p.id), {
                                if (it) selected[p.id] = true else selected.remove(p.id)
                            }, enabled = !busy)
                            Column(Modifier.weight(1f)) {
                                Text(p.merchant.orEmpty())
                                Text(stamp(p.time, p.zone) + "  " + yuan(requireNotNull(p.minor), false),
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }, confirmButton = { Button({
                val chosen = sheet.payments.filter { it.id in selected }
                busy = true
                scope.launch {
                    status = runCatching { model.queueFile(chosen) }
                        .fold({ "新增待确认 $it 笔，已存在 ${chosen.size - it} 笔" }, { "处理失败，未添加" })
                    busy = false
                    preview = null
                }
            }, enabled = !busy && selected.isNotEmpty()) { Text("加入待确认 ${selected.size}") } },
            dismissButton = { TextButton({ preview = null }, enabled = !busy) { Text("取消") } })
    }
}
