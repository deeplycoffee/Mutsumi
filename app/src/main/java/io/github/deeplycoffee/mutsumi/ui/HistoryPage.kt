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
import io.github.deeplycoffee.mutsumi.ledger.Span
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.painterResource
import io.github.deeplycoffee.mutsumi.R
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private val dayLabel = DateTimeFormatter.ofPattern("M月d日 · EEEE", java.util.Locale.CHINA)

@Composable
internal fun History(
    model: BookModel, unavailable: Boolean, display: Display,
    scroll: LazyListState, choices: List<Choice>
) {
    val colors = MaterialTheme.colorScheme
    val today = remember { LocalDate.now() }
    var refund by remember { mutableStateOf<io.github.deeplycoffee.mutsumi.data.EntryRow?>(null) }
    val calendar = model.calendar
    var monthText by rememberSaveable(calendar) { mutableStateOf(calendar.monthOf(today).toString()) }
    var selectedDate by rememberSaveable(calendar) { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableStateOf("月历") }
    var query by rememberSaveable { mutableStateOf("") }
    var kindName by rememberSaveable { mutableStateOf<String?>(null) }
    var account by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var showVoided by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var restoreId by remember { mutableStateOf<String?>(null) }
    var showFilters by remember { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var lastVoided by remember { mutableStateOf<List<String>>(emptyList()) }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var selection by remember { mutableStateOf<List<EntryRow>?>(null) }
    var lastEdit by remember { mutableStateOf<Pair<List<EntryRow>,List<EntryRow>>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val month = remember(monthText) { YearMonth.parse(monthText) }
    val kind = kindName?.let { runCatching { Kind.valueOf(it) }.getOrNull() }
    val span = calendar.span(month)
    val anchor = selectedDate?.let(LocalDate::parse) ?: today.takeIf { it in span } ?: span.start
    LaunchedEffect(display.privateMode) {
        if (display.privateMode) { query = ""; searching = false; selecting = false; selectedIds = emptyList() }
    }
    val weekStart = anchor.minusDays((anchor.dayOfWeek.value - 1).toLong())
    val filter = HistoryFilter(
        month = monthText, calendar = calendar, scope = model.selection,
        selectedDate = if (mode == "周历") null else selectedDate,
        rangeStart = if (mode == "周历") weekStart.toString() else null,
        rangeEnd = if (mode == "周历") weekStart.plusDays(7).toString() else null,
        kind = kind, account = account, category = category, text = query.trim(), showVoided = showVoided
    )
    LaunchedEffect(filter, model.historyRevision) {
        if (model.historyLoadedFilter != filter) {
            if (model.historyLoadedFilter != null) scroll.scrollToItem(0)
            model.loadHistory(filter)
        }
    }
    val entries = model.historyRows.orEmpty()
    val grouped = remember(entries) { entries.groupBy { it.bookDate } }
    val daily = remember(model.historyDays) { model.historyDays.associateBy { it.date } }
    val calendarDaily = remember(model.historyCalendarDays) { model.historyCalendarDays.associateBy { it.date } }
    val nearEnd by remember(scroll) {
        derivedStateOf {
            val layout = scroll.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= 0 && last >= layout.totalItemsCount - 8
        }
    }
    LaunchedEffect(nearEnd, selecting, filter) {
        if (nearEnd && !selecting && model.historyLoadedFilter == filter && model.historyError == null) {
            model.loadHistory(filter, append = true)
        }
    }
    val expense = model.historyDays.sumOf { it.expense }
    val income = model.historyDays.sumOf { it.income }
    val periodLabel = when {
        mode == "周历" -> "本周"
        selectedDate != null -> "当日"
        filter.active -> "筛选"
        else -> "本月"
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), state = scroll, contentPadding = PaddingValues(bottom = Section)) {
            item {
                BookHeader(if (selecting) "已选 ${selectedIds.size} 笔" else "流水",model.scopeLabel) {
                    if (!display.privateMode) IconButton(onClick = { searching = !searching; query = "" }) {
                        Icon(Icons.Outlined.Search, "搜索")
                    }
                    IconButton(onClick = { showFilters = true }) {
                        Icon(painterResource(R.drawable.ic_filter), "筛选", tint = if (filter.active) colors.primary else colors.onSurface)
                    }
                    if (!display.privateMode) TextButton(onClick = {
                        selecting = !selecting
                        selectedIds = emptyList()
                    }) { Text(if (selecting) "完成" else "多选") }
                }
            }
            if (unavailable) {
                item { Text("账本暂时无法打开。请解锁设备后重启应用，保留本机数据。", Modifier.padding(Margin)) }
            } else {
                item {
                    fun move(step: Long) {
                        if (mode == "周历") {
                            val date = anchor.plusWeeks(step)
                            selectedDate = date.toString()
                            monthText = calendar.monthOf(date).toString()
                        } else {
                            monthText = month.plusMonths(step).toString()
                            selectedDate = null
                        }
                    }
                    val period = if (mode == "周历") "星期" else "月份"
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ move(-1) }, Modifier.semantics { contentDescription = "上一个$period" }) { Text("‹") }
                        val away = month != calendar.monthOf(today) || mode == "周历" && today !in weekStart..weekStart.plusDays(6)
                        Text(if (month.year == today.year) "${month.monthValue}月" else "${month.year}\n${month.monthValue}月",
                            modifier = Modifier.heightIn(min = 48.dp).clickable(enabled = away,onClickLabel = "回到本月") {
                                monthText = calendar.monthOf(today).toString()
                                selectedDate = null
                            }.wrapContentHeight(),color = if (away) colors.primary else colors.onSurface,
                            style = MaterialTheme.typography.titleMedium)
                        IconButton({ move(1) }, Modifier.semantics { contentDescription = "下一个$period" }) { Text("›") }
                        Row(Modifier.weight(1f).selectableGroup().padding(end = 12.dp).background(colors.surfaceContainer,CircleShape)
                            .padding(horizontal = 3.dp)) {
                            listOf("月历", "周历", "列表").forEach { tab ->
                                Box(Modifier.heightIn(min = 48.dp).weight(1f)
                                    .selectable(mode == tab,role = Role.Tab) { mode = tab }, contentAlignment = Alignment.Center) {
                                    Text(tab, Modifier.fillMaxWidth().background(
                                        if (mode == tab) colors.primary else Color.Transparent, CircleShape)
                                        .padding(vertical = 6.dp), textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (mode == tab) colors.onPrimary else colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                if (calendar.payday != 1 && mode != "周历") item {
                    Text(span.label(), Modifier.padding(horizontal = Margin), style = MaterialTheme.typography.labelMedium)
                }
                if (searching && !display.privateMode) item {
                    OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth().padding(horizontal = Margin),
                        singleLine = true, label = { Text("搜索备注") })
                }
                if (mode == "月历") item {
                    MonthCalendar(span, calendarDaily, selectedDate, today) { date ->
                        selectedDate = if (selectedDate == date.toString()) null else date.toString()
                    }
                }
                if (mode == "周历") item {
                    WeekCalendar(weekStart, daily, anchor.toString()) { date ->
                        selectedDate = date.toString()
                        monthText = calendar.monthOf(date).toString()
                        mode = "列表"
                    }
                }
                item {
                    Surface(Modifier.fillMaxWidth().padding(horizontal = Margin, vertical = 8.dp),
                        shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLowest, tonalElevation = 1.dp) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("${periodLabel}支出", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                                Text(funds(expense, display.privateMode), style = MaterialTheme.typography.titleLarge)
                            }
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                Text("${periodLabel}收入", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                                Text(funds(income, display.privateMode), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.End,
                                    color = colors.primary)
                            }
                        }
                    }
                }
                if (!selecting && !searching && !filter.active && display.company > 0 &&
                    (display.chibi || display.dialogue) && (display.company > 1 || month == calendar.monthOf(today))) {
                    item(key = "companion") { HistoryCompanion(model,scroll) }
                }
                if (filter.active || selectedDate != null && mode != "周历") item {
                    Row(Modifier.padding(horizontal = Margin), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (selectedDate != null && mode != "周历") selectedDate.orEmpty() else "已应用筛选", Modifier.weight(1f), color = colors.onSurfaceVariant,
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
                if (lastVoided.isNotEmpty() || actionMessage != null) item {
                    Surface(Modifier.fillMaxWidth().padding(horizontal = Margin, vertical = 4.dp),
                        color = colors.secondaryContainer, shape = RoundedCornerShape(12.dp)) {
                        Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(actionMessage ?: "已撤销 ${lastVoided.size} 笔", Modifier.weight(1f),
                                color = colors.onSecondaryContainer, style = MaterialTheme.typography.bodyMedium)
                            lastEdit?.let { edit ->
                                TextButton({
                                    scope.launch {
                                        actionMessage = runCatching { model.undoCategories(edit.second, edit.first) }
                                            .fold({ "已撤回改类" }, { "流水已变更，未覆盖" })
                                        lastEdit = null
                                    }
                                }) { Text("撤回改类") }
                            }
                            if (lastVoided.isNotEmpty()) TextButton(onClick = {
                                scope.launch {
                                    val restored = runCatching { model.restoreHistory(lastVoided) }.getOrDefault(false)
                                    actionMessage = if (restored) "已恢复 ${lastVoided.size} 笔" else "无法恢复：关联记录状态已变化"
                                    if (restored) {
                                        lastVoided = emptyList()
                                        selecting = false
                                        selectedIds = emptyList()
                                        model.loadHistory(filter)
                                    }
                                }
                            }) { Text("恢复") }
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
                if (model.historyLoading && entries.isEmpty()) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (entries.isEmpty() && !model.historyLoading && model.historyError == null) item {
                    Text(if (filter.active) "没有符合条件的流水。" else "还没有流水，点下方 ＋ 记一笔。",
                        Modifier.padding(horizontal = Margin, vertical = 20.dp), color = colors.onSurfaceVariant)
                }
                grouped.forEach { (date, datedEntries) ->
                    item(key = "date:$date", contentType = "day") {
                        val total = daily[date]
                        Text(buildString {
                            append(LocalDate.parse(date).format(dayLabel))
                            if (total != null) {
                                if (total.expense != 0L || total.income == 0L) append("   支出 ${funds(total.expense, display.privateMode)}")
                                if (total.income != 0L) append("   收入 ${funds(total.income, display.privateMode)}")
                            }
                        }, Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            .fillMaxWidth().background(colors.primaryContainer, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onPrimaryContainer)
                    }
                    items(datedEntries, key = { it.id }, contentType = { "transaction" }) { entry ->
                        TransactionRow(entry, display.privateMode, false, choices,
                            selectionMode = selecting, selected = entry.id in selectedIds,
                            onClick = if (selecting) ({
                                selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                            }) else if (entry.voided && !selecting) ({ restoreId = entry.id })
                            else if (!display.privateMode && !selecting && entry.kind == Kind.EXPENSE) ({ refund = entry }) else null)
                    }
                }

                if (model.historyHasMore) item(key = "more") {
                    TextButton(onClick = { model.loadHistory(filter, append = true) },
                        Modifier.fillMaxWidth().padding(vertical = 10.dp), enabled = !model.historyLoading) {
                        Text(if (model.historyLoading) "正在加载…" else "加载更多流水")
                    }
                }
            }
        }

        if (selecting) {
            Surface(color = colors.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(horizontal = Margin, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (showVoided) {
                        var expanded by remember { mutableStateOf(false) }
                        Box {
                            TextButton({ expanded = true }) { Text("选已加载") }
                            DropdownMenu(expanded, { expanded = false }) {
                                listOf(false, true).forEach { removed ->
                                    DropdownMenuItem(text = { Text(if (removed) "仅已撤销" else "仅正常流水") }, onClick = {
                                        selectedIds = entries.filter { it.voided == removed }.map { it.id }
                                        expanded = false
                                    })
                                }
                            }
                        }
                    } else TextButton({
                        selectedIds = (selectedIds + entries.map { it.id }).distinct()
                    }) { Text("选已加载") }
                    TextButton({ selectedIds = emptyList() }) { Text("清空") }
                    Button({
                        busy = true
                        val ids = selectedIds
                        scope.launch {
                            selection = runCatching { model.selectedRows(ids) }.getOrNull()
                            if (selection == null) actionMessage = "选择已变化，请重新选择"
                            busy = false
                        }
                    }, Modifier.weight(1f), enabled = !busy && selectedIds.isNotEmpty()) {
                        Text("处理 ${selectedIds.size} 笔")
                    }
                }
            }
        }
    }

    if (!display.privateMode) refund?.let { row ->
        RefundDialog(model, row) { refund = null; actionMessage = it }
    }
    restoreId?.let { id ->
        AlertDialog(onDismissRequest = { restoreId = null }, title = { Text("恢复这笔流水？") },
            text = { Text(if (entries.any { it.id == id && it.peerId != null }) "跨币种转账的两端将一起恢复。" else "恢复后将重新计入余额与汇总，退款需先恢复原消费。") },
            confirmButton = { TextButton(onClick = {
                restoreId = null
                scope.launch {
                    val ok = runCatching { model.restoreHistory(listOf(id)) }.getOrDefault(false)
                    lastVoided = emptyList()
                    actionMessage = if (ok) "已恢复 1 笔" else "无法恢复，请检查原消费与可退额度"
                }
            }) { Text("确认恢复") } },
            dismissButton = { TextButton({ restoreId = null }) { Text("返回") } })
    }
    if (showFilters) {
        HistoryFilterDialog(model, filter, choices, onDismiss = { showFilters = false }, onApply = { applied ->
            kindName = applied.kind?.name
            account = applied.account
            category = applied.category
            showVoided = applied.showVoided
            query = applied.text
            if (mode != "周历") selectedDate = applied.selectedDate
            showFilters = false
        })
    }
    if (!display.privateMode) selection?.let { rows ->
        BatchActions(model, rows, { selection = null }) { action, after ->
            lastEdit = after?.let { rows to it }
            lastVoided = if (action == "删除") rows.map { it.id } else emptyList()
            actionMessage = "已$action ${rows.size} 笔"
            selectedIds = emptyList()
            selecting = false
            selection = null
            scope.launch { scroll.scrollToItem(0) }
        }
    }
}

@Composable
private fun MonthCalendar(span: Span, totals: Map<String, DayTotal>, selected: String?, today: LocalDate,
    onSelect: (LocalDate) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val weeks = remember(span) {
        val offset = span.start.dayOfWeek.value - 1
        (List(offset) { null } + List(span.days) { span.start.plusDays(it.toLong()) }).chunked(7)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Margin, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    if (date == null) Spacer(Modifier.weight(1f).heightIn(min = 48.dp)) else {
                        val key = date.toString()
                        val active = totals[key]?.count?.let { it > 0 } == true
                        val fill = when {
                            selected == key -> colors.primary
                            date == today -> colors.primaryContainer
                            active -> colors.surfaceContainer
                            else -> Color.Transparent
                        }
                        val ink = if (selected == key) colors.onPrimary else colors.primary
                        Column(Modifier.weight(1f).heightIn(min = 48.dp).clickable { onSelect(date) }
                            .padding(2.dp).background(fill, RoundedCornerShape(12.dp)).semantics { contentDescription = date.toString() },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(if (date.dayOfMonth == 1 && date != span.start) "${date.monthValue}/1" else date.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium,
                                color = if (selected == key || date == today) ink else colors.onSurface)
                            Box(Modifier.size(4.dp).background(if (active) ink else Color.Transparent,CircleShape))
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f).heightIn(min = 48.dp)) }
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
                .background(if (selected == key) colors.primary else Color.Transparent)
                .clickable { onSelect(date) }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.CHINA),
                    style = MaterialTheme.typography.labelMedium, color = if (selected == key) colors.onPrimary else colors.onSurfaceVariant)
                Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.bodyLarge,
                    color = if (selected == key) colors.onPrimary else colors.onSurface)
                Box(Modifier.size(4.dp).clip(RoundedCornerShape(50))
                    .background(if (active && selected == key) Amber else if (active) colors.primary else Color.Transparent))
            }
        }
    }
}

@Composable
private fun HistoryFilterDialog(model: BookModel, filter: HistoryFilter, choices: List<Choice>, onDismiss: () -> Unit,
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        HistoryPicker("分类", choices.firstOrNull { it.id == category }?.name ?: "不限",
                            listOf("不限" to null) + categories.map { it.name to it.id }) { category = it }
                    }
                    val group = when (kind) {
                        Kind.INCOME.name -> Group.INCOME
                        Kind.EXPENSE.name -> Group.EXPENSE
                        else -> null
                    }
                    AddCategory(model, group) { category = it }
                }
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
internal fun HistoryPicker(label: String, value: String, options: List<Pair<String, String?>>,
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
