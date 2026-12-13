package io.github.deeplycoffee.mutsumi.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.*
import kotlinx.coroutines.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WechatFile(model: BookModel) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<WechatReview?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            status = ""
            try {
                preview = withContext(Dispatchers.IO) {
                    requireNotNull(resolver.openInputStream(uri)).use { model.previewWechat(it) }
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
        val overrides = remember(sheet) { mutableStateMapOf<String, String?>() }
        val sums = remember(sheet) { derivedStateOf { sheet.summary(selected.keys, overrides) } }
        ModalBottomSheet(onDismissRequest = { if (!busy) preview = null },
            containerColor = MaterialTheme.colorScheme.surface,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.padding(horizontal = Margin)) {
                Text("微信支出核对", style = MaterialTheme.typography.headlineMedium)
                Text(sheet.dates, style = MaterialTheme.typography.bodyMedium)
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    item {
                        SectionLabel("新增 ${sheet.fresh.size}    疑似重复 ${sheet.possible}    已去重 ${sheet.known}")
                        Text("商户与扫码支出 · 跳过 ${sheet.sheet.skipped} 行。疑似重复需单独选择。", style = MaterialTheme.typography.bodyMedium)
                        if (sheet.sheet.invalid.isNotEmpty()) Text("格式异常行 " + sheet.sheet.invalid.take(8).joinToString())
                        TextButton({
                            if (selected.isEmpty()) sheet.fresh.forEach { selected[it.payment.id] = true }
                            else selected.clear()
                        }, enabled = !busy && (sheet.fresh.isNotEmpty() || selected.isNotEmpty())) {
                            Text(if (selected.isEmpty()) "选择全部新增" else "清除选择")
                        }
                        val previewAll = selected.isEmpty()
                        val amounts = sums.value.amounts
                        if (amounts.isNotEmpty()) {
                            val title = if (previewAll) "新增支出" else "已选支出"
                            SectionLabel("$title ${yuan(sums.value.total, false)} · 预估分类")
                            val largest = amounts.values.max().toFloat()
                            amounts.entries.sortedByDescending { it.value }.forEach { (category, amount) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(model.choices.find { it.id == category }?.name ?: "未分类", Modifier.weight(1f))
                                    MoneyText(yuan(amount, false), false)
                                }
                                Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                    Box(Modifier.fillMaxWidth(amount / largest).fillMaxHeight()
                                        .background(if (category == null) Amber else MaterialTheme.colorScheme.primary))
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                    }
                    items(sheet.lines, key = { it.payment.id }) { line ->
                        val p = line.payment
                        val checked = p.id in selected
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked, {
                                if (it) selected[p.id] = true else selected.remove(p.id)
                            }, enabled = !busy && line.status != ImportStatus.KNOWN)
                            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                Text(p.merchant.orEmpty())
                                Text(stamp(p.time, p.zone) + when (line.status) {
                                    ImportStatus.KNOWN -> " · 已存在"
                                    ImportStatus.POSSIBLE -> " · 疑似重复"
                                    else -> ""
                                }, style = MaterialTheme.typography.labelMedium)
                            }
                            Text(yuan(requireNotNull(p.minor), false))
                        }
                        if (checked) ExpensePicker(model, overrides.getOrDefault(p.id, line.category)) {
                            overrides[p.id] = it
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ preview = null }, enabled = !busy) { Text("取消") }
                    Button({
                        val chosen = sheet.lines.filter { it.payment.id in selected }
                        val categories = overrides.toMap()
                        busy = true
                        scope.launch {
                            status = runCatching { model.queueFile(chosen, categories) }
                                .fold({ "新增待确认 $it 笔，已存在 ${chosen.size - it} 笔" }, { "处理失败，未添加" })
                            busy = false
                            preview = null
                        }
                    }, Modifier.weight(1f), enabled = !busy && selected.isNotEmpty()) {
                        Text("加入待确认 ${selected.size}")
                    }
                }
            }
        }
    }
}
