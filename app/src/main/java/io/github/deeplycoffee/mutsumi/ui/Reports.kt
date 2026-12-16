package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.LocalDate
import java.time.YearMonth
import android.app.DatePickerDialog
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.luminance
import io.github.deeplycoffee.mutsumi.R
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.flow.catch

internal fun BookModel.categoryName(id: String) = when (id) {
    "" -> "全部支出"
    "#fee" -> "手续费"
    else -> choices.find { it.id == id }?.name ?: "未分类"
}

internal fun Span.label() = when {
    days == 1 -> start.toString()
    this == Span.month(start) -> "${start.year} 年 ${start.monthValue} 月"
    else -> "$start 至 $end"
}

@Composable
internal fun DateButton(day: LocalDate, label: String, pick: (LocalDate) -> Unit) {
    val open = datePicker(day, pick = pick)
    TextButton(open) { Text(label) }
}

@Composable
internal fun datePicker(day: LocalDate, pastOnly: Boolean = false, pick: (LocalDate) -> Unit): () -> Unit {
    val context = LocalContext.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    val theme = when (LocalStyle.current) {
        "Mortis·舞台" -> if (dark) R.style.CalendarStageNight else R.style.CalendarStage
        "雨音" -> if (dark) R.style.CalendarRainNight else R.style.CalendarRain
        else -> if (dark) R.style.CalendarDailyNight else R.style.CalendarDaily
    }
    var visible by rememberSaveable { mutableStateOf(false) }
    val onPick by rememberUpdatedState(pick)
    if (visible) DisposableEffect(context, theme, day) {
        val localized = ContextThemeWrapper(context, theme).apply {
            applyOverrideConfiguration(Configuration().apply { setLocale(java.util.Locale.SIMPLIFIED_CHINESE) })
        }
        val dialog = DatePickerDialog(localized, theme, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) },
            day.year, day.monthValue - 1, day.dayOfMonth)
        if (pastOnly) dialog.datePicker.maxDate = System.currentTimeMillis()
        val secure = android.view.WindowManager.LayoutParams.FLAG_SECURE
        if (((context as? android.app.Activity)?.window?.attributes?.flags ?: 0) and secure != 0) {
            dialog.window?.addFlags(secure)
        }
        dialog.setOnDismissListener { visible = false }
        dialog.show()
        onDispose { dialog.setOnDismissListener(null); dialog.dismiss() }
    }
    return { visible = true }
}

@Composable
internal fun PeriodBar(label: String, shift: (Long) -> Unit, center: @Composable () -> Unit = { Text(label) }) {
    Row(Modifier.fillMaxWidth().pointerInput(label) {
        var distance = 0f
        detectHorizontalDragGestures(onDragStart = { distance = 0f }, onDragEnd = {
            if (kotlin.math.abs(distance) > 56.dp.toPx()) shift(if (distance < 0) 1 else -1)
        }) { _, offset -> distance += offset }
    }, verticalAlignment = Alignment.CenterVertically) {
        TextButton({ shift(-1) }) { Text("‹", fontSize = 25.sp) }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { center() }
        TextButton({ shift(1) }) { Text("›", fontSize = 25.sp) }
    }
}

@Composable
internal fun WithInsights(model: BookModel, span: Span, previous: Span? = null, summaryOnly: Boolean = false,
                          content: @Composable (Snapshot) -> Unit) {
    var retry by remember { mutableIntStateOf(0) }
    key(span, previous, retry, model.calendar) {
        var error by remember { mutableStateOf(false) }
        val data by remember { model.insights(span, previous, summaryOnly).catch { error = true } }.collectAsState(null)
        when {
            error -> TextButton({ retry++ }) { Text("读取失败，点此重试") }
            data == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            else -> content(requireNotNull(data))
        }
    }
}

@Composable
internal fun Reports(model: BookModel) {
    val calendar = model.calendar
    val current = calendar.periodOf(LocalDate.now())
    var start by rememberSaveable(calendar) { mutableStateOf(current.start.toString()) }
    var end by rememberSaveable(calendar) { mutableStateOf(current.end.toString()) }
    var period by rememberSaveable(calendar) { mutableStateOf(Period.MONTH) }
    var planning by rememberSaveable { mutableStateOf(false) }
    var numbers by rememberSaveable { mutableStateOf(false) }
    val span = Span(LocalDate.parse(start), LocalDate.parse(end))
    fun show(range: Span, mode: Period = period) {
        if (range.start.year !in 2..9997 || range.end.year !in 2..9997) return
        start = range.start.toString()
        end = range.end.toString()
        period = mode
    }
    if (model.display.privateMode) {
        BookHeader("统计")
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("隐私模式已隐藏报表") }
        return
    }
    var album by rememberSaveable { mutableStateOf(false) }
    if (album) {
        AlbumPage(model, if (period == Period.MONTH) calendar.monthOf(span.start).year else span.start.year,
            back = { album = false },
            open = { show(calendar.span(it), Period.MONTH); album = false })
        return
    }
    val scroll = key(span) { rememberScrollState() }
    if (planning) {
        androidx.activity.compose.BackHandler { planning = false }
        BudgetPage(model, calendar.monthOf(if (LocalDate.now() in span) LocalDate.now() else span.start), "统计") { planning = false }
        return
    }
    val previous = calendar.shift(span,period, -1)
    var custom by remember { mutableStateOf(false) }
    Column {
        BookHeader("统计",model.scopeLabel) {
            TextButton({ album = true }) { Text("画册") }
            TextButton({ numbers = !numbers }) { Text(if (numbers) "图表" else "数字表") }
            FilledTonalButton({ planning = true }) { Text("预算") }
        }
        BookTabs(listOf("周","月","季","年","自定义"), period.ordinal, Modifier.padding(horizontal = Margin)) { i ->
            val day = LocalDate.now().takeIf { it in span } ?: span.start
            when (val mode = Period.entries[i]) {
                Period.WEEK -> show(Span.week(day), mode)
                Period.MONTH -> show(calendar.periodOf(day), mode)
                Period.QUARTER -> show(Span.quarter(day), mode)
                Period.YEAR -> show(Span.year(day), mode)
                Period.CUSTOM -> custom = true
            }
        }
        PeriodBar(span.label(), { show(calendar.shift(span,period, it)) }) {
            DateButton(span.start, span.label()) { day ->
                when (period) {
                    Period.MONTH -> show(calendar.periodOf(day))
                    Period.YEAR -> show(Span.year(day))
                    Period.QUARTER -> show(Span.quarter(day))
                    Period.WEEK -> show(Span.week(day))
                    Period.CUSTOM -> show(Span(day, day.plusDays(span.days - 1L)))
                }
            }
        }
        WithInsights(model, span, previous) { data ->
            val results by produceState<Pair<Breakdown,Breakdown>?>(null,data,span,previous) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    data.breakdown(span) to data.breakdown(previous)
                }
            }
            val (report,prior) = results ?: return@WithInsights
            var detail by remember(data) { mutableStateOf<Pair<String, List<Line>>?>(null) }
            var trend by remember { mutableStateOf<Pair<String,Role>?>(null) }
            val open: (String, List<Line>) -> Unit = { title, rows -> detail = title to rows }
            Column(Modifier.verticalScroll(scroll).padding(horizontal = Margin),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Categories(model, report, numbers, open)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(report.comparison(prior, model.selection.currency), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton({ open("收入\n${span.label()}",report.incomes) }) { Text("收入 ${funds(report.income,false)} ›") }
                }
                HorizontalDivider()
                SixMonths(data.trend, numbers) { month, role -> trend = month to role }
                if (period == Period.MONTH) CategoryMeters(model,data,data.budgets(LocalDate.now().takeIf { it in span } ?: span.start))
                HeatCalendar(report, numbers, open)
                MerchantRank(model,report,prior,open)
                if (model.display.company == 3) key(span) { CompanionLine(model.display, Scene.REPORT) }
                Spacer(Modifier.height(Section))
            }
            trend?.let { (month, role) ->
                val range = calendar.span(YearMonth.parse(month))
                WithInsights(model,range) { monthly ->
                    val rows = monthly.rows.filter { it.date in range && it.role == role }
                    Statement(model,range.label() + if (role == Role.INCOME) " · 收入" else " · 净支出",rows) { trend = null }
                }
            }
            detail?.let { (name, rows) -> Statement(model, name, rows) { detail = null } }
        }
    }
    if (custom) {
        var from by remember { mutableStateOf(span.start) }
        var to by remember { mutableStateOf(span.end) }
        AlertDialog(onDismissRequest = { custom = false }, title = { Text("自定义区间") }, text = {
            Column {
                Row {
                    listOf(7,30).forEach { days ->
                        TextButton({
                            to = LocalDate.now()
                            from = to.minusDays(days - 1L)
                        }) { Text("近 ${days} 天") }
                    }
                }
                DateButton(from, "从  $from") { from = it }
                DateButton(to, "至  $to") { to = it }
                if (from > to) Text("结束日期应不早于开始日期")
            }
        }, confirmButton = { TextButton({ show(Span(from,to),Period.CUSTOM); custom = false }, enabled = from <= to) { Text("查看") } })
    }
}

@Composable
internal fun Statement(model: BookModel, title: String, rows: List<Line>, close: () -> Unit) {
    Dialog(close) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.fillMaxWidth().heightIn(max = 570.dp).padding(vertical = 12.dp)) {
                Row(Modifier.padding(horizontal = Margin).heightIn(max = 160.dp).verticalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(close) { Text("关闭") }
                }
                Text("${rows.size} 笔   ${funds(Segment("",rows).amount,false)}", Modifier.padding(horizontal = Margin),
                    style = AmountStyle.copy(fontSize = 24.sp))
                LazyColumn {
                    items(rows, key = { it.entry.id }) {
                        TransactionRow(it.entry, false, true, model.choices, true)
                    }
                    item { QuietCompanion(model) }
                }
            }
        }
    }
}
