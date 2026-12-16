package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.foundation.layout.*
import kotlinx.coroutines.flow.catch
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.*

private val palette = listOf(Peacock, Color(0xFF94B5A2), Mist, Amber, Color(0xFF849FB6), Color(0xFFC98D83))
private typealias OpenRows = (String, List<Line>) -> Unit

@Composable
internal fun Categories(model: BookModel, report: Breakdown, numbers: Boolean, open: OpenRows) {
    val slices = report.categories
    val sum = report.positive
    val colors = MaterialTheme.colorScheme
    val ink = colors.primary
    val tints = if (LocalStyle.current == "Mortis·舞台") listOf(ink,Color(0xFFC498A4),Mist,Amber,Color(0xFF76928C),Color(0xFF947895)) else listOf(ink) + palette.drop(1)
    val total = funds(report.expense,false)
    var expanded by rememberSaveable { mutableStateOf(false) }
    fun inspect(s: Segment) = open(model.categoryName(s.key) + "\n" + report.span.label(),s.rows)
    val ring: @Composable () -> Unit = {
        Box(Modifier.size(if (roomy()) 174.dp else 150.dp),contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().pointerInput(slices,report.span) {
                detectTapGestures { tap ->
                    val delta = tap - Offset(size.width / 2f, size.height / 2f)
                    if (delta.getDistance() < size.width * .35f || sum == 0L) open("净支出\n${report.span.label()}",report.expenses)
                    else {
                        var angle = (atan2(delta.y,delta.x) * 180 / PI + 450) % 360
                        slices.firstOrNull {
                            angle -= 360.0 * it.amount.coerceAtLeast(0) / sum
                            angle < 0
                        }?.let(::inspect)
                    }
                }
            }) {
                val width = size.width * .112f
                drawCircle(colors.surfaceContainer, size.width / 2 - width / 2, style = Stroke(width))
                var angle = -90f
                slices.forEachIndexed { i, part ->
                    if (part.amount > 0) {
                        val sweep = 360f * part.amount / sum
                        val gap = if (part.amount == sum) 0f else min(1f, sweep / 4)
                        drawArc(tints[i % tints.size], angle + gap / 2, sweep - gap, false,
                            Offset(width / 2, width / 2), androidx.compose.ui.geometry.Size(size.width-width,size.height-width),style = Stroke(width))
                        angle += sweep
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("净支出", style = MaterialTheme.typography.labelMedium)
                Text(total, color = ink, style = AmountStyle.copy(fontSize = if (total.length > 8) 16.sp else 20.sp))
            }
        }
    }
    val legend: @Composable () -> Unit = {
        Column {
            if (slices.isEmpty()) Text("暂无支出",color = colors.onSurfaceVariant)
            slices.take(if (expanded || numbers) slices.size else 4).forEachIndexed { i, s ->
                Row(Modifier.fillMaxWidth().clickable { inspect(s) }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(tints[i % tints.size],CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(model.categoryName(s.key), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(if (numbers || s.amount <= 0) funds(s.amount,false) else
                        "${report.percentages[i]}%", style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (slices.size > 4 && !numbers) TextButton({ expanded = !expanded }) { Text(if (expanded) "收起" else "全部 ${slices.size} 类") }
        }
    }
    if (numbers || LocalDensity.current.fontScale > 1.15f || total.length > 11) {
        Column {
            TextButton({ open("净支出\n${report.span.label()}",report.expenses) }) { Text("净支出  $total  ›") }
            legend()
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            ring()
            Box(Modifier.weight(1f)) { legend() }
        }
    }
    if (slices.any { it.amount < 0 }) Text("占比按正净额计算，净退款单列",style = MaterialTheme.typography.labelMedium)
}

@Composable
internal fun SixMonths(points: List<MonthPoint>, numbers: Boolean, jump: (String,Role) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val income = colors.primary
    val expense = if (income == Peacock) Color(0xFF907FAB) else Mist
    var chosen by rememberSaveable(points.last().month) { mutableIntStateOf(5) }
    val point = points[chosen]
    val large = LocalDensity.current.fontScale > 1.2f
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("近 6 个月", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Text("● 收入    ",color = income,style = MaterialTheme.typography.labelMedium)
            Text("● 净支出",color = expense,style = MaterialTheme.typography.labelMedium)
        }
        if (!numbers) {
            val values = points.flatMap { listOfNotNull(it.income,it.expense) }.map { it.toDouble() } + 0.0
            val lo = values.min()
            val hi = values.max()
            if (hi == lo) Text("暂无收支变化",style = MaterialTheme.typography.bodyMedium)
            Canvas(Modifier.fillMaxWidth().height(136.dp).pointerInput(points) {
                detectHorizontalDragGestures { change, _ ->
                    chosen = (change.position.x * 6 / size.width).toInt().coerceIn(0,5)
                }
            }.pointerInput(points) {
                detectTapGestures { chosen = (it.x * 6 / size.width).toInt().coerceIn(0,5) }
            }) {
                val step = size.width / 6
                val h = size.height - 32.dp.toPx()
                fun spot(i: Int, n: Long) = Offset(step * (i + .5f),16.dp.toPx() + h * ((hi-n)/(hi-lo).coerceAtLeast(1.0)).toFloat())
                val x = step * (chosen + .5f)
                drawRoundRect(colors.primary.copy(alpha = .07f),Offset(x-step*.43f,0f),
                    androidx.compose.ui.geometry.Size(step*.86f,size.height),
                    androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
                for (i in 0..4) {
                    val y = 16.dp.toPx() + i * h / 4
                    drawLine(colors.outlineVariant.copy(alpha = .55f), Offset(0f,y),Offset(size.width,y),1f)
                }
                fun curve(tint: Color, value: (MonthPoint) -> Long?) {
                    var last: Offset? = null
                    points.forEachIndexed { index, p ->
                        val pos = value(p)?.let { spot(index,it) }
                        if (pos != null) {
                            last?.let { drawLine(tint,it,pos,1.8.dp.toPx()) }
                            if (index == chosen) drawCircle(tint.copy(alpha = .15f),10.dp.toPx(),pos)
                            drawCircle(tint, if (index == chosen) 5.dp.toPx() else 3.5.dp.toPx(),pos)
                            drawCircle(colors.surface,2.dp.toPx(),pos)
                        }
                        last = pos
                    }
                }
                curve(income) { it.income }
                curve(expense) { it.expense }
            }
            Row {
                points.forEachIndexed { i,p ->
                    Text(p.month.takeLast(2) + "月",Modifier.weight(1f).clickable { chosen = i }.padding(vertical = 6.dp)
                        .background(if (chosen == i) colors.primaryContainer else Color.Transparent, MaterialTheme.shapes.medium)
                        .padding(vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium,textAlign = TextAlign.Center,
                        color = if (chosen == i) colors.primary else colors.onSurfaceVariant)
                }
            }
        }
        if (!numbers) Text("滑动选月 · 点金额查看流水", style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
        (if (numbers) points else listOf(point)).forEach { p ->
            if (large || listOfNotNull(p.income,p.expense).any { funds(it,false).length > 11 }) {
                Column(Modifier.fillMaxWidth().background(colors.surfaceContainer,MaterialTheme.shapes.medium).padding(12.dp)) {
                    Text(p.month,style = MaterialTheme.typography.labelMedium)
                    TextButton({ jump(p.month,Role.INCOME) }, enabled = p.income != null) {
                        Text("收入  " + (p.income?.let { funds(it,false) + " ›" } ?: "—"))
                    }
                    TextButton({ jump(p.month,Role.EXPENSE) }, enabled = p.expense != null) {
                        Text("净支出  " + (p.expense?.let { funds(it,false) + " ›" } ?: "—"))
                    }
                }
            } else Row(Modifier.fillMaxWidth().background(colors.surfaceContainer, MaterialTheme.shapes.medium)
                .padding(horizontal = 10.dp),verticalAlignment = Alignment.CenterVertically) {
                Text(p.month,style = MaterialTheme.typography.labelMedium)
                listOf(Role.INCOME to p.income,Role.EXPENSE to p.expense).forEach { (role,value) ->
                    Text(value?.let { funds(it,false) + " ›" } ?: "—",
                        Modifier.weight(1f).clickable(enabled = value != null) { jump(p.month,role) }.padding(vertical = 14.dp),
                        style = MaterialTheme.typography.bodyMedium,textAlign = TextAlign.Center,
                        color = if (role == Role.INCOME) income else colors.onSurface)
                }
            }
        }
    }
}

@Composable
internal fun HeatCalendar(report: Breakdown, numbers: Boolean, open: OpenRows) {
    val span = report.span
    var month by rememberSaveable { mutableStateOf(YearMonth.from(if (LocalDate.now() in span) LocalDate.now() else span.start).toString()) }
    val symbol = LocalSymbol.current
    val compact = span.days <= 31
    val first = if (compact) span.start else YearMonth.parse(month).atDay(1)
    val peak = report.days.values.maxOfOrNull { it.amount }?.coerceAtLeast(1) ?: 1
    val colors = MaterialTheme.colorScheme
    Column {
        Text("每日净支出", style = MaterialTheme.typography.titleLarge)
        if (!compact) PeriodBar(month, { n ->
            val target = YearMonth.parse(month).plusMonths(n)
            if (target.atDay(1) <= span.end && target.atEndOfMonth() >= span.start) month = target.toString()
        })
        if (!numbers) {
            Row { "一二三四五六日".forEach { Text(it.toString(),Modifier.weight(1f).padding(vertical = 8.dp),
                textAlign = TextAlign.Center,style = MaterialTheme.typography.labelMedium) } }
            val start = Span.week(first).start
            val stop = if (compact) span.end.plusDays(1) else first.plusMonths(1)
            for (week in 0..5) {
                if (start.plusWeeks(week.toLong()) >= stop) break
                Row {
                    repeat(7) { i ->
                        val date = start.plusDays(week * 7L + i)
                        val item = report.days[date]
                        val n = item?.amount ?: 0
                        val strength = sqrt(n.coerceAtLeast(0).toFloat()/peak)
                        Box(Modifier.weight(1f).padding(2.dp).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                            if (date >= first && date < stop && date in span) {
                                val fill = if (n < 0) Mist else lerp(colors.surfaceContainer,colors.primary,strength)
                                Surface({ if (item != null) open(date.toString(),item.rows) }, enabled = item != null,
                                    modifier = Modifier.semantics { contentDescription = "$date " + if (item != null) yuan(n,false,symbol) else "无支出" },
                                    color = fill, shape = MaterialTheme.shapes.small) {
                                    Text(if (date.dayOfMonth == 1 && date != first) "${date.monthValue}/1" else date.dayOfMonth.toString(),
                                        Modifier.fillMaxWidth().padding(vertical = 13.dp),
                                        textAlign = TextAlign.Center,style = MaterialTheme.typography.labelMedium,
                                        color = if (n < 0) CoverInk else if (strength > .55f) colors.onPrimary else colors.onSurface)
                                }
                            }
                        }
                    }
                }
            }
            Text("色深表示支出高 · 紫色为净退款 · 点日期查看",style = MaterialTheme.typography.labelMedium)
        } else {
            report.days.filterKeys { compact || YearMonth.from(it).toString() == month }.forEach { (date,item) ->
                TextButton({ open(date.toString(),item.rows) }) { Text("$date   ${funds(item.amount,false)}  ›") }
            }
        }
    }
}

@Composable
internal fun MerchantRank(model: BookModel, report: Breakdown, previous: Breakdown, open: OpenRows) {
    var all by rememberSaveable { mutableStateOf(false) }
    Column {
        val rules = if (model.selection.personalCny) remember { model.rules.catch { emit(emptyList()) } }
            .collectAsState(emptyList()).value.associate { it.merchant to it.category } else emptyMap()
        var compare by rememberSaveable { mutableStateOf(false) }
        val prior = remember(previous) { previous.merchants.associateBy { it.key } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("商家排行",Modifier.weight(1f),style = MaterialTheme.typography.titleLarge)
            if (report.merchants.isNotEmpty()) TextButton({ compare = !compare }) {
                Text(if (compare) "收起对比" else "上期对比")
            }
        }
        if (report.merchants.isEmpty()) Text("暂无记录")
        report.merchants.take(if (all) Int.MAX_VALUE else 5).forEachIndexed { i, s ->
            if (i > 0) HorizontalDivider(thickness = .5.dp)
            val label = s.key.ifEmpty { "商家未填写" }
            Row(Modifier.fillMaxWidth().clickable { open(label + "\n" + report.span.label(),s.rows) }
                .padding(vertical = 12.dp),verticalAlignment = Alignment.CenterVertically) {
                val categories = s.rows.map { it.groupId }.distinct()
                val category = categories.singleOrNull()
                Box(Modifier.size(36.dp).background(Amber.copy(alpha = .14f),androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(androidx.compose.ui.res.painterResource(categoryIcon(category)),null,
                        Modifier.size(21.dp),tint = MaterialTheme.colorScheme.onSurface)
                }
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(label, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    val history = when (val id = category) {
                        null -> "多分类"
                        "" -> "未分类"
                        else -> model.categoryName(id)
                    }
                    val rule = rules[s.key]?.takeUnless { it == category }
                    Text(if (rule == null) history else "$history · 默认 ${model.categoryName(rule)}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (s.key.isNotBlank() && model.selection.personalCny) MerchantButton(model,s.key)
                Text(funds(s.amount,false), style = AmountStyle.copy(fontFamily = DisplayFigures,fontSize = 17.sp))
            }
            if (compare) {
                val before = prior[s.key]
                val avg = s.averagePurchase
                Text((if (avg == null) "暂无消费" else "${s.purchases.size} 笔消费 · 均笔 " + funds(avg,false)) +
                    (if (before == null) " · 上期无记录" else " · 上期净支出 " + funds(before.amount,false)),
                    Modifier.padding(bottom = 10.dp),style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (report.merchants.size > 5) TextButton({ all = !all }) { Text(if (all) "收起" else "查看全部") }
    }
}

@Composable
internal fun MerchantButton(model: BookModel, shop: String) {
    var edit by remember(shop) { mutableStateOf(false) }
    IconButton({ edit = true }) { Icon(Icons.Outlined.Edit, "改分类", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) }
    if (!edit) return
    val rules by remember { model.rules.catch { emit(emptyList()) } }.collectAsState(emptyList())
    val current = rules.find { it.merchant == shop }?.category
    var choice by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { edit = false },title = { Text(shop) },text = {
        Column {
            Text("只更新商家记忆，已有流水保持原分类。")
            ExpensePicker(model,choice ?: current) { choice = it }
            if (failed) Text("未能保存，请重试",color = MaterialTheme.colorScheme.error)
        }
    },confirmButton = {
        TextButton({
            val selected = choice ?: return@TextButton
            scope.launch {
                runCatching { model.rememberMerchant(shop,selected) }.onSuccess { edit = false }.onFailure { failed = true }
            }
        },enabled = choice != null) { Text("保存") }
    },dismissButton = { TextButton({ edit = false }) { Text("取消") } })
}
