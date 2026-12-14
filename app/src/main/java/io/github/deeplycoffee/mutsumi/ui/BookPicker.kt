package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.catch

@Composable
internal fun BookPicker(model: BookModel, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var selected by rememberSaveable { mutableStateOf(model.selection.book) }
    var currency by rememberSaveable { mutableStateOf(model.selection.currency) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var managing by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun store(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            failed = runCatching { action() }.isFailure
            busy = false
        }
    }
    val counts = key(selected) {
        remember { model.currencyCounts(selected).catch { emit(emptyList()) } }.collectAsState(emptyList()).value
    }
    val duplicate = name.trim() in setOf("小睦账本","Mortis账本") || model.books.any { it.name == name.trim() }
    AlertDialog(onDismissRequest = { if (!busy) close() },
        title = { Text(if (creating) "新建账本" else if (managing) "管理账本" else "账本与币种") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (creating) {
                    QuietCompanion(model)
                    OutlinedTextField(name, { name = it.take(16) }, singleLine = true, label = { Text("账本名称") }, isError = duplicate)
                    if (duplicate) Text("已有同名账本，含已归档", color = colors.error)
                } else {
                    model.books.filter { managing || !it.archived }.forEach { book ->
                        val active = book.id == selected
                        Row(Modifier.fillMaxWidth().background(if (active && !managing) colors.primaryContainer else colors.surface,
                            MaterialTheme.shapes.medium).clickable(enabled = !managing) { selected = book.id; currency = model.lastCurrency(book.id) }
                            .heightIn(min = 50.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(model.bookLabel(book), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (!managing && active) Text("✓", color = colors.primary)
                            if (managing && book.id != personal.id && book.id != model.selection.book) {
                                TextButton({ store { model.archiveBook(book) } }, enabled = !busy) {
                                    Text(if (book.archived) "恢复" else "归档")
                                }
                            }
                        }
                    }
                }
                if (managing) {
                    Text("${model.display.title}和当前账本不可归档。归档保留全部记录，可随时恢复。")
                } else {
                    if (!creating) Row {
                        TextButton({ creating = true }) { Text("＋ 新建账本") }
                        if (model.books.size > 1) TextButton({ managing = true }) { Text("管理") }
                    }
                    Text("记账币种", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        currencies.keys.forEach { code ->
                            FilterChip(currency == code, { currency = code }, { Text(code) })
                        }
                    }
                    val excluded = counts.filter { it.currency != currency }.sumOf { it.count }
                    if (!creating && excluded > 0 && !model.display.privateMode) {
                        Text("另有 $excluded 笔其他币种流水未汇总", color = colors.primary)
                    }
                    Text("仅显示所选币种，不换算或合计。自动记账和文件对账固定在${model.display.title} CNY。",
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                if (failed) Text("操作失败，请重试",color = colors.error)
            }
        },
        confirmButton = {
            Button({
                when {
                    managing -> { selected = model.selection.book; managing = false }
                    creating -> store { model.createBook(name,currency); close() }
                    else -> { model.selectBook(BookScope(selected,currency)); close() }
                }
            }, enabled = !busy && model.ready && (!creating || name.isNotBlank() && !duplicate)) {
                Text(if (managing) "完成" else if (creating) "创建并切换" else "切换")
            }
        },
        dismissButton = { TextButton(close, enabled = !busy) { Text("取消") } })
}
