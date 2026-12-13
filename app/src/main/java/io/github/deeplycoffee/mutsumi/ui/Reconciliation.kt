package io.github.deeplycoffee.mutsumi.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.canComplete
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.Money
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

internal fun EntryRow.summary(model: BookModel): String {
    val name = model.choices.find { it.id == account }?.name ?: account
    return "$bookDate · $name · ${yuan(minor, false, io.github.deeplycoffee.mutsumi.data.currencies[currency] ?: currency)} " + note
}

@Composable
internal fun Comparison(model: BookModel, row: Candidate, matches: List<EntryRow>,
    separate: () -> Unit, done: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var selected by remember(matches) { mutableStateOf(matches.singleOrNull()?.id) }
    val target = matches.find { it.id == selected }
    var complete by remember(target) { mutableStateOf(false) }
    val amount = requireNotNull(row.minor)
    val kind = if (row.refund) "退款" else if (row.income) "收入" else "消费"
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun decide(ignore: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            val ok = runCatching {
                if (ignore) model.resolve(row, null, "", null, false, null, emptyList())
                else model.merge(row, requireNotNull(selected), complete = complete)
            }.getOrDefault(false)
            busy = false
            done(if (!ok) "记录已变化，请重新核对" else if (ignore) "已忽略" else "已合并，余额不变")
        }
    }
    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Amber.copy(alpha = .24f)) {
            Text("可能是同一笔$kind", Modifier.padding(12.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLowest) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (matches.size > 1) HistoryPicker("选择已有流水", target?.summary(model) ?: "共 ${matches.size} 笔",
                    matches.map { it.summary(model) + " · " + stamp(it.createdAt, it.zoneId) to it.id }) { selected = it }
                if (target != null) {
                    val account = model.choices.find { it.id == target.account }?.name ?: target.account
                    Text("已入账  ·  $account  ·  " + stamp(target.createdAt, target.zoneId),
                        color = colors.primary, style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(target.note.ifBlank { kind }, Modifier.weight(1f))
                        MoneyText(yuan(target.minor, false), row.refund)
                    }
                    HorizontalDivider()
                }
                Text("待确认  ·  ${row.source.title}  ·  " + stamp(row.time, row.zone),
                    style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.merchant ?: kind, Modifier.weight(1f))
                    MoneyText(yuan(amount, false), row.refund)
                }
            }
        }
        if (target?.canComplete(row) == true) Option("补全商家", "合并时写入原流水备注，撤回时还原", complete) { complete = it }
        SectionLabel("合并后只记 ${yuan(amount, false)}  ·  保留来源")
        Button({ decide(false) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = target != null && !busy) {
            Text("合并为一笔")
        }
        OutlinedButton(separate, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy) {
            Text("分别保留  ·  两笔共 ${yuan(amount * 2, false)}")
        }
        TextButton({ decide(true) }, Modifier.align(Alignment.CenterHorizontally), enabled = !busy) {
            Text("忽略${row.source.title}提醒")
        }
    }
}

@Composable
internal fun OriginalPicker(model: BookModel, row: Candidate, original: Refundable?, select: (Refundable?) -> Unit) {
    var search by remember { mutableStateOf("") }
    var limit by remember(search) { mutableIntStateOf(20) }
    var failed by remember { mutableStateOf(false) }
    val options by key(search, limit) {
        remember { model.originals(row, search, limit + 1).catch { failed = true } }.collectAsState(emptyList())
    }
    OutlinedTextField(search, { search = it; select(null) }, singleLine = true,
        label = { Text("按备注或日期查原消费") })
    HistoryPicker("原消费", original?.entry?.summary(model) ?: "请选择",
        options.take(limit).map { it.entry.summary(model) + " · 可退 " + yuan(it.remaining, false) to it.entry.id }) { id ->
        select(options.find { it.entry.id == id })
    }
    if (options.size > limit) TextButton({ limit += 20 }) { Text("加载更多原消费") }
    if (failed) Text("读取失败，请重新核对")
    else if (options.isEmpty()) Text("没有找到可退消费，可先返回补记")
    original?.let { Text("退回原账户 · 可退 " + yuan(it.remaining, false)) }
}

@Composable
internal fun RefundDialog(model: BookModel, row: EntryRow, close: (String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val id = remember { UUID.randomUUID().toString() }
    var amount by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val remaining by produceState<Long?>(null, row) {
        value = runCatching { model.remaining(row) }.onFailure { error = "读取失败" }.getOrNull()
    }
    AlertDialog(onDismissRequest = { if (!busy) close(null) }, title = { Text("登记退款") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(row.summary(model))
                remaining?.let { SectionLabel("退回原账户 · 可退 " + funds(it, false)) }
                OutlinedTextField(amount, { amount = it.take(18) }, singleLine = true,
                    label = { Text("到账金额（${row.currency}）") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedButton({
                    DatePickerDialog(context, { _, y, m, d -> date = LocalDate.of(y, m + 1, d) },
                        date.year, date.monthValue - 1, date.dayOfMonth).show()
                }) { Text("到账日期  $date") }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = { Button({
            val money = runCatching { Money.parse(amount,row.currency) }.getOrNull()
            when {
                money == null || money.minor > (remaining ?: 0) -> error = "请检查金额，不能超过可退余额"
                date.toString() < row.bookDate || date > LocalDate.now() -> error = "请选择消费日到今天之间的日期"
                !busy -> {
                    busy = true
                    scope.launch {
                        if (runCatching { model.refund(row, money, date, id) }.getOrDefault(false)) close("已登记退款")
                        else { error = "请检查原消费和可退余额"; busy = false }
                    }
                }
            }
        }, enabled = !busy && (remaining ?: 0) > 0) { Text("确认退款") } },
        dismissButton = { TextButton({ close(null) }, enabled = !busy) { Text("返回") } })
}
