package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import io.github.deeplycoffee.mutsumi.R
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.Money
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.time.*
import java.time.format.DateTimeFormatter

internal fun stamp(time: Long, zone: String = ZoneId.systemDefault().id) =
    Instant.ofEpochMilli(time).atZone(ZoneId.of(zone)).format(DateTimeFormatter.ofPattern("MM月dd日 HH:mm"))

@Composable
internal fun Peek() {
    Image(painterResource(R.drawable.peek), null, Modifier.fillMaxWidth().padding(top = 8.dp).height(62.dp))
}

@Composable
internal fun InboxPage(model: BookModel, initialPending: Boolean, back: () -> Unit) {
    var pending by rememberSaveable { mutableStateOf(initialPending) }
    var limit by rememberSaveable { mutableIntStateOf(30) }
    var selected by remember { mutableStateOf<Candidate?>(null) }
    var clear by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val hidden = model.display.privateMode
    val records by remember(pending, limit) {
        model.records(limit + 1, pending).catch { message = "读取失败，请返回重试" }
    }.collectAsState(null)
    val rows = records.orEmpty()
    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        item {
            SubHeader(if (pending) "待确认" else "识别记录", back)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ pending = !pending; limit = 30 }) { Text(if (pending) "查看全部" else "只看待确认") }
                Spacer(Modifier.weight(1f))
                if (!pending) TextButton({ clear = true }) { Text("清空已处理记录") }
            }
            if (model.display.artwork && rows.isNotEmpty()) Peek()
            SectionLabel(if (pending) "待确认金额不计入预算" else "近 30 天及全部待确认")
            message?.let { Text(it) }
            if (records != null && rows.isEmpty()) Text(if (pending) "已全部核对" else "暂无识别记录", Modifier.padding(Margin))
        }
        items(rows.take(limit), key = { it.id }) { row ->
            Surface(Modifier.fillMaxWidth().padding(vertical = 5.dp), shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(row.source.title + "  ·  " + stamp(row.time, row.zone), style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (hidden) "支出" else row.merchant ?: "支出", Modifier.weight(1f))
                        MoneyText(row.minor?.let { yuan(it, hidden) } ?: "待补全", false)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("支出模板 v${row.version}  ·  " + if (row.minor == null) "金额隐藏" else "成功扣款提醒",
                            modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (row.state == "待确认") {
                            if (hidden) Text("关闭隐私模式后核对")
                            else FilledTonalButton({ selected = row }) { Text("核对") }
                        } else Text(row.state, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (rows.size > limit) item { TextButton({ limit += 30 }) { Text("加载更多") } }
    }
    if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text("清空已处理记录？") },
        text = { Text("保留待确认项目、流水和防重关联。") },
        confirmButton = { TextButton({
            clear = false
            scope.launch { runCatching { model.clearRecords() }.onFailure { message = "清空失败" } }
        }) { Text("清空") } }, dismissButton = { TextButton({ clear = false }) { Text("取消") } })
    if (!hidden) selected?.let { row ->
        Review(model, row) { selected = null; message = it }
    }
}

@Composable
private fun Review(model: BookModel, row: Candidate, close: (String?) -> Unit) {
    val choices = model.choices.filterNot { it.archived }
    val accounts = choices.filter { it.type.account }
    val categories = choices.filter { it.type == Group.EXPENSE }
    var account by remember { mutableStateOf(accounts.find { it.id == row.source.account }?.id) }
    var category by remember { mutableStateOf(categories.find { it.id == row.category }?.id) }
    var amount by remember { mutableStateOf(row.minor?.let { Money(it, "CNY").decimal() }.orEmpty()) }
    var rule by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun submit(ignore: Boolean) {
        if (busy) return
        val money = if (ignore) null else runCatching { Money.parse(amount) }.getOrNull()
        if (!ignore && (money == null || account == null)) {
            error = "请选择账户，并输入有效金额"
            return
        }
        busy = true
        scope.launch {
            runCatching { model.resolve(row, money, account.orEmpty(), category, rule) }
                .onSuccess { close(if (!it) "记录已变化，请重新核对" else if (ignore) "已忽略" else "已记入流水") }
                .onFailure { error = "未保存，请检查账户和分类后重试"; busy = false }
        }
    }
    AlertDialog(onDismissRequest = { if (!busy) close(null) }, title = { Text(row.merchant ?: row.source.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(row.source.title + " · " + stamp(row.time, row.zone))
                Text("请先核对是否已手记或收到其他渠道提醒。", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(amount, { amount = it.take(18) }, label = { Text("支出金额（元）") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                HistoryPicker("账户", accounts.find { it.id == account }?.name ?: "请选择",
                    accounts.map { it.name to it.id }) { account = it }
                HistoryPicker("分类", categories.find { it.id == category }?.name ?: "未分类",
                    listOf("未分类" to null) + categories.map { it.name to it.id }) { category = it }
                if (category != null && row.merchant != null) Option("记住商家分类", "仅用于之后的提醒", rule) { rule = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton({ submit(true) }, enabled = !busy) { Text("忽略此提醒") }
            }
        }, confirmButton = { Button({ submit(false) }, enabled = !busy) { Text("确认入账") } },
        dismissButton = { TextButton({ close(null) }, enabled = !busy) { Text("返回") } })
}
