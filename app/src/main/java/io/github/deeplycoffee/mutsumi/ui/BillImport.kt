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
import io.github.deeplycoffee.mutsumi.capture.Payment
import io.github.deeplycoffee.mutsumi.ledger.Money
import java.time.*
import io.github.deeplycoffee.mutsumi.ledger.categoryPercentages
import kotlinx.coroutines.flow.catch
import io.github.deeplycoffee.mutsumi.capture.BillFile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BillImport(model: BookModel, shared: android.net.Uri? = null) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<WechatReview?>(null) }
    var status by remember { mutableStateOf("") }
    var work by remember { mutableStateOf<Job?>(null) }
    val busy = work != null
    var file by remember { mutableStateOf<BillFile?>(null) }
    var fields by remember { mutableStateOf<Map<String, Int>?>(null) }
    var account by remember { mutableStateOf<String?>(null) }
    var batches by remember { mutableStateOf(false) }
    fun prepare(action: suspend () -> Unit) {
        status = "正在解析…"
        work = scope.launch {
            try { action(); status = "" }
            catch (_: CancellationException) { status = "已取消" }
            catch (_: Exception) { status = "请检查映射、文件大小与格式，压缩包请先解压" }
            finally { work = null }
        }
    }
    var retry by remember { mutableStateOf<Set<Int>?>(null) }
    fun load(uri: android.net.Uri?) {
        if (uri == null) retry = null else prepare {
            require(uri.scheme == "content")
            val errors = retry
            retry = null
            file = withContext(Dispatchers.IO) {
                val data = requireNotNull(resolver.openInputStream(uri)).use { BillFile.read(it) { ensureActive() } }
                if (errors != null) data.retry(errors) else data
            }
            account = null
            val input = requireNotNull(file)
            fields = input.mapping
            if (listOf("日期","金额","收支").all { input.mapping.getValue(it) >= 0 }) {
                preview = model.previewFile(input, input.mapping)
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), ::load)
    LaunchedEffect(shared) { if (shared != null && !model.display.privateMode) load(shared) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton({ open.launch(arrayOf("*/*")) }, Modifier.weight(1f),
            enabled = !busy && !model.display.privateMode) {
            Text(if (model.display.privateMode) "隐私模式下暂停导入" else "文件对账 · CSV / XLSX")
        }
        if (!model.display.privateMode) TextButton({ batches = true }, enabled = !busy) { Text("批次") }
    }
    if (model.display.privateMode) return
    if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
    if (busy) TextButton({ work?.cancel() }) { Text("取消处理") }
    if (batches) BatchList(model) { batches = false }
    val input = file
    val mapping = fields
    if (input != null && mapping != null && preview == null) {
        ModalBottomSheet(onDismissRequest = { if (!busy) file = null }, containerColor = MaterialTheme.colorScheme.surface,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            LazyColumn(Modifier.padding(horizontal = Margin)) {
                item {
                    Text("匹配账单列", style = MaterialTheme.typography.headlineMedium)
                    Text("日期、金额、收支为必填项。仅支持人民币。")
                }
                items(mapping.keys.toList()) { key ->
                    HistoryPicker(key, input.header.getOrNull(mapping.getValue(key)) ?: "未选",
                        listOf("未选" to null) + input.header.mapIndexed { i, title -> title to i.toString() }) {
                        fields = mapping + (key to (it?.toInt() ?: -1))
                    }
                }
                item { QuietCompanion(model) }
                item {
                    Text(status)
                    Button({ prepare { preview = model.previewFile(input, mapping) } },
                        Modifier.fillMaxWidth(), enabled = !busy) { Text("预览账单") }
                }
            }
        }
    }
    preview?.let { sheet ->
        var editing by remember { mutableStateOf<Payment?>(null) }
        val selected = remember(input) { mutableStateMapOf<String, Boolean>() }
        val overrides = remember(input) { mutableStateMapOf<String, String?>() }
        var reviewOnly by remember(sheet) { mutableStateOf(false) }
        val visibleLines = remember(sheet, reviewOnly) {
            if (reviewOnly) sheet.lines.filter { it.status == ImportStatus.POSSIBLE } else sheet.lines
        }
        val sums = remember(sheet) { derivedStateOf { sheet.summary(selected.keys, overrides) } }
        ModalBottomSheet(onDismissRequest = { if (!busy) { file = null; preview = null } },
            containerColor = MaterialTheme.colorScheme.surface,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.padding(horizontal = Margin)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("对账与补漏", style = MaterialTheme.typography.headlineMedium)
                        Text(sheet.dates, style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton({ preview = null }, enabled = !busy) { Text("匹配列") }
                }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    item {
                        val accounts = model.choices.filter { it.type.account && !it.archived }
                        HistoryPicker(model.display.title, accounts.find { it.id == account }?.name ?: "按来源选账户",
                            listOf("按来源选账户" to null) + accounts.map { it.name to it.id }) { account = it }
                        SectionLabel("新增 ${sheet.fresh.size}    疑似重复 ${sheet.possible}    已去重 ${sheet.known}")
                        Text("跳过 ${sheet.sheet.skipped} 行 · 仅勾选漏记或需要合并的项目，确认前不计入收支。", style = MaterialTheme.typography.bodyMedium)
                        if (sheet.sheet.invalid.isNotEmpty()) {
                            Text("异常行 " + sheet.sheet.invalid.take(20).joinToString() + "（共 ${sheet.sheet.invalid.size} 行）")
                            TextButton({
                                retry = sheet.sheet.invalid.toSet()
                                file = null
                                preview = null
                                open.launch(arrayOf("*/*"))
                            }, enabled = !busy) { Text("选择修正文件 · 仅重试原行号") }
                        }
                        TextButton({
                            if (selected.isEmpty()) selected.putAll(sheet.fresh.associate { it.payment.id to true })
                            else selected.clear()
                        }, enabled = !busy && ((!reviewOnly && sheet.fresh.isNotEmpty()) || selected.isNotEmpty())) {
                            Text(if (selected.isEmpty()) "选择全部新增" else "清除全部选择")
                        }
                        val previewAll = selected.isEmpty()
                        val amounts = sums.value.amounts
                        val summary = sums.value
                        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                            Column(Modifier.padding(14.dp)) {
                                Text(if (previewAll) "新增 · 预计净流入" else "已选 · 预计净流入", style = MaterialTheme.typography.labelMedium)
                                Text(yuan(summary.net, false), style = AmountStyle, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text("收入 ${yuan(summary.income, false)} · 退款 ${yuan(summary.refunds, false)}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (amounts.isNotEmpty()) {
                            val title = if (previewAll) "新增支出" else "已选支出"
                            Text("$title ${yuan(summary.total, false)} · 预估分类", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
                            val sorted = amounts.entries.sortedByDescending { it.value }
                            val shares = categoryPercentages(sorted.map { it.value })
                            sorted.forEachIndexed { index, (category, amount) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(model.choices.find { it.id == category }?.name ?: "未分类", Modifier.weight(1f))
                                    Text("${shares[index]}%  ", style = MaterialTheme.typography.labelMedium)
                                    MoneyText(yuan(amount, false), false)
                                }
                                Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                    Box(Modifier.fillMaxWidth(shares[index] / 100f).fillMaxHeight()
                                        .background(if (category == null) Amber else MaterialTheme.colorScheme.primary))
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                    }
                    if (sheet.possible > 0) item {
                        if (reviewOnly) Text("仅筛选明细，汇总与已选项目不变", style = MaterialTheme.typography.labelMedium)
                        FilterChip(reviewOnly, { reviewOnly = !reviewOnly },
                            { Text(if (reviewOnly) "只看疑似重复 · 显示全部" else "只看疑似重复 · ${sheet.possible}") })
                    }
                    items(visibleLines, key = { it.payment.id }) { line ->
                        val p = line.payment
                        val checked = p.id in selected
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked, {
                                if (it) selected[p.id] = true else selected.remove(p.id)
                            }, enabled = !busy && line.status != ImportStatus.KNOWN)
                            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                Text(p.merchant ?: p.source.title)
                                Text(if (p.income) "收入" else if (p.refund) "退款" else "支出", style = MaterialTheme.typography.labelMedium)
                                Text(stamp(p.time, p.zone) + when (line.status) {
                                    ImportStatus.KNOWN -> " · 已存在"
                                    ImportStatus.POSSIBLE -> " · 疑似重复"
                                    else -> ""
                                }, style = MaterialTheme.typography.labelMedium)
                            }
                            Text(yuan(requireNotNull(p.minor), false))
                        }
                        if (checked) TextButton({ editing = p }, enabled = !busy) { Text("调整日期与金额") }
                        if (checked && !p.refund) ExpensePicker(model, overrides.getOrDefault(p.id, line.category), p.income) {
                            overrides[p.id] = it
                        }
                    }
                }
                editing?.let { p ->
                    CorrectLine(p, { editing = null }) { day, value ->
                        preview = model.correctFile(sheet.sheet, p, day, value)
                        if (preview?.lines?.find { it.payment.id == p.id }?.status != ImportStatus.NEW) selected.remove(p.id)
                        editing = null
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ if (busy) work?.cancel() else { file = null; preview = null } }) { Text("取消") }
                    Button({
                        val chosen = sheet.lines.filter { it.payment.id in selected }
                        val categories = overrides.toMap()
                        work = scope.launch {
                            status = try {
                                val count = model.queueFile(chosen, categories, account) { status = "已处理 $it 笔" }
                                "新增待确认 $count 笔，已存在 ${chosen.size - count} 笔 · 核对后计入收支"
                            } catch (_: CancellationException) { "已停止，请在批次中核对结果" }
                            catch (_: Exception) { "处理失败，未添加" }
                            work = null
                            file = null
                            preview = null
                        }
                    }, Modifier.weight(1f), enabled = !busy && selected.isNotEmpty()) {
                        Text(if (busy) status else "加入待确认 ${selected.size}")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BatchList(model: BookModel, close: () -> Unit) {
    var status by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<ImportBatch?>(null) }
    val rows by remember { model.batches.catch { status = "读取失败" } }.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = close, containerColor = MaterialTheme.colorScheme.surface) {
        LazyColumn(Modifier.padding(horizontal = Margin)) {
            item {
                Text("导入批次", style = MaterialTheme.typography.headlineMedium)
                Text(status.ifBlank { if (rows.isEmpty()) "暂无导入记录" else "仅撤销本批新增的提醒与可撤销流水" })
            }
            items(rows) { batch ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stamp(batch.time) + " · ${batch.size} 笔", Modifier.weight(1f))
                    TextButton({ selected = batch }) { Text("撤销批次") }
                }
            }
            item { QuietCompanion(model) }
        }
    }
    selected?.let { batch ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text("撤销这批 ${batch.size} 笔？") },
            text = { Text("移除未处理提醒，冲销本批独立入账。合并项还原备注并保留原流水。已忽略、改类或有关联退款的支出保留。") },
            confirmButton = { TextButton({
                selected = null
                scope.launch {
                    status = runCatching { model.undoBatch(batch.batch) }
                        .fold({ "撤销 $it 笔 · 保留 ${batch.size - it} 笔" }, { "未撤销，请重试" })
                }
            }) { Text("确认撤销") } }, dismissButton = { TextButton({ selected = null }) { Text("取消") } })
    }
}

@Composable
private fun CorrectLine(payment: Payment, close: () -> Unit, save: suspend (LocalDate, String) -> Unit) {
    val scope = rememberCoroutineScope()
    var amount by remember { mutableStateOf(Money(requireNotNull(payment.minor), "CNY").decimal()) }
    var day by remember { mutableStateOf(Instant.ofEpochMilli(payment.time).atZone(ZoneId.of(payment.zone)).toLocalDate()) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("调整后重新比对") },
        text = {
            Column {
                DateButton(day, "日期 · $day") { day = it }
                OutlinedTextField(amount, { amount = it.take(22) }, label = { Text("金额（元）") }, singleLine = true)
                Text(if (failed) "金额或日期无效，请重试" else "订单号不变，疑似重复请重新勾选。")
            }
        }, confirmButton = {
            TextButton({
                busy = true
                scope.launch { runCatching { save(day, amount) }.onFailure { busy = false; failed = true } }
            }, enabled = !busy) { Text("应用") }
        }, dismissButton = { TextButton(close, enabled = !busy) { Text("取消") } })
}
