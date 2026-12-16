package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.LocalDate

private val Window.label get() = when (this) {
    Window.MONTH -> "本月"
    Window.WEEK -> "本周"
    Window.DAY -> "今日"
}

@Composable
private fun CategorySlot(modifier: Modifier, stacked: Boolean, ring: @Composable () -> Unit,
                         details: @Composable () -> Unit) {
    if (stacked) {
        Row(modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            ring()
            Column(Modifier.weight(1f).padding(start = 16.dp)) { details() }
        }
    } else {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            ring()
            details()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeCategories(model: BookModel, data: Snapshot, limits: List<Allowance>,
                            day: LocalDate, hidden: Boolean, budget: () -> Unit) {
    val choices = model.choices.filter { it.type == Group.EXPENSE && !it.archived }
    val defaults = limits.sortedByDescending { it.pressure }.map { it.category }
        .filter { id -> choices.any { it.id == id } }.distinct().take(3)
    var pins by remember { mutableStateOf(model.pinnedCategories()) }
    val ids = pins.filter { id -> choices.any { it.id == id } }.ifEmpty { defaults }
    val windows = remember { mutableStateMapOf<String, Window>() }
    fun period(id: String) = windows[id] ?: model.categoryWindow(id) ?: Window.entries.firstOrNull { window ->
        limits.any { it.category == id && window.matches(it.cycle) }
    } ?: Window.MONTH
    var managing by remember(hidden) { mutableStateOf(false) }
    var focus by remember(ids,hidden) { mutableStateOf<String?>(null) }
    val span = data.calendar.periodOf(day)
    val colors = MaterialTheme.colorScheme
    if (managing) PinPicker(model, choices, ids, { managing = false }) {
        pins = it
        model.pinCategories(it)
        managing = false
    }
    Column(Modifier.padding(horizontal = Margin)) {
        HorizontalDivider(thickness = .5.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("分类余量",Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
            if (!hidden) TextButton({ managing = true }) { Text("管理") }
            TextButton(budget) { Text("全部预算",style = MaterialTheme.typography.bodyMedium) }
        }
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val stacked = scale > 1.2f || ids.any { id ->
            limits.any { it.category == id && period(id).matches(it.cycle) && it.left !in -99999L..999999L }
        }
        FlowRow(maxItemsInEachRow = if (stacked) 1 else 3) {
            ids.forEach { id -> key(id) {
                val window = period(id)
                val item = limits.find { it.category == id && window.matches(it.cycle) }
                val tint = if (item == null) colors.outline else allowanceTint(item)
                val name = model.categoryName(id)
                var menu by remember { mutableStateOf(false) }
                CategorySlot(Modifier.weight(1f).background(if (focus == id) colors.surfaceContainer
                    else androidx.compose.ui.graphics.Color.Transparent, MaterialTheme.shapes.medium)
                    .clickable(enabled = !hidden, onClickLabel = "查看$name 近七天支出") {
                        focus = id.takeUnless { it == focus }
                    }.padding(vertical = 2.dp), stacked, ring = {
                    Box(Modifier.size(56.dp),contentAlignment = Alignment.Center) {
                        if (item != null) CircularProgressIndicator(
                            progress = { if (item.left <= 0) 0f else 1f - item.fraction },
                            modifier = Modifier.fillMaxSize(), color = tint,
                            trackColor = colors.outlineVariant.copy(alpha = .55f), strokeWidth = 3.6.dp)
                        Icon(painterResource(categoryIcon(id)), null, Modifier.size(25.dp), tint = colors.primary)
                    }
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name,Modifier.weight(1f,fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp))
                        Box {
                            Text(window.label + " ▾", Modifier.clickable(enabled = !hidden, onClickLabel = "切换$name 周期") { menu = true }
                                .padding(horizontal = 5.dp,vertical = 8.dp),color = colors.primary,style = MaterialTheme.typography.labelMedium)
                            DropdownMenu(menu, { menu = false }) {
                                Window.entries.forEach { option ->
                                    DropdownMenuItem(text = { Text(option.label) }, onClick = {
                                        windows[id] = option
                                        model.saveWindow(id,option)
                                        menu = false
                                    })
                                }
                            }
                        }
                    }
                    if (!hidden) {
                        val label = if (item == null) "未设额度" else balance(item.left)
                        Text(buildAnnotatedString {
                            append(label)
                            if (item != null) addStyle(SpanStyle(fontFamily = DisplayFigures, fontSize = 17.sp),
                                label.indexOf(' ') + 1, label.length)
                        },style = MaterialTheme.typography.bodyMedium,
                            color = when {
                                item == null -> colors.onSurfaceVariant
                                item.left < 0 -> colors.error
                                else -> colors.primary
                            })
                    }
                }
            } }
        }
        if (ids.isEmpty() && !hidden) Text("在管理中固定常用分类，最多三项。", style = MaterialTheme.typography.bodyMedium)
        if (!hidden) {
            focus?.let { id -> key(id,period(id)) {
                val window = period(id)
                CategoryTrend(model,data,day,id,window,limits.find { it.category == id && window.matches(it.cycle) },budget)
            } }
            HorizontalDivider(Modifier.padding(top = 12.dp),thickness = .5.dp)
            var other by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().clickable { other = true }.heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("其他",Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
                Text("本期净支出 " + funds(data.otherSpend(span,ids),false) + "  ›", style = MaterialTheme.typography.bodyMedium)
            }
            HorizontalDivider(thickness = .5.dp)
            if (other) WithInsights(model,span) { detail ->
                val groups = remember(detail,ids) { detail.breakdown(span).categories.filterNot { it.key in ids } }
                OtherCategories(model,span,groups) { other = false }
            }
        }
    }
}

@Composable
private fun OtherCategories(model: BookModel, span: Span, groups: List<Segment>, close: () -> Unit) {
    var selected by remember { mutableStateOf<String?>(null) }
    fun label(id: String) = if (id.isBlank()) "未分类" else model.categoryName(id)
    val group = groups.find { it.key == selected }
    if (group != null) {
        Statement(model,label(group.key) + "\n" + span.label(),group.rows) { selected = null }
        return
    }
    AlertDialog(onDismissRequest = close, title = { Text("其他 · 未固定分类") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(span.label(),style = MaterialTheme.typography.bodyMedium)
            if (groups.isEmpty()) Text("本期没有其他支出")
            groups.forEach { item ->
                Row(Modifier.fillMaxWidth().clickable { selected = item.key }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(label(item.key),Modifier.weight(1f))
                    Text(funds(item.amount,false) + "  ›",color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }, confirmButton = { TextButton(close) { Text("关闭") } })
}

@Composable
private fun PinPicker(model: BookModel, choices: List<Choice>, ids: List<String>,
                      close: () -> Unit, save: (List<String>) -> Unit) {
    var selected by remember { mutableStateOf(ids) }
    AlertDialog(onDismissRequest = close, title = { Text("首页常用分类") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("按勾选顺序排列，最多三项。其余支出汇入「其他」。",style = MaterialTheme.typography.bodyMedium)
            choices.forEach { choice ->
                val index = selected.indexOf(choice.id)
                val enabled = index >= 0 || selected.size < 3
                Row(Modifier.fillMaxWidth().clickable(enabled = enabled) {
                    selected = if (index >= 0) selected - choice.id else selected + choice.id
                }.heightIn(min = 48.dp),verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(index >= 0,null,enabled = enabled)
                    Text(choice.name,Modifier.weight(1f).padding(start = 8.dp))
                    if (index >= 0) Text((index + 1).toString(),color = MaterialTheme.colorScheme.primary)
                }
            }
            AddCategory(model,Group.EXPENSE) { if (selected.size < 3) selected = selected + it }
            TextButton({ save(emptyList()) }) { Text("恢复按预算压力排序") }
        }
    },confirmButton = { TextButton({ save(selected) }, enabled = selected.isNotEmpty()) { Text("保存") } },
        dismissButton = { TextButton(close) { Text("取消") } })
}

@Composable
private fun CategoryTrend(model: BookModel, data: Snapshot, day: LocalDate, id: String, window: Window,
                          limit: Allowance?, budget: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val mean = remember(data,day) { data.meanBalance(id,window,day) }
    val points = remember(data,day) { data.lastWeek(id,day) }
    val range = window.span(day,data.calendar)
    var selected by remember { mutableStateOf<LocalDate?>(null) }
    var pacing by remember { mutableStateOf(false) }
    val reveal = remember { BringIntoViewRequester() }
    LaunchedEffect(reveal) {
        withFrameNanos { }
        reveal.bringIntoView()
    }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(reveal).padding(top = 8.dp).background(colors.surfaceContainer,MaterialTheme.shapes.large)
        .padding(12.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val showPace = model.display.dailyCategories && range.days > 1 && limit != null
        if (showPace && limit != null) {
            val average = funds(data.todayFor(limit,day).second,false)
            Text(buildAnnotatedString {
                append("日均可用  ")
                val start = length
                append(average)
                addStyle(SpanStyle(fontFamily = DisplayFigures,fontSize = 24.sp,color = colors.primary),start,length)
            }, style = MaterialTheme.typography.titleMedium)
        }
        Text(model.categoryName(id) + " · " + window.label + "净支出 " + funds(data.spend.usage(range,id),false),
            style = MaterialTheme.typography.bodyMedium)
        if (limit == null) TextButton(budget) { Text("未设额度 · 去设置") }
        val unit = when (window) { Window.MONTH -> "月"; Window.WEEK -> "周"; Window.DAY -> "日" }
        Text(if (mean == null) "暂无${unit}均余额" else "近 ${mean.samples} ${unit} · ${unit}均余额 " + funds(mean.minor,false),
            style = MaterialTheme.typography.bodyMedium,color = colors.onSurfaceVariant)
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (pacing && showPace) "日均可用" else "近七天净支出",Modifier.weight(1f))
            if (showPace)
                TextButton({ pacing = !pacing }) { Text(if (pacing) "看支出" else "看日均") }
        }
        if (pacing && showPace && limit != null) PaceChart(data.pace(limit,day))
        else SpendBars(points) { selected = it }
    }
    selected?.let { date ->
        WithInsights(model,Span(date)) { detail ->
            Statement(model,model.categoryName(id) + "\n$date",
                detail.breakdown(Span(date)).expenses.filter { it.groupId == id }) { selected = null }
        }
    }
}

@Composable
private fun SpendBars(points: List<Spend>, choose: (LocalDate) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val peak = points.maxOf { kotlin.math.abs(it.minor.toDouble()) }.coerceAtLeast(1.0)
    val positive = if (points.any { it.minor > 0 }) 94.dp else 8.dp
    val negative = if (points.any { it.minor < 0 }) 94.dp else 0.dp
    val labels = points.map { java.math.BigDecimal.valueOf(it.minor,2).stripTrailingZeros().toPlainString() }
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val wide = labels.maxOf { it.length } * scale > 5.5f || scale > 1.45f
    val scroll = rememberScrollState(initial = Int.MAX_VALUE)
    Row(if (wide) Modifier.horizontalScroll(scroll) else Modifier.fillMaxWidth()) {
        points.forEachIndexed { index, point ->
            val value = labels[index]
            val tint = when {
                point.minor < 0 -> colors.tertiary
                point == points.last() || point.minor.toDouble() == peak -> colors.primary
                else -> colors.primary.copy(alpha = .48f)
            }
            val bar = Modifier.width(25.dp).height((94 * kotlin.math.abs(point.minor.toDouble()) / peak)
                .toFloat().dp.coerceAtLeast(2.dp)).background(tint,MaterialTheme.shapes.extraSmall)
            val width = if (wide) Modifier.widthIn(min = 58.dp).width(IntrinsicSize.Max).padding(horizontal = 4.dp) else Modifier.weight(1f)
            Column(width.clickable { choose(point.day) }.semantics { contentDescription = "${point.day} 净支出 $value，查看流水" },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, Modifier.padding(bottom = 3.dp), style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp), maxLines = 1)
                Box(Modifier.fillMaxWidth().height(positive),contentAlignment = Alignment.BottomCenter) {
                    if (!wide && positive > 8.dp) repeat(4) {
                        HorizontalDivider(Modifier.padding(bottom = positive * ((it+1) / 4f)),
                            thickness = .5.dp,color = colors.outlineVariant.copy(alpha = .52f))
                    }
                    if (point.minor > 0) Box(bar)
                }
                HorizontalDivider()
                Box(Modifier.height(negative),contentAlignment = Alignment.TopCenter) { if (point.minor < 0) Box(bar) }
                Text(if (point.day == LocalDate.now()) "今天" else point.day.dayOfMonth.toString(),
                    Modifier.padding(top = 4.dp),style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
