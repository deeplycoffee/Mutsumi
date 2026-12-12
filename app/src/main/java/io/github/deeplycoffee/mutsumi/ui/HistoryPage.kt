package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.Display
import io.github.deeplycoffee.mutsumi.data.Choice
import io.github.deeplycoffee.mutsumi.data.DayTotal
import io.github.deeplycoffee.mutsumi.data.EntryRow
import io.github.deeplycoffee.mutsumi.data.Group
import io.github.deeplycoffee.mutsumi.data.HistoryFilter
import io.github.deeplycoffee.mutsumi.ledger.Kind
import java.math.BigDecimal
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
@Composable
internal fun History(
    model: BookModel, unavailable: Boolean, display: Display,
    scroll: LazyListState, choices: List<Choice>
) {
    val colors = MaterialTheme.colorScheme
    val today = remember { LocalDate.now() }
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var selectedDate by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableStateOf("月历") }
    var query by rememberSaveable { mutableStateOf("") }
    var kindName by rememberSaveable { mutableStateOf<String?>(null) }
    var account by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var showVoided by rememberSaveable { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var lastVoided by remember { mutableStateOf<List<String>>(emptyList()) }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var confirmVoid by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val month = remember(monthText) { YearMonth.parse(monthText) }
    val kind = kindName?.let { runCatching { Kind.valueOf(it) }.getOrNull() }
    val anchor = selectedDate?.let(LocalDate::parse) ?: month.atDay(1)
    val weekStart = anchor.minusDays((anchor.dayOfWeek.value - 1).toLong())
    val filter = HistoryFilter(
        month = monthText,
        selectedDate = if (mode == "周历") null else selectedDate,
        rangeStart = if (mode == "周历") weekStart.toString() else null,
        rangeEnd = if (mode == "周历") weekStart.plusDays(7).toString() else null,
        kind = kind, account = account, category = category, text = query.trim(), showVoided = showVoided
    )
    LaunchedEffect(filter, model.historyRevision) {
        if (model.historyLoadedFilter != filter) {
            delay(180)
            if (model.historyLoadedFilter != filter) {
                scroll.scrollToItem(0)
                model.loadHistory(filter)
            }
        }
    }
    val entries = model.historyRows.orEmpty()
    val daily = model.historyDays.associateBy { it.date }
    val calendarDaily = model.historyCalendarDays.associateBy { it.date }
    val expense = model.historyDays.sumOf { it.expense }
    val income = model.historyDays.sumOf { it.income }
    val periodLabel = when {
        mode == "周历" -> "本周"
        selectedDate != null -> "当日"
        filter.active -> "筛选"
        else -> "本月"
    }

    LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = Section)) {
        item {
            BookHeader(if (selecting) "已选 ${selectedIds.size} 笔" else "流水") {
                TextButton(onClick = {
                    selecting = !selecting
                    selectedIds = emptySet()
                }) { Text(if (selecting) "完成" else "多选") }
            }
        }
        if (unavailable) {
            item { Text("账本暂时无法打开。请解锁设备后重启应用，保留本机数据。", Modifier.padding(Margin)) }
        } else {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = Margin), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        if (mode == "周历") {
                            val next = anchor.minusDays(7)
                            selectedDate = next.toString()
                            monthText = YearMonth.from(next).toString()
                        } else {
                            monthText = month.minusMonths(1).toString()
                            selectedDate = null
                        }
                    }, modifier = Modifier.semantics { contentDescription = "上一个${if (mode == "周历") "星期" else "月份"}" }) { Text("‹") }
                    Text("${month.year} 年 ${month.monthValue} 月", Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = {
                        if (mode == "周历") {
                            val next = anchor.plusDays(7)
                            selectedDate = next.toString()
                            monthText = YearMonth.from(next).toString()
                        } else {
                            monthText = month.plusMonths(1).toString()
                            selectedDate = null
                        }
                    }, modifier = Modifier.semantics { contentDescription = "下一个${if (mode == "周历") "星期" else "月份"}" }) { Text("›") }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Margin),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("列表", "周历", "月历").forEach { tab ->
                        FilterChip(selected = mode == tab, onClick = {
                            mode = tab
                            if (tab == "周历" && selectedDate == null) selectedDate = month.atDay(1).toString()
                        }, label = { Text(tab) })
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(start = Margin, end = Margin, top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(query, { query = it.take(80) }, Modifier.weight(1f), singleLine = true,
                        label = { Text("搜索备注") }, placeholder = { Text("输入关键词") })
                    OutlinedButton(onClick = { showFilters = true }) { Text("筛选") }
                }
            }
            if (mode == "月历") item {
                MonthCalendar(month, calendarDaily, selectedDate) { date ->
                    selectedDate = if (selectedDate == date.toString()) null else date.toString()
                }
            }
            if (mode == "周历") item {
                WeekCalendar(weekStart, daily, selectedDate) { date ->
                    selectedDate = date.toString()
                    monthText = YearMonth.from(date).toString()
                }
            }
            item {
                Surface(Modifier.fillMaxWidth().padding(horizontal = Margin, vertical = 8.dp),
                    shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLowest, tonalElevation = 1.dp) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("${periodLabel}支出", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            Text(historyAmount(expense, display.privateMode), style = MaterialTheme.typography.titleLarge)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${periodLabel}收入", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            Text(historyAmount(income, display.privateMode), style = MaterialTheme.typography.titleLarge,
                                color = colors.primary)
                        }
                    }
                }
            }
            if (filter.active) item {
                Row(Modifier.padding(horizontal = Margin), verticalAlignment = Alignment.CenterVertically) {
                    Text("已应用筛选", Modifier.weight(1f), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        selectedDate = null
                        kindName = null
                        account = null
                        category = null
                        query = ""
                        showVoided = false
                    }) { Text("清除") }
                }
            }
            if (selecting && selectedIds.isNotEmpty()) item {
                Button(onClick = { confirmVoid = true }, Modifier.fillMaxWidth().padding(horizontal = Margin)) {
                    Text("撤销所选 ${selectedIds.size} 笔")
                }
            }
            if (lastVoided.isNotEmpty() || actionMessage != null) item {
                Surface(Modifier.fillMaxWidth().padding(horizontal = Margin, vertical = 4.dp),
                    color = colors.secondaryContainer, shape = RoundedCornerShape(12.dp)) {
                    Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(actionMessage ?: "已撤销 ${lastVoided.size} 笔", Modifier.weight(1f),
                            color = colors.onSecondaryContainer, style = MaterialTheme.typography.bodyMedium)
                        if (lastVoided.isNotEmpty()) TextButton(onClick = {
                            scope.launch {
                                val restored = runCatching { model.restoreHistory(lastVoided) }.getOrDefault(false)
                                actionMessage = if (restored) "已恢复 ${lastVoided.size} 笔" else "无法恢复：关联记录状态已变化"
                                if (restored) {
                                    lastVoided = emptyList()
                                    selecting = false
                                    selectedIds = emptySet()
                                    model.loadHistory(filter)
                                }
                            }
                        }) { Text("撤销操作") }
                    }
                }
            }
            model.historyError?.let { error ->
                item {
                    Row(Modifier.fillMaxWidth().padding(Margin), verticalAlignment = Alignment.CenterVertically) {
                        Text(error, Modifier.weight(1f), color = colors.error)
                        TextButton(onClick = { model.loadHistory(filter) }) { Text("重试") }
                    }
                }
            }
            if (model.historyLoading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (entries.isEmpty() && !model.historyLoading && model.historyError == null) item {
                Text(if (filter.active) "没有符合条件的流水。" else "还没有流水，点下方 ＋ 记一笔。",
                    Modifier.padding(horizontal = Margin, vertical = 20.dp), color = colors.onSurfaceVariant)
            }
            entries.groupBy { it.bookDate }.forEach { (date, datedEntries) ->
                item(key = "date:$date") {
                    val total = daily[date]
                    Text(buildString {
                        append(LocalDate.parse(date).format(DateTimeFormatter.ofPattern("M月d日 · EEEE", java.util.Locale.CHINA)))
                        if (total != null) append("   支出 ${historyAmount(total.expense, display.privateMode)}")
                    }, Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        .fillMaxWidth().background(colors.primaryContainer, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onPrimaryContainer)
                }
                items(datedEntries, key = { it.id }) { entry ->
                    TransactionRow(entry, display.privateMode, true, choices,
                        selectionMode = selecting, selected = entry.id in selectedIds,
                        onClick = if (selecting && !entry.voided) ({
                            selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                        }) else null)
                }
            }
            if (model.historyHasMore) item {
                TextButton(onClick = { model.loadHistory(filter, append = true) },
                    Modifier.fillMaxWidth().padding(vertical = 10.dp)) { Text("加载更多流水") }
            }
        }
    }

    if (showFilters) {
        HistoryFilterDialog(filter, choices, onDismiss = { showFilters = false }, onApply = { applied ->
            kindName = applied.kind?.name
            account = applied.account
            category = applied.category
            showVoided = applied.showVoided
            query = applied.text
            selectedDate = applied.selectedDate
            showFilters = false
        })
    }
    if (confirmVoid) {
        AlertDialog(onDismissRequest = { confirmVoid = false },
            title = { Text("撤销所选流水？") },
            text = { Text("记录会保留并从余额、预算和汇总中排除；关联退款需要同时选中。可以在本页恢复。") },
            confirmButton = { TextButton(onClick = {
                confirmVoid = false
                val ids = selectedIds.toList()
                scope.launch {
                    val voided = runCatching { model.voidHistory(ids) }.getOrDefault(false)
                    if (voided) {
                        lastVoided = ids
                        actionMessage = "已撤销 ${ids.size} 笔"
                        selectedIds = emptySet()
                        selecting = false
                        model.loadHistory(filter)
                    } else actionMessage = "未撤销：请同时选择关联退款，或确认记录仍有效"
                }
            }) { Text("确认撤销") } },
            dismissButton = { TextButton(onClick = { confirmVoid = false }) { Text("返回") } })
    }
}

@Composable
private fun MonthCalendar(month: YearMonth, totals: Map<String, DayTotal>, selected: String?,
    onSelect: (LocalDate) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val offset = month.atDay(1).dayOfWeek.value - 1
    val days = (0 until month.lengthOfMonth()).map { month.atDay(it + 1) }
    val cells = List(offset) { null } + days
    Column(Modifier.fillMaxWidth().padding(horizontal = Margin, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    if (date == null) Spacer(Modifier.weight(1f).height(38.dp)) else {
                        val key = date.toString()
                        val active = totals[key]?.count?.let { it > 0 } == true
                        Column(Modifier.weight(1f).height(38.dp).padding(1.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (selected == key) colors.primaryContainer else Color.Transparent)
                            .clickable { onSelect(date) }.semantics { contentDescription = date.toString() },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium,
                                color = if (selected == key) colors.onPrimaryContainer else colors.onSurface)
                            Box(Modifier.size(4.dp).clip(RoundedCornerShape(50))
                                .background(if (active) colors.primary else Color.Transparent))
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f).height(38.dp)) }
            }
        }
    }
}

@Composable
private fun WeekCalendar(start: LocalDate, totals: Map<String, DayTotal>, selected: String?,
    onSelect: (LocalDate) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = Margin, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(7) { offset ->
            val date = start.plusDays(offset.toLong())
            val key = date.toString()
            val active = totals[key]?.count?.let { it > 0 } == true
            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                .background(if (selected == key) colors.primaryContainer else colors.surfaceContainerLowest)
                .clickable { onSelect(date) }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.CHINA),
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.bodyLarge,
                    color = if (selected == key) colors.onPrimaryContainer else colors.onSurface)
                Box(Modifier.size(4.dp).clip(RoundedCornerShape(50))
                    .background(if (active) colors.primary else Color.Transparent))
            }
        }
    }
}

@Composable
private fun HistoryFilterDialog(filter: HistoryFilter, choices: List<Choice>, onDismiss: () -> Unit,
    onApply: (HistoryFilter) -> Unit
) {
    var kind by remember(filter) { mutableStateOf(filter.kind?.name) }
    var account by remember(filter) { mutableStateOf(filter.account) }
    var category by remember(filter) { mutableStateOf(filter.category) }
    var showVoided by remember(filter) { mutableStateOf(filter.showVoided) }
    val accounts = choices.filter { it.type.account }
    val categories = choices.filter { it.type == Group.EXPENSE || it.type == Group.INCOME }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("组合筛选") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HistoryPicker("类型", kind?.let(::kindLabel) ?: "不限",
                    listOf("不限" to null) + Kind.entries.map { kindLabel(it.name) to it.name }) { kind = it }
                HistoryPicker("账户", choices.firstOrNull { it.id == account }?.let { it.name + if (it.archived) " · 已归档" else "" } ?: "不限",
                    listOf("不限" to null) + accounts.map { (it.name + if (it.archived) " · 已归档" else "") to it.id }) { account = it }
                HistoryPicker("分类", choices.firstOrNull { it.id == category }?.name ?: "不限",
                    listOf("不限" to null) + categories.map { it.name to it.id }) { category = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("显示已撤销", Modifier.weight(1f))
                    Switch(checked = showVoided, onCheckedChange = { showVoided = it })
                }
            }
        },
        confirmButton = { TextButton(onClick = { onApply(filter.copy(kind = kind?.let(Kind::valueOf), account = account,
            category = category, showVoided = showVoided)) }) { Text("应用") } },
        dismissButton = { TextButton(onClick = { onApply(filter.clearFilters()) }) { Text("清除筛选") } })
}

@Composable
private fun HistoryPicker(label: String, value: String, options: List<Pair<String, String?>>,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, Modifier.fillMaxWidth()) { Text("$label · $value") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (title, id) ->
                DropdownMenuItem(text = { Text(title) }, onClick = { onSelect(id); expanded = false })
            }
        }
    }
}

private fun kindLabel(name: String) = when (name) {
    "EXPENSE" -> "支出"
    "INCOME" -> "收入"
    "TRANSFER" -> "转账"
    "REFUND" -> "退款"
    "REPAYMENT" -> "还款"
    else -> "不限"
}

private fun historyAmount(minor: Long, hidden: Boolean) = if (hidden) "••••"
    else (if (minor < 0) "−" else "") + "¥" + BigDecimal.valueOf(minor, 2).abs().toPlainString()
