package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import io.github.deeplycoffee.mutsumi.capture.Source
import io.github.deeplycoffee.mutsumi.capture.suggest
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
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var undo by remember { mutableStateOf<Candidate?>(null) }
    var pending by rememberSaveable { mutableStateOf(initialPending) }
    var limit by rememberSaveable { mutableIntStateOf(30) }
    var selected by remember { mutableStateOf<Candidate?>(null) }
    var clear by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val hidden = model.display.privateMode
    val records by remember(pending, limit, filter) {
        model.records(limit + 1, pending, filter).catch { message = "读取失败，请返回重试" }
    }.collectAsState(null)
    val rows = records.orEmpty()
    val front = rows.firstOrNull()?.takeIf { pending && !hidden && filter in listOf(0, 2) && it.quickAccount(model.choices) != null }
    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SubHeader(if (pending) "待确认" else "识别记录", back) }
                TextButton({ pending = !pending; limit = 30; filter = 0 }) { Text(if (pending) "识别记录" else "待确认") }
            }
            if (pending) Row {
                listOf("全部", "疑似重复", "待补全", "退款").forEachIndexed { i, name ->
                    val colors = MaterialTheme.colorScheme
                    TextButton({ filter = i; limit = 30 }, Modifier.weight(if (i == 1) 1.4f else 1f),
                        contentPadding = PaddingValues(2.dp), colors = ButtonDefaults.textButtonColors(
                            containerColor = if (filter == i) colors.primary else colors.surfaceContainer,
                            contentColor = if (filter == i) colors.onPrimary else colors.onSurface)) { Text(name) }
                }
            } else TextButton({ clear = true }) { Text("清空已处理记录") }
            if (pending && filter in listOf(0, 2)) InstantDeck(model, front, Modifier.padding(vertical = 8.dp), compare = true)
            if (front == null && model.display.artwork && rows.isNotEmpty()) Peek()
            if (!pending) SectionLabel("近 30 天及全部待确认")
            message?.let { Text(it) }
            if (records != null && rows.isEmpty()) Text(if (filter != 0) "没有符合条件的提醒" else if (pending) "已全部核对" else "暂无识别记录", Modifier.padding(Margin))
        }
        items(rows.take(limit).filterNot { it.id == front?.id }, key = { it.id }) { row ->
            val kind = if (row.refund) "退款" else if (row.income) "收入" else "支出"
            val matches by key(row.minor, row.state, hidden) {
                if (row.state == "待确认" && row.minor != null && !hidden)
                    remember { model.matches(row, row.minor).catch { message = "比对失败，请重新核对" } }.collectAsState(emptyList())
                else remember { mutableStateOf(emptyList<EntryRow>()) }
            }
            if (matches.isNotEmpty()) {
                Comparison(model, row, matches, { selected = row }) { message = it }
            } else Surface(Modifier.fillMaxWidth().padding(vertical = 5.dp), shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val icon = when (row.source) {
                            Source.WeChat, Source.Receipt -> R.drawable.ic_wechat
                            Source.Alipay, Source.AlipayReceipt -> R.drawable.ic_alipay
                            else -> R.drawable.ic_wallet
                        }
                        Icon(painterResource(icon), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(row.source.title + "  ·  " + stamp(row.time, row.zone), style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (hidden) kind else row.merchant ?: if (!row.refund && row.state == "待确认") (if (row.income) "待补来源" else "待补商家") else kind, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        MoneyText(row.minor?.let { yuan(it, hidden) } ?: "待补全", row.refund)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$kind · " + when {
                            row.state != "待确认" -> row.state
                            row.minor == null -> "金额隐藏"
                            row.refund -> "待关联原消费"
                            else -> "待确认 · 未计入预算"
                        }, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        if (hidden) Text("隐私模式")
                        else if (row.state == "待确认") FilledTonalButton({ selected = row }) { Text("核对") }
                        else TextButton({ undo = row }) { Text("撤回决定") }
                    }
                }
            }
        }
        if (rows.size > limit) item { TextButton({ limit += 30 }) { Text("加载更多") } }
    }
    if (!hidden) undo?.let { row ->
        AlertDialog(onDismissRequest = { undo = null }, title = { Text("退回待确认？") },
            text = { Text(if (row.previousNote != null) "还原原流水备注，余额不变。" else if (row.entryId == null || row.state == "已合并") "保留原有流水，余额不变。"
                else "同时撤销这笔流水，重新计算余额与预算。商家规则保留。") },
            confirmButton = { TextButton({
                undo = null
                scope.launch {
                    message = if (runCatching { model.undo(row) }.getOrDefault(false)) "已退回待确认"
                    else "请先撤回合并或退款，并检查流水是否已撤销"
                }
            }) { Text("撤回") } }, dismissButton = { TextButton({ undo = null }) { Text("返回") } })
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Review(model: BookModel, row: Candidate, close: (String?) -> Unit) {
    val choices = model.choices.filterNot { it.archived }
    val accounts = choices.filter { it.type.account }
    val categories = choices.filter { it.type == if (row.income) Group.INCOME else Group.EXPENSE }
    var account by remember { mutableStateOf(accounts.find { it.id == (row.proposedAccount ?: row.source.account) }?.id) }
    var category by remember { mutableStateOf(categories.find { it.id == row.category }?.id) }
    var amount by remember { mutableStateOf(row.minor?.let { Money(it, "CNY").decimal() }.orEmpty()) }
    var rule by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var original by remember { mutableStateOf<Refundable?>(null) }
    val minor = runCatching { Money.parse(amount).minor }.getOrNull()
    val related by remember(row) { model.related(row).catch { error = "其他提醒读取失败" } }.collectAsState(emptyList())
    var paired by remember(minor) { mutableStateOf<Candidate?>(null) }
    var shop by remember { mutableStateOf(row.merchant.orEmpty()) }
    val recent by remember { model.recentShops.catch { error = "最近商家读取失败" } }.collectAsState(emptyList())
    val rules by remember { model.rules.catch { error = "分类规则读取失败" } }.collectAsState(emptyList())
    var chosenCategory by remember { mutableStateOf(false) }
    fun changeShop(value: String) {
        shop = value.take(80)
        val name = shop.trim()
        val suggestion = rules.find { it.merchant == name }?.category ?: suggest(name)
        if (!chosenCategory) category = categories.find { it.id == suggestion }?.id
        rule = false
    }
    val matches by key(minor) {
        if (minor == null) remember { mutableStateOf<List<EntryRow>?>(emptyList()) }
        else remember { model.matches(row, minor).catch { error = "比对失败，请返回重试" } }.collectAsState(null)
    }
    fun submit(ignore: Boolean) {
        if (busy) return
        val money = if (ignore) null else runCatching { Money.parse(amount) }.getOrNull()
        if (!ignore && row.refund && (original == null || money == null || money.minor > original!!.remaining)) {
            error = "请选择原消费，退款不能超过可退金额"
            return
        }
        if (!ignore && (money == null || (!row.refund && account == null))) {
            error = "请选择账户，并输入有效金额"
            return
        }
        busy = true
        scope.launch {
            runCatching { model.resolve(row, money, account.orEmpty(), category, rule, original?.entry?.id, matches.orEmpty().map { it.id }, paired, shop.takeUnless { row.refund }) }
                .onSuccess { close(if (!it) "记录已变化，请重新核对" else if (ignore) "已忽略" else "已记入流水") }
                .onFailure { error = "未保存，请检查账户和分类后重试"; busy = false }
        }
    }
    ModalBottomSheet(onDismissRequest = { if (!busy) close(null) },
        containerColor = MaterialTheme.colorScheme.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Margin).imePadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (row.refund) "核对退款" else if (row.income) "核对收入" else "核对支出", style = MaterialTheme.typography.headlineMedium)
            Text(row.source.title + " · " + stamp(row.time, row.zone), style = MaterialTheme.typography.bodyMedium)
            if (!matches.isNullOrEmpty()) {
                Text("分别保留将新增一笔，以下流水仍保留")
                matches.orEmpty().forEach { match ->
                    Text(match.summary(model), style = MaterialTheme.typography.bodyMedium)
                    TextButton({
                        busy = true
                        scope.launch {
                            if (runCatching { model.merge(row, match.id, minor) }.getOrDefault(false)) close("已合并，余额不变")
                            else { error = "记录已变化，请重新核对"; busy = false }
                        }
                    }, enabled = !busy) { Text("合并到这笔 · 余额不变") }
                }
            }
            OutlinedTextField(amount, {
                if (it != amount && paired != null) { paired = null; changeShop(row.merchant.orEmpty()) }
                amount = it.take(18)
            }, Modifier.fillMaxWidth(), label = { Text(if (row.refund) "退款金额（元）" else if (row.income) "收入金额（元）" else "支出金额（元）") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            if (row.refund) OriginalPicker(model, row, original) { original = it }
            else {
                OutlinedTextField(shop, ::changeShop, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("商家（选填）") }, placeholder = { Text("只收到金额？也可以直接选分类") })
                if (!row.income && row.merchant == null && recent.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("最近", style = MaterialTheme.typography.labelMedium)
                        recent.forEach { name -> SuggestionChip({ changeShop(name) }, { Text(name) }) }
                    }
                }
                if (minor != null && minor == row.minor && related.isNotEmpty()) {
                    SectionLabel("附近同额提醒 · 可关联为一笔")
                    related.forEach { other ->
                        Option(other.merchant ?: other.source.title,
                            other.source.title + " · " + stamp(other.time, other.zone), paired == other) {
                            paired = if (it) other else null
                            if (row.merchant != null || paired?.merchant != null || !it) changeShop(row.merchant ?: paired?.merchant.orEmpty())
                            if (!chosenCategory) category = row.category ?: paired?.category
                            rule = false
                        }
                    }
                }
                HistoryPicker("账户", accounts.find { it.id == account }?.name ?: "请选择",
                    accounts.map { it.name to it.id }) { account = it }
                ExpensePicker(model, category, row.income) { category = it; chosenCategory = true }
                if (!row.income && category != null && shop.isNotBlank()) Option("记住商家分类", "仅用于之后的提醒", rule) { rule = it }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button({ submit(false) }, Modifier.fillMaxWidth(), enabled = !busy && matches != null) {
                Text(if (!matches.isNullOrEmpty()) "分别保留" else "确认入账")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ submit(true) }, enabled = !busy) { Text("忽略此提醒") }
                TextButton({ close(null) }, enabled = !busy) { Text("返回") }
            }
        }
    }
}

@Composable
internal fun ExpensePicker(model: BookModel, current: String?, income: Boolean = false, choose: (String?) -> Unit) {
    val group = if (income) Group.INCOME else Group.EXPENSE
    val options = model.choices.filter { !it.archived && it.type == group }
    var adding by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            HistoryPicker("分类", options.find { it.id == current }?.name ?: "未分类",
                listOf("未分类" to null) + options.map { it.name to it.id }, choose)
        }
        TextButton({ adding = true }) { Text("＋ 新增") }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        AlertDialog(onDismissRequest = { if (!busy) adding = false }, title = { Text("新增" + group.label) },
            text = {
                OutlinedTextField(name, { name = it.take(16); failed = false }, singleLine = true,
                    label = { Text("分类名称") }, isError = failed,
                    supportingText = { Text(if (failed) "未保存，请检查是否重名" else "保存到本机分类，取消核对仍保留") })
            }, confirmButton = {
                Button({
                    busy = true
                    val item = Choice(java.util.UUID.randomUUID().toString(), group, name.trim())
                    scope.launch {
                        failed = !model.storeChoice(item)
                        if (!failed) { choose(item.id); adding = false }
                        busy = false
                    }
                }, enabled = !busy && name.isNotBlank()) { Text("保存并选用") }
            }, dismissButton = { TextButton({ adding = false }, enabled = !busy) { Text("取消") } })
    }
}
