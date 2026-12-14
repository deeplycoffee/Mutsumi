package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.EntryRow
import io.github.deeplycoffee.mutsumi.ledger.Kind
import kotlinx.coroutines.launch

@Composable
internal fun BatchActions(model: BookModel, rows: List<EntryRow>, cancel: () -> Unit,
    refund: (EntryRow) -> Unit,
    done: (String, List<EntryRow>?) -> Unit) {
    val single = rows.singleOrNull()
    val active = rows.none { it.voided }
    val deleted = rows.all { it.voided }
    val kind = rows.first().kind
    val editable = active && rows.all { it.kind == kind } && kind in listOf(Kind.INCOME, Kind.EXPENSE)
    var category by remember { mutableStateOf(single?.category) }
    var sync by remember { mutableStateOf(false) }
    val shop by produceState<String?>(null,single) {
        if (single != null && kind == Kind.EXPENSE && model.selection.personalCny)
            value = runCatching { model.merchantFor(single.id) }.getOrNull()
    }
    var action by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!busy) cancel() }, title = { Text(if (single == null) "已选 ${rows.size} 笔流水" else kindLabel(kind.name) + "详情") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val first = rows.minOf { it.bookDate }
                val last = rows.maxOf { it.bookDate }
                if (single != null) {
                    TransactionRow(single,false,true,model.choices)
                    if (single.note.isNotBlank() && !single.kind.movesFunds) {
                        val account = model.choices.find { it.id == single.account }?.name ?: single.account
                        Text("账户 · $account",style = MaterialTheme.typography.bodyMedium)
                    }
                } else Text(if (first == last) first else "$first 至 $last")
                if (rows.any { it.peerId != null }) Text("跨币种转账的两端会一起删除或恢复。")
                if (!active && !deleted) Text("请将已删除和正常流水分开选择")
                if (active && single == null) OutlinedButton({ action = "删除" }, Modifier.fillMaxWidth()) { Text("批量删除") }
                if (deleted) OutlinedButton({ action = "恢复" }, Modifier.fillMaxWidth()) { Text("批量恢复") }
                if (editable) {
                    if (single == null) Text("批量改分类", style = MaterialTheme.typography.labelMedium)
                    ExpensePicker(model, category, kind == Kind.INCOME) { category = it; sync = false; action = "改类" }
                } else if (active && single == null) Text("单独选择收入或支出可批量改分类")
                if (single != null && active) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                        if (kind == Kind.EXPENSE) TextButton({ refund(single) },enabled = !busy) { Text("登记退款") }
                        TextButton({ action = "删除" },enabled = !busy) { Text("删除流水",color = MaterialTheme.colorScheme.error) }
                    }
                }
                when (action) {
                    "删除" -> Text("余额和预算将重新计算，关联退款需同时选中。可从“显示已撤销”恢复。")
                    "恢复" -> Text("重新计入余额和预算。请先恢复退款对应的原消费。")
                    "改类" -> {
                        Text("改为${model.choices.find { it.id == category }?.name ?: "未分类"}，金额不变")
                        if (!shop.isNullOrBlank() && category != null) Option("同时更新商家分类", "$shop · 仅影响之后的识别，撤销流水改类不撤销规则",sync) { sync = it }
                    }
                }
                if (single == null) HorizontalDivider()
                if (single == null) rows.take(10).forEach { row ->
                    Row {
                        Text(row.note.ifBlank { row.bookDate }, Modifier.weight(1f), maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                        Text(funds(row.minor, false), color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (rows.size > 10) Text("另有 ${rows.size - 10} 笔")
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = {
            if (action.isNotEmpty()) Button({
                busy = true
                val operation = action
                val ids = rows.map { it.id }
                scope.launch {
                    runCatching {
                        when (operation) {
                            "删除" -> { check(model.voidHistory(ids)); null }
                            "恢复" -> { check(model.restoreHistory(ids)); null }
                            else -> model.recategorize(rows, category, shop.takeIf { sync })
                        }
                    }.onSuccess { done(operation, it) }
                        .onFailure { busy = false; error = "没有修改，请检查关联退款、分类或流水状态" }
                }
            }, enabled = !busy && action.isNotEmpty()) { Text("确认$action") }
        }, dismissButton = { TextButton(cancel, enabled = !busy) { Text(if (action.isEmpty()) "关闭" else "取消") } })
}
