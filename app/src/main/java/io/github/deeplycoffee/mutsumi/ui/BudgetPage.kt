package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.BookModel.HomeSection
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.LocalDate
import java.time.YearMonth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.launch

internal val cycles = mapOf(Cycle.MONTH to "每月", Cycle.WORKDAY to "工作日每天",
    Cycle.WEEKEND to "周末每天", Cycle.WEEK to "仅本周", Cycle.REPEAT to "从本周起每周")

@Composable
private fun balance(item: Allowance) = balance(item.left) +
    (item.remainingPercent?.let { "  ·  " + it.removePrefix("-") + "%" } ?: "")

@Composable
internal fun balance(left: Long) = if (left < 0) "超出 " + funds(-left,false) else "余 " + funds(left,false)

@Composable
internal fun HomeLimits(model: BookModel, month: YearMonth, totals: MonthlyTotals, open: (Boolean) -> Unit) {
    WithInsights(model, model.calendar.span(month), summaryOnly = true) { data ->
        val d = model.display
        if (d.privateMode) return@WithInsights
        val hidden = d.maskHome
        val span = model.calendar.span(month)
        val day = LocalDate.now()
        val anchor = day.coerceIn(span.start, span.end)
        val limits = remember(data,anchor) { data.budgets(anchor) }
        val combined = if (d.sumCategories) limits.combined(totals.expense) else null
        val budget = combined ?: totals
        val items = data.bills
        val guide = remember(data,day) { data.guide(anchor,items) }
        if (model.shows(HomeSection.TOTAL)) BudgetMeter(budget, hidden, combined != null,
            model.calendar.payday, guide.takeIf { day in span },span.days) { open(false) }
        if (model.shows(HomeSection.TOTAL) && d.sumCategories && combined == null && !hidden) Text(
            if (totals.limit == null) "还没有月度分类预算" else "暂无可用分类合计，沿用手动总预算",
            Modifier.padding(horizontal = Margin), style = MaterialTheme.typography.labelMedium)
        if (model.shows(HomeSection.CATEGORIES) || model.shows(HomeSection.OTHER)) key(model.selection,month) {
            HomeCategories(model, data, limits, anchor, hidden) { open(false) }
        }
        if (!model.shows(HomeSection.SUMMARY)) {
            if (!hidden && day in span && model.shows(HomeSection.DUE) && data.bills.any { it.date <= day })
                TextButton({ open(true) }) { Text("周期账单待处理  ›") }
            return@WithInsights
        }
        if (hidden || day !in span) {
            QuietCompanion(model)
            return@WithInsights
        }
        val due = items.count { it.date <= day }
        val colors = MaterialTheme.colorScheme
        val hint = guide.warning?.takeIf { model.budgetHints && (combined == null || it.category.isNotEmpty()) &&
            (it.category.isBlank() || it.cycle != Cycle.MONTH) }
        val today = remember(data, day, budget) { data.todayFigures(day,budget,guide) }
        var useAvailable by remember(model.selection) { mutableStateOf(model.showAvailable) }
        val summary: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                val available = today.available.takeIf { useAvailable }
                val text = when {
                    available != null -> (if (today.estimated) "今日预计可用 " else "今日可用 ") + funds(available,false)
                    today.spent < 0 -> "今日净退 " + funds(today.spent,false).removePrefix("−")
                    else -> "今日已花 " + funds(today.spent,false)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(buildAnnotatedString {
                        append(text)
                        addStyle(SpanStyle(fontFamily = DisplayFigures,fontSize = 20.sp),text.indexOf(' ') + 1,text.length)
                    }, Modifier.weight(1f).clickable(enabled = today.available != null,
                        onClickLabel = "切换今日已花与可用") {
                        useAvailable = !useAvailable
                        model.showAvailable = useAvailable
                    }.heightIn(min = 40.dp).padding(vertical = 8.dp),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp), color = colors.primary)
                }
                if (available != null && guide.reserved > 0) Text("已预留 " + funds(guide.reserved,false),
                    style = MaterialTheme.typography.labelMedium)
                guide.daily?.let { Text("今日限额 · " + balance(it),style = MaterialTheme.typography.bodyMedium) }
                if (hint != null) {
                    Text(model.categoryName(hint.category) + " · " + cycles[hint.cycle] + "  " + balance(hint),
                        color = if (hint.left < 0) colors.error else colors.primary,style = MaterialTheme.typography.bodyMedium)
                }
                if (combined == null && model.budgetHints && guide.earlyDays > 0) Text("预计提前 ${guide.earlyDays} 天用完预算",
                    style = MaterialTheme.typography.bodyMedium)
                if (due > 0 && model.shows(HomeSection.DUE)) TextButton({ open(true) }) { Text("周期账单  ·  $due 笔待处理  ›") }
            }
        }
        if (d.company == 3 && (d.dialogue || d.chibi)) {
            CompanionLine(d,Scene.HOME,periodStart = day == span.start,remaining = (combined ?: totals).remaining,
                summary = summary)
        } else {
            Column(Modifier.padding(horizontal = Margin).fillMaxWidth()
                .background(colors.surfaceContainer,MaterialTheme.shapes.medium).padding(horizontal = 14.dp)) {
                summary()
            }
        }
    }
}

@Composable
internal fun BudgetPage(model: BookModel, initial: YearMonth, parent: String, close: () -> Unit) {
    var schedules by rememberSaveable { mutableStateOf(false) }
    if (schedules) {
        BillPage(model,"本月预算") { schedules = false }
        return
    }
    val calendar = model.calendar
    var date by rememberSaveable(calendar) {
        mutableStateOf((LocalDate.now().takeIf { it in calendar.span(initial) } ?: calendar.start(initial)).toString())
    }
    val day = LocalDate.parse(date)
    val month = calendar.periodOf(day)
    var payday by rememberSaveable { mutableStateOf(false) }
    if (payday) PaydayDialog(model) { payday = false }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Plan?>(null) }
    var adding by remember { mutableStateOf<Cycle?>(null) }
    Column {
        SubHeader(parent, "本月预算", close) {
            TextButton({ payday = true }) { Text("发薪日 · ${calendar.payday}日") }
        }
        PeriodBar(month.label(), { n -> date = calendar.span(calendar.monthOf(day).plusMonths(n)).let { target ->
                (LocalDate.now().takeIf { it in target } ?: target.start).toString()
            } }) {
            DateButton(day,month.label()) { date = it.toString() }
        }
        WithInsights(model, month) { data ->
            val plans = data.plans
            var single by remember(data,day) { mutableStateOf<Pair<String,List<Line>>?>(null) }
            val limits = remember(day,data) { data.budgets(day) }
            val total = limits.find { it.category.isEmpty() && it.cycle == Cycle.MONTH }
            val week = Span.week(day)
            val work = plans.isWorkday(day)
            var copy by remember { mutableStateOf(false) }
            var viewing by remember(data,day) { mutableStateOf<Allowance?>(null) }
            fun save(changes: List<Plan>) {
                if (saving) return
                saving = true
                scope.launch {
                    error = runCatching { model.savePlans(changes) }.isFailure
                    saving = false
                    editing = null
                    adding = null
                    copy = false
                }
            }
            fun editLimit(limit: Allowance) {
                editing = Plan(limit.category,limit.cycle,calendar.anchor(limit.cycle, day),limit.cap)
            }
            Column(Modifier.verticalScroll(scroll).padding(horizontal = Margin),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val display = model.display
                val expense = data.spend.usage(month)
                val sum = limits.combined(expense)
                HistoryPicker("首页预算来源", if (display.sumCategories) "月度分类预算之和" else "手动总预算",
                    listOf("手动总预算" to "manual", "月度分类预算之和" to "sum")) {
                    model.changeDisplay(display.copy(sumCategories = it == "sum"))
                }
                val cap = if (display.sumCategories) sum?.limit ?: total?.cap else total?.cap
                val source = if (display.sumCategories && sum == null) "暂无分类合计，回退手动总预算" else "本期额度"
                Text(source + (cap?.let { " " + funds(it,false) } ?: "未设置") +
                    (if (display.sumCategories) " · 月分类相加，周和日不重复计入" else "") +
                    "。扣除全部净支出，收入另计。", style = MaterialTheme.typography.bodyMedium)
                val remaining = if (display.sumCategories && sum != null) sum.remaining else total?.left
                if (remaining != null) Text("本期净支出 " + funds(expense,false) + " · " + balance(remaining),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Option("分类日均可用","展开首页分类后，可在七天净支出和日均可用之间切换",display.dailyCategories) {
                    model.changeDisplay(display.copy(dailyCategories = it))
                }
                if (error) Text("保存失败，请检查分类状态后重试",color = MaterialTheme.colorScheme.error)
                var menu by remember { mutableStateOf(false) }
                if (total != null) {
                    Pace(data,total,inspect = { viewing = total },edit = { editLimit(total) })
                } else {
                    BudgetIntro { editing = Plan("", Cycle.MONTH, calendar.anchor(Cycle.MONTH,day), null) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ schedules = true }) { Text("周期账单  ›") }
                    Spacer(Modifier.weight(1f))
                    TextButton({ model.showHints(!model.budgetHints) }) {
                        Text(if (model.budgetHints) "首页预警 · 开" else "首页预警 · 关")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("添加限制", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Box {
                        TextButton({ menu = true }) { Text("日期与复制  ▾") }
                        DropdownMenu(menu, { menu = false }) {
                            val special = plans.any { it.cycle == Cycle.CALENDAR && it.anchor == date }
                            DateButton(day, "$date · " + if (work) "工作日" else "休息日") { date = it.toString(); menu = false }
                            DropdownMenuItem(text = { Text(if (special) "恢复默认" else if (work) "改为休息日" else "改为工作日") },
                                onClick = {
                                    menu = false
                                    save(listOf(Plan("", Cycle.CALENDAR, date, if (special) null else if (work) 0L else 1L)))
                                }, enabled = !saving)
                            DropdownMenuItem(text = { Text("复制上月") }, onClick = { menu = false; copy = true })
                        }
                    }
                }
                Text("分类与周期可叠加，支出只算一次。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val active = remember(plans,day,calendar) { plans.forDay(day,calendar) }
                val categories = limits.filter { it.cycle == Cycle.MONTH && it.category.isNotEmpty() }
                BudgetOption("01", "每月分类", if (categories.isEmpty()) "例如餐饮每月 ${model.selection.symbol}1,000" else "添加一个分类") { adding = Cycle.MONTH }
                categories.forEach { limit -> Meter(model,limit,{ viewing = limit }) { editLimit(limit) } }
                val weeks = limits.filter { it.span.days == 7 }
                BudgetOption("02", "每周限额", if (weeks.isEmpty()) "例如游戏每周 ${model.selection.symbol}120" else week.label()) { adding = Cycle.REPEAT }
                weeks.forEach { limit ->
                    Meter(model,limit,{ viewing = limit }) { editLimit(limit) }
                    WeekBars(data,limit,day) { selected ->
                        val rows = data.details(limit).filter { it.date == selected }
                        single = model.categoryName(limit.category) + " · $selected" to rows
                    }
                }
                val daily = active.filter { it.cycle == Cycle.WORKDAY || it.cycle == Cycle.WEEKEND }
                BudgetOption("03", "工作日与周末", if (daily.isEmpty()) "例如平日 ${model.selection.symbol}80，周末 ${model.selection.symbol}150" else "$date · " + if (work) "工作日" else "休息日") { adding = Cycle.WORKDAY }
                limits.filter { it.span.days == 1 }.forEach { limit -> Meter(model,limit,{ viewing = limit }) { editLimit(limit) } }
                daily.filter { it.cycle == if (work) Cycle.WEEKEND else Cycle.WORKDAY }.forEach { other ->
                    TextButton({ editing = other }) { Text("${model.categoryName(other.category)} · ${cycles[other.cycle]} ${funds(other.cap!!,false)}  ›") }
                }
                QuietCompanion(model)
                Spacer(Modifier.height(12.dp))
            }
            single?.let { (title, rows) -> Statement(model,title,rows) { single = null } }
            viewing?.let { limit ->
                Statement(model,model.categoryName(limit.category) + "\n" + limit.span.label() +
                    "\n限额 " + funds(limit.cap,false) + " · " + balance(limit),data.details(limit)) { viewing = null }
            }
            if (adding != null || editing != null) {
                PlanEditor(model, day, plans, editing, adding, saving, { editing = null; adding = null }, ::save)
            }
            if (copy) CopyPlans(model,day,plans,saving,{ copy = false },::save)
        }
    }
}

@Composable
private fun Meter(model: BookModel, limit: Allowance, inspect: () -> Unit, edit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = if (limit.left < 0) colors.error else colors.primary
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(model.categoryName(limit.category) + if (limit.cycle == Cycle.MONTH) "" else " · " + cycles[limit.cycle],
                Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
            TextButton(edit) { Text("调整") }
        }
        Column(Modifier.fillMaxWidth().clickable(onClick = inspect).padding(bottom = 6.dp)) {
            Box(Modifier.fillMaxWidth().height(8.dp).background(colors.surfaceContainer,CircleShape)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(limit.fraction).background(tint,CircleShape))
            }
            Text((if (limit.used < 0) "净退款 " else "已用 ") + funds(kotlin.math.abs(limit.used),false) +
                " / " + funds(limit.cap,false) + "  ·  " + balance(limit) + "  ›",
                Modifier.padding(top = 6.dp),style = MaterialTheme.typography.labelMedium,color = tint)
        }
    }
}

@Composable
private fun Pace(data: Snapshot, total: Allowance, inspect: () -> Unit, edit: () -> Unit) {
    val points = remember(data,total) { data.spend.pace(total.span,LocalDate.now()) }
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(sceneInk,sceneAccent)),MaterialTheme.shapes.extraLarge)
        .clickable(onClick = inspect).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("月预算 ${funds(total.cap,false)}",Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,color = Color.White)
            TextButton(edit,colors = ButtonDefaults.textButtonColors(contentColor = Color.White,
                containerColor = Color.White.copy(alpha = .14f))) { Text("调整") }
        }
        Text(balance(total.left),style = AmountStyle.copy(fontSize = 27.sp),color = Color.White)
        Canvas(Modifier.fillMaxWidth().height(104.dp).padding(vertical = 10.dp)) {
            val lo = minOf(0L,points.minOrNull() ?: 0L).toDouble()
            val hi = maxOf(1L,total.cap,points.maxOrNull() ?: 0L).toDouble()
            fun xy(i: Int, n: Long) = Offset(size.width*i/total.span.days, size.height*((hi-n)/(hi-lo)).toFloat())
            drawLine(Amber,xy(0,0),xy(total.span.days,total.cap),2.dp.toPx(),pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),4.dp.toPx())))
            var last = xy(0,0)
            val area = Path().apply { moveTo(last.x,last.y) }
            points.forEachIndexed { i,n ->
                val next = xy(i+1,n)
                drawLine(Color.White,last,next,2.dp.toPx(),StrokeCap.Round)
                area.lineTo(next.x,next.y)
                last = next
            }
            area.lineTo(last.x,size.height)
            area.lineTo(0f,size.height)
            drawPath(area, Brush.verticalGradient(listOf(Color.White.copy(alpha=.26f),Color.Transparent)))
            if (points.isNotEmpty()) drawCircle(Color.White,4.dp.toPx(),last)
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (total.used < 0) "净退款 ${funds(-total.used,false)}" else "已用 ${funds(total.used,false)}",Modifier.weight(1f),color = Color.White,style = MaterialTheme.typography.labelMedium)
            Text("虚线 · 日均线",color = Amber,style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun WeekBars(data: Snapshot, limit: Allowance, day: LocalDate, pick: (LocalDate) -> Unit) {
    val days = (0L..6L).map { limit.span.start.plusDays(it) }
    val values = remember(data,limit) { days.map { data.spend.usage(Span(it),limit.category) } }
    val peak = values.max().coerceAtLeast(1)
    var index by rememberSaveable(day,limit.category) { mutableIntStateOf(days.indexOf(day)) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainer, MaterialTheme.shapes.extraLarge).padding(10.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.Bottom) {
            days.forEachIndexed { i,_ ->
                val n = values[i]
                val selected = i == index
                Column(Modifier.weight(1f).background(if (selected) colors.primaryContainer else Color.Transparent,
                    MaterialTheme.shapes.large).clickable { index = i }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(56.dp),contentAlignment = Alignment.BottomCenter) {
                        val tint = when {
                            n < 0 -> Mist
                            n == 0L -> colors.outlineVariant
                            else -> colors.primary
                        }
                        Box(Modifier.width(13.dp).height((4f + 52f*n.coerceAtLeast(0)/peak).dp).background(tint,CircleShape))
                    }
                    Text("一二三四五六日"[i].toString(),style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        TextButton({ pick(days[index]) },Modifier.fillMaxWidth()) {
            Text("${days[index]}   " + (if (values[index] < 0) "净退款 " else "净支出 ") +
                funds(kotlin.math.abs(values[index]),false) + "  ›")
        }
    }
}

@Composable
private fun BudgetIntro(setTotal: () -> Unit) {
    Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(sceneInk,sceneAccent)), MaterialTheme.shapes.extraLarge)) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            repeat(9) { i ->
                val line = Path().apply {
                    moveTo(w*.58f,h*.92f)
                    cubicTo(w*.75f,h*(.98f-i*.06f),w*.77f,h*(.18f+i*.08f),w*.99f,h*.25f)
                }
                drawPath(line, Amber.copy(alpha=.48f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
            drawCircle(Amber, 5.dp.toPx(), Offset(w*.84f,h*.22f))
        }
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("本月能花多少", color = Color.White, style = MaterialTheme.typography.titleLarge)
            Text("也可以直接给分类设限", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Button(setTotal, colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = sceneInk)) { Text("设置总额") }
        }
    }
}

@Composable
private fun BudgetOption(index: String, title: String, hint: String, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(colors.surfaceContainer, MaterialTheme.shapes.large).clickable(onClick = open).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(index, color = colors.primary, style = AmountStyle.copy(fontSize = 19.sp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(hint, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Text("＋", color = colors.primary, fontSize = 22.sp)
    }
}

@Composable
internal fun allowanceTint(item: Allowance) = when {
    item.left <= 0 -> MaterialTheme.colorScheme.error
    item.pressure >= .8 -> Amber
    else -> MaterialTheme.colorScheme.primary
}

@Composable
internal fun CategoryMeters(model: BookModel, data: Snapshot, limits: List<Allowance>) {
    val rows = limits.filter { it.category.isNotBlank() }.sortedByDescending { it.pressure }
    if (rows.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val day = LocalDate.now()
    var expanded by remember(rows) { mutableStateOf(false) }
    var focused by remember(rows) { mutableStateOf<Allowance?>(null) }
    val daily = model.display.dailyCategories
    HorizontalDivider(thickness = .5.dp)
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("分类余量",Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
            if (daily && rows.any { it.span.days > 1 && day >= it.span.start })
                Text("点分类看趋势",style = MaterialTheme.typography.labelMedium,color = colors.onSurfaceVariant)
        }
        rows.take(if (expanded) rows.size else 3).forEach { item ->
            val tint = allowanceTint(item)
            val points = remember(data,item,day,daily) {
                if (daily && item.span.days > 1) data.pace(item,day) else emptyList()
            }
            val selected = focused == item
            val name = model.categoryName(item.category)
            Column(Modifier.fillMaxWidth().clickable(enabled = points.isNotEmpty(),
                onClickLabel = if (selected) "收起趋势" else "查看日均趋势") {
                focused = if (selected) null else item
            }.heightIn(min = 48.dp).padding(vertical = 9.dp),verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(androidx.compose.ui.res.painterResource(categoryIcon(item.category)),null,Modifier.size(20.dp),tint = colors.primary)
                    Spacer(Modifier.width(9.dp))
                    Text(if (item.cycle == Cycle.MONTH) name else "$name · ${cycles[item.cycle]}",
                        Modifier.weight(1f),style = MaterialTheme.typography.bodyMedium)
                    Text(balance(item),style = MaterialTheme.typography.labelLarge,
                        color = if (item.left < 0) colors.error else colors.onSurface)
                }
                LinearProgressIndicator(progress = { if (item.left <= 0) 0f else 1f - item.fraction },
                    modifier = Modifier.fillMaxWidth(), color = tint, trackColor = colors.outlineVariant.copy(alpha = .35f),drawStopIndicator = {})
                Text("已用 " + funds(item.used,false) + " / " + funds(item.cap,false),
                    style = MaterialTheme.typography.labelMedium,color = colors.onSurfaceVariant)
                points.lastOrNull()?.takeIf { it.date == day }?.let { today ->
                    DayFigures(today,"今日")
                }
            }
            if (selected && points.isNotEmpty()) key(item) { PaceChart(points) }
        }
        if (rows.size > 3) TextButton({ expanded = !expanded }) { Text(if (expanded) "收起" else "查看全部 ${rows.size} 项") }
    }
    HorizontalDivider(thickness = .5.dp)
}

@Composable
internal fun PaceChart(points: List<DailyPace>) {
    val colors = MaterialTheme.colorScheme
    var focus by remember(points) { mutableStateOf(points.last()) }
    val peak = points.maxOf { it.average }.coerceAtLeast(1)
    Column(Modifier.fillMaxWidth().background(colors.surface,MaterialTheme.shapes.medium).padding(10.dp)) {
        Text("${focus.date.monthValue}月${focus.date.dayOfMonth}日 · 日均可用 ${funds(focus.average,false)}",
            style = MaterialTheme.typography.labelLarge, color = colors.primary)
        Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.Bottom) {
            points.forEach { point ->
                val active = focus == point
                val label = "${point.date.monthValue}月${point.date.dayOfMonth}日，日均可用 ${funds(point.average,false)}"
                Column(Modifier.weight(1f).clickable { focus = point }.semantics {
                    contentDescription = label
                    selected = active
                }.padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(44.dp),contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.width(12.dp).height((2 + 42 * (point.average.toFloat()/peak)).dp)
                            .background(if (active) colors.primary else colors.primary.copy(alpha = .3f),CircleShape))
                    }
                    Text(point.date.dayOfMonth.toString(),style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        DayFigures(focus,"当日")
    }
}

@Composable
private fun DayFigures(point: DailyPace, prefix: String) {
    val spent = funds(point.spent,false)
    val left = funds(point.available,false)
    val separator = if (LocalDensity.current.fontScale > 1.2f || spent.length + left.length > 15) "\n" else "  ·  "
    Text("${prefix}净支出 $spent${separator}还可用 $left",
        style = MaterialTheme.typography.labelMedium,color = MaterialTheme.colorScheme.onSurfaceVariant)
}
