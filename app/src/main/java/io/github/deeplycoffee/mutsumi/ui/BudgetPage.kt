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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.launch

internal val cycles = mapOf(Cycle.MONTH to "每月", Cycle.WORKDAY to "工作日每天",
    Cycle.WEEKEND to "周末每天", Cycle.WEEK to "仅本周", Cycle.REPEAT to "从本周起每周")

private fun balance(left: Long) = if (left < 0) "超出 " + yuan(-left,false) else "余 " + yuan(left,false)

@Composable
internal fun HomeLimits(model: BookModel, month: YearMonth) {
    WithInsights(model, Span.month(month.atDay(1)), summaryOnly = true) { data ->
        val (today, near) = remember(data) { data.homeLimits(LocalDate.now()) }
        if (today != null || near != null) {
            Column(Modifier.padding(horizontal = Margin).fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer,MaterialTheme.shapes.medium).padding(12.dp)) {
                if (today != null) Text("今日" + balance(today),style = MaterialTheme.typography.bodyMedium)
                if (near != null) Text(model.categoryName(near.category) + " · " + cycles[near.cycle] + "  " + balance(near.left),
                    color = if (near.left < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun BudgetPage(model: BookModel, initial: YearMonth, close: () -> Unit) {
    var date by rememberSaveable { mutableStateOf(if (initial == YearMonth.now()) LocalDate.now().toString() else initial.atDay(1).toString()) }
    val day = LocalDate.parse(date)
    val month = Span.month(day)
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Plan?>(null) }
    Column {
        BookHeader("本月预算") {
            FilledTonalButton({
                val first = model.choices.firstOrNull { it.type == Group.EXPENSE && !it.archived }
                editing = Plan(first?.id.orEmpty(), Cycle.MONTH, month.start.toString(), null)
            }) { Text("添加限制") }
            TextButton(close) { Text("返回") }
        }
        PeriodBar(month.label(), { n -> date = day.plusMonths(n).toString() }) {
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
                    copy = false
                }
            }
            fun editLimit(limit: Allowance) {
                editing = Plan(limit.category,limit.cycle,planKey(limit.cycle,day),limit.cap)
            }
            Column(Modifier.verticalScroll(scroll).padding(horizontal = Margin),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (error) Text("保存失败，请检查分类状态后重试",color = MaterialTheme.colorScheme.error)
                if (total != null) {
                    Pace(data,total) { viewing = total }
                    TextButton({ editLimit(total) }) { Text("月上限 ${yuan(total.cap,false)}  ·  调整") }
                } else {
                    FilledTonalButton({ editing = Plan("",Cycle.MONTH,month.start.toString(),null) },Modifier.fillMaxWidth()) { Text("设置月总额") }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween,verticalAlignment = Alignment.CenterVertically) {
                    Text("分类预算",style = MaterialTheme.typography.titleLarge)
                    TextButton({ copy = true }) { Text("复制上月") }
                }
                val categories = limits.filter { it.cycle == Cycle.MONTH && it.category.isNotEmpty() }
                if (categories.isEmpty()) Text("可为餐饮、住所等分别设置上限",style = MaterialTheme.typography.bodyMedium)
                categories.forEach { limit -> Meter(model,limit,{ viewing = limit }) { editLimit(limit) } }
                HorizontalDivider()
                Text("每日与每周",style = MaterialTheme.typography.titleLarge)
                val special = plans.any { it.cycle == Cycle.CALENDAR && it.anchor == date }
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer,MaterialTheme.shapes.large),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        DateButton(day,"$date · " + (if (work) "工作日" else "周末") + " ›") { date = it.toString() }
                    }
                    TextButton({
                        save(listOf(Plan("",Cycle.CALENDAR,date, if (special) null else if (work) 0L else 1L)))
                    },enabled = !saving) { Text(if (special) "恢复默认" else if (work) "改为休息日" else "改为工作日") }
                }
                limits.filter { it.span.days == 1 }.forEach { limit -> Meter(model,limit,{ viewing = limit }) { editLimit(limit) } }
                plans.forDay(day).filter { it.cycle == if (work) Cycle.WEEKEND else Cycle.WORKDAY }.forEach { other ->
                    TextButton({ editing = other }) { Text("${model.categoryName(other.category)} · ${cycles[other.cycle]} ${yuan(other.cap!!,false)}  ›") }
                }
                Text(week.label(),style = MaterialTheme.typography.labelMedium)
                limits.filter { it.span.days == 7 }.forEach { limit ->
                    Meter(model,limit,{ viewing = limit }) { editLimit(limit) }
                    WeekBars(data,limit,day) { selected ->
                        val rows = data.details(limit).filter { it.date == selected }
                        single = model.categoryName(limit.category) + " · $selected" to rows
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            single?.let { (title, rows) -> Statement(model,title,rows) { single = null } }
            viewing?.let { limit ->
                Statement(model,model.categoryName(limit.category) + " · " + limit.span.label() +
                    "\n限额 " + yuan(limit.cap,false) + " · " + balance(limit.left),data.details(limit)) { viewing = null }
            }
            editing?.let { plan -> PlanEditor(model,day,plans,plan,saving,{ editing = null }) { save(listOf(it)) } }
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
            Text((if (limit.used < 0) "净退款 " else "已用 ") + yuan(kotlin.math.abs(limit.used),false) +
                " / " + yuan(limit.cap,false) + "  ·  " + balance(limit.left) + "  ›",
                Modifier.padding(top = 6.dp),style = MaterialTheme.typography.labelMedium,color = tint)
        }
    }
}

@Composable
private fun Pace(data: Snapshot, total: Allowance, inspect: () -> Unit) {
    val points = remember(data,total) { data.spend.pace(total.span,LocalDate.now()) }
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(CoverInk,Peacock)),MaterialTheme.shapes.extraLarge)
        .clickable(onClick = inspect).padding(18.dp)) {
        Text("本月预算 · " + if (total.used < 0) "净退款 ${yuan(-total.used,false)}" else "已用 ${yuan(total.used,false)}",
            style = MaterialTheme.typography.bodyMedium,color = Color.White)
        Text(balance(total.left),style = AmountStyle.copy(fontSize = 27.sp),color = Color.White)
        Canvas(Modifier.fillMaxWidth().height(104.dp).padding(vertical = 10.dp)) {
            val lo = minOf(0L,points.minOrNull() ?: 0L).toDouble()
            val hi = maxOf(1L,total.cap,points.maxOrNull() ?: 0L).toDouble()
            fun xy(i: Int, n: Long) = Offset(size.width*i/total.span.days, size.height*((hi-n)/(hi-lo)).toFloat())
            drawLine(Amber,xy(0,0),xy(total.span.days,total.cap),2.dp.toPx(),pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f,9f)))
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
            Text("实线 · 累计支出",color = Color.White,style = MaterialTheme.typography.labelMedium)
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
                yuan(kotlin.math.abs(values[index]),false) + "  ›")
        }
    }
}
