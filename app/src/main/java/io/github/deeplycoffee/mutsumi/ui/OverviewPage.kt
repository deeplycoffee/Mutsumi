package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.sp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.BookModel.HomeSection
import io.github.deeplycoffee.mutsumi.data.EntryRow
import io.github.deeplycoffee.mutsumi.data.DailyGuide
import io.github.deeplycoffee.mutsumi.data.freeBalance
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import io.github.deeplycoffee.mutsumi.ledger.MonthlyTotals
import java.math.BigDecimal
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.flow.catch

internal enum class Detail(val title: String, val role: String?) {
    All("当月流水", null), Expense("净支出", "EXPENSE"), Income("收入", "INCOME")
}

internal val LocalSymbol = staticCompositionLocalOf { "¥" }

@Composable
internal fun funds(minor: Long, hidden: Boolean) = yuan(minor, hidden, LocalSymbol.current)

internal fun yuan(minor: Long, hidden: Boolean, symbol: String = "¥"): String {
    if (hidden) return "••••"
    val value = BigDecimal.valueOf(minor, 2)
    val sign = if (minor < 0) "−" else ""
    return sign + symbol + String.format(Locale.US, "%,.2f", value.abs())
}

@Composable
internal fun OverviewPage(model: BookModel, scroll: LazyListState) {
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) BookPicker(model) { picking = false }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    if (reviewing) {
        BackHandler { reviewing = false }
        InboxPage(model, true, "总览") { reviewing = false }
        return
    }
    val pending by remember { model.pending.catch { emit(0) } }.collectAsState(0)
    val live by remember { model.latestLive.catch { emit(null) } }.collectAsState(null)
    val calendar = model.calendar
    val current = calendar.monthOf(java.time.LocalDate.now())
    var selected by rememberSaveable(calendar) { mutableStateOf(current.toString()) }
    var bills by rememberSaveable { mutableStateOf(false) }
    if (bills && !model.display.privateMode) {
        BillPage(model,"总览") { bills = false }
        return
    }
    var planning by rememberSaveable { mutableStateOf(false) }
    if (planning && !model.display.privateMode) {
        BackHandler { planning = false }
        BudgetPage(model, YearMonth.parse(selected), "总览") { planning = false }
        return
    }
    var detail by rememberSaveable { mutableStateOf<Detail?>(null) }
    val month = YearMonth.parse(selected)
    val filter = detail
    val display = model.display
    val context = LocalContext.current
    var entry by remember(month, filter, display.privateMode) { mutableStateOf<EntryRow?>(null) }
    var refund by remember(month, filter, display.privateMode) { mutableStateOf<EntryRow?>(null) }
    entry?.let { row ->
        BatchActions(model, listOf(row), { entry = null }, refund = { entry = null; refund = it }) { action, _ ->
            entry = null
            Toast.makeText(context, "已$action 1 笔", Toast.LENGTH_SHORT).show()
        }
    }
    refund?.let { row ->
        RefundDialog(model, row) { message ->
            refund = null
            if (message != null) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    BackHandler(filter != null) { detail = null }
    key(month, filter, calendar) {
        var count by remember { mutableIntStateOf(if (filter == null) 5 else 50) }
        var retry by remember { mutableIntStateOf(0) }
        var failed by remember { mutableStateOf(false) }
        val query = remember(count, retry) {
            model.report(month, filter?.role, count + 1)
                .catch { failed = true }
        }
        val report by query.collectAsState(initial = null)
        val data = report.takeUnless { failed }
        val list = if (filter == null) scroll else rememberLazyListState()
        val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 36.dp.toPx() }
        val showRows = filter != null || model.shows(HomeSection.RECENT)
        val more = showRows && (data?.latest?.size ?: 0) > count
        val pull = remember(count,more,threshold) {
            object : NestedScrollConnection {
                var distance = 0f
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (filter == null && more && source == NestedScrollSource.UserInput) {
                        distance = if (available.y < 0) distance - available.y else 0f
                        if (distance > threshold) { distance = 0f; count += 5 }
                    }
                    return Offset.Zero
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize().nestedScroll(pull), state = list, contentPadding = PaddingValues(bottom = Section)) {
            if (filter == null) {
                item {
                    MonthCover(model, month, current, data?.totals, display,
                        bookName = if (display.privateMode) "账本" else model.bookName,
                        currency = model.selection.currency, choose = { if (!display.privateMode) picking = true },
                        change = { selected = it.toString() },
                        privacy = { model.changeDisplay(display.copy(maskHome = !display.maskHome)) },
                        open = { detail = it })
                }
            } else {
                item {
                    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { detail = null }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回总览")
                        }
                        Column(Modifier.clearAndSetSemantics {
                            heading()
                            contentDescription = "$month  ${filter.title}"
                        }) {
                            Text(filter.title,style = MaterialTheme.typography.titleLarge)
                            Text("$month",style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            when {
                failed -> item {
                    TextButton(onClick = { failed = false; retry++ }) { Text("月度数据读取失败，点此重试") }
                }
                data == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                else -> {
                    if (filter == null) item {
                        if (model.selection.personalCny && month == current) InstantDeck(model, live, Modifier.padding(horizontal = Margin).padding(top = 12.dp))
                        HomeLimits(model, month, data.totals) { due -> if (due) bills = true else planning = true }
                        HorizontalDivider(Modifier.padding(horizontal = Margin), thickness = .5.dp)
                        Row(Modifier.fillMaxWidth().padding(horizontal = Margin),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(if (showRows) "最近流水" else "当月流水", Modifier.weight(1f).padding(vertical = 10.dp), style = HomeHeading)
                            if (model.selection.personalCny && pending > 0 && model.shows(HomeSection.PENDING)) TextButton(onClick = { reviewing = true }, colors = ButtonDefaults.textButtonColors(containerColor = Amber.copy(.18f))) { Text("待确认 $pending 项") }
                            TextButton(onClick = { detail = Detail.All }) { Text("全部  ›") }
                        }
                    }
                    if (showRows && data.latest.isEmpty()) item {
                        Text("所选月份暂无记录", Modifier.padding(Margin), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (showRows) items(data.latest.take(count), key = { it.id }) { row ->
                        TransactionRow(row, display.privateMode, true, model.choices, filter == Detail.Expense,
                            home = filter == null, onClick = if (display.privateMode) null else ({ entry = row }))
                    }
                    if (more) item {
                        TextButton(onClick = { count += if (filter == null) 5 else 50 }, modifier = Modifier.fillMaxWidth()) { Text(if (filter == null) "继续上滑 · 再看五笔" else "加载更多") }
                    }
                }
            }
        }
    }
}

internal val HomeHeading @Composable get() = MaterialTheme.typography.titleMedium.copy(
    fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontSize = 19.sp
)

@Composable
internal fun BudgetMeter(totals: MonthlyTotals, hidden: Boolean, summed: Boolean, payday: Int,
                         guide: DailyGuide?, days: Int, edit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val remaining = totals.remaining
    val limit = totals.limit
    var explain by remember(totals,hidden,guide) { mutableStateOf(false) }
    if (explain && !hidden && remaining != null && limit != null) {
        AlertDialog(onDismissRequest = { explain = false },title = { Text("预算明细") },text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text((if (summed) "月度分类合计 " else "手动总预算 ") + funds(limit,false))
                Text("本期净支出 " + funds(totals.expense,false))
                if (guide != null) {
                    Text("待付预留 " + funds(guide.reserved,false))
                    Text("可自由支配 " + funds(guide.freeBalance(remaining),false),color = colors.primary)
                    Text("含今天还剩 ${guide.days} 天。进度条上的刻度表示剩余天数占比。",style = MaterialTheme.typography.bodyMedium)
                }
            }
        },confirmButton = { TextButton({ explain = false; edit() }) { Text("调整预算") } },
            dismissButton = { TextButton({ explain = false }) { Text("关闭") } })
    }
    val over = remaining != null && remaining < 0
    val tint = when {
        over -> colors.error
        (totals.fraction ?: 0f) >= .8f -> Amber
        else -> colors.primary
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Margin)
        .clickable(onClickLabel = "调整预算",onClick = edit).padding(vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when {
                remaining == null -> "本月预算"
                summed -> "分类预算剩余"
                else -> "预算剩余"
            },Modifier.weight(1f),style = HomeHeading)
            Text("每月 ${payday} 日起  ·  " + (if (limit == null) "设置预算" else "调整预算") + " ›",
                color = colors.primary, style = MaterialTheme.typography.bodyMedium)
        }
        if (remaining == null || limit == null) {
            Text("按自己的计划设置额度，与收入分开计算",Modifier.padding(top = 5.dp),
                style = MaterialTheme.typography.bodyMedium,color = colors.onSurfaceVariant)
            return@Column
        }
        val amount = funds(remaining,hidden)
        val total = funds(limit,hidden)
        val stack = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.18f ||
            amount.length + total.length > 21
        Row(Modifier.fillMaxWidth().padding(top = 6.dp),verticalAlignment = Alignment.CenterVertically) {
            Text(amount,Modifier.weight(1f),color = if (over) colors.error else colors.primary,
                style = AmountStyle.copy(fontFamily = DisplayFigures, fontSize = if (amount.length > 11) 22.sp else 32.sp))
            if (!hidden && !stack) Text("总额 $total",style = MaterialTheme.typography.bodyMedium,color = colors.onSurfaceVariant)
        }
        if (!hidden && stack) Text("总额 $total",style = MaterialTheme.typography.bodyMedium,color = colors.onSurfaceVariant)
        val share = totals.remainingPercent?.removePrefix("-")
        val label = when {
            hidden -> ""
            over && share != null -> "超出 $share%"
            over -> "已超预算"
            limit == 0L -> "零额度"
            remaining > limit -> "退款后余 $share%"
            else -> "剩余 $share%"
        }
        val fraction = if (limit == 0L) 0f else 1f - (totals.fraction ?: 0f)
        val filledLabel = fraction >= .5f
        Box(Modifier.fillMaxWidth().clickable(enabled = !hidden,onClickLabel = "预算明细") { explain = true }
            .padding(top = 10.dp,bottom = 6.dp).progressSemantics(fraction)
            .background(colors.surfaceContainer,CircleShape),
            contentAlignment = if (filledLabel) Alignment.CenterStart else Alignment.CenterEnd) {
            Box(Modifier.matchParentSize()) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(tint, tint.copy(alpha = .88f))),CircleShape))
                if (guide != null) Box(Modifier.fillMaxWidth(guide.days.toFloat() / days).fillMaxHeight()) {
                    VerticalDivider(Modifier.align(Alignment.CenterEnd).padding(vertical = 4.dp),
                        thickness = 1.dp, color = colors.onSurface.copy(alpha = .38f))
                }
            }
            Text(label, Modifier.padding(horizontal = 14.dp,vertical = 3.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    over -> colors.error
                    filledLabel -> colors.onPrimary
                    else -> colors.onSurface
                })
        }
    }
}
