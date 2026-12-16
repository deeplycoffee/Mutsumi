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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.BookModel.HomeSection
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.LocalDate
import kotlinx.coroutines.launch

private val Window.label get() = when (this) {
    Window.MONTH -> "本月"
    Window.WEEK -> "本周"
    Window.DAY -> "今日"
}

@Composable
private fun CategoryLine(id: String, name: String, period: Window, item: Allowance?, selected: Boolean,
                         hidden: Boolean, select: () -> Unit, change: (Window) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = if (item == null) colors.outline else allowanceTint(item)
    val label = if (item == null) "未设额度" else balance(item.left)
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f ||
        label.length > 10 || name.length > 4
    var menu by remember { mutableStateOf(false) }
    val meter: @Composable RowScope.() -> Unit = {
        val fraction = if (item == null || item.left <= 0) 0f else (1f - item.fraction).coerceIn(0f,1f)
        Box(Modifier.weight(1f).height(8.dp).background(colors.outlineVariant.copy(alpha = .56f),MaterialTheme.shapes.medium)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(tint,MaterialTheme.shapes.medium))
        }
        if (!hidden) Text(buildAnnotatedString {
            append(label)
            if (item != null) addStyle(SpanStyle(fontFamily = DisplayFigures),label.indexOf(' ') + 1,label.length)
        }, Modifier.widthIn(min = 85.dp).padding(start = 8.dp),textAlign = androidx.compose.ui.text.style.TextAlign.End,
            color = if (item == null) colors.onSurfaceVariant else if (item.left < 0) colors.error else colors.primary,
            style = MaterialTheme.typography.bodyLarge)
    }
    Column(Modifier.fillMaxWidth().clickable(enabled = !hidden,onClickLabel = "查看$name 近七天支出", onClick = select)) {
        Row(Modifier.heightIn(min = 52.dp),verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(categoryIcon(id)),null,Modifier.size(23.dp),tint = colors.primary)
            Text(name, if (stacked) Modifier.weight(1f).padding(start = 8.dp) else Modifier.padding(start = 7.dp).widthIn(min = 37.dp),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                color = if (selected) colors.primary else colors.onSurface)
            Box(Modifier.padding(horizontal = 7.dp)) {
                Text(period.label + " ▾", Modifier.clickable(enabled = !hidden,onClickLabel = "切换$name 周期") { menu = true }
                    .padding(vertical = 9.dp).border(.7.dp,colors.outlineVariant,androidx.compose.foundation.shape.CircleShape)
                    .padding(horizontal = 9.dp,vertical = 3.dp),style = MaterialTheme.typography.labelMedium)
                DropdownMenu(menu,{ menu = false }) {
                    Window.entries.forEach { option ->
                        DropdownMenuItem(text = { Text(option.label) },onClick = { change(option); menu = false })
                    }
                }
            }
            if (!stacked) meter()
        }
        if (stacked) Row(Modifier.fillMaxWidth().padding(bottom = 10.dp),verticalAlignment = Alignment.CenterVertically) { meter() }
    }
    HorizontalDivider(thickness = .5.dp)
}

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
        if (model.shows(HomeSection.CATEGORIES)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("分类余量",Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
                if (!hidden) TextButton({ managing = true }) { Text("管理") }
                TextButton(budget) { Text("全部预算",style = MaterialTheme.typography.bodyMedium) }
            }
            ids.forEach { id -> key(id) {
                val window = period(id)
                val limit = limits.find { it.category == id && window.matches(it.cycle) }
                CategoryLine(id,model.categoryName(id),window,limit,focus == id,hidden,
                    select = { focus = id.takeUnless { it == focus } }) { option ->
                    windows[id] = option
                    model.saveWindow(id,option)
                }
                if (!hidden && focus == id) key(window) {
                    CategoryTrend(model,data,day,id,window,limit)
                }
            } }
            if (ids.isEmpty() && !hidden) Text("在管理中固定常用分类，最多三项。", style = MaterialTheme.typography.bodyMedium)
        }
        if (!hidden && model.shows(HomeSection.OTHER)) {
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
                          limit: Allowance?) {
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
        if (showPace) {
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

        val unit = when (window) { Window.MONTH -> "月"; Window.WEEK -> "周"; Window.DAY -> "日" }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (mean == null) "暂无${unit}均余额" else "近 ${mean.samples} ${unit} · ${unit}均余额 " + funds(mean.minor,false),
                Modifier.weight(1f),style = MaterialTheme.typography.bodyMedium,color = colors.onSurfaceVariant)
            EditCategoryLimit(model,data,day,id,window,limit)
        }
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (pacing && showPace) "日均可用" else "近七天净支出",Modifier.weight(1f))
            if (showPace)
                TextButton({ pacing = !pacing }) { Text(if (pacing) "看支出" else "看日均") }
        }
        if (pacing && showPace) PaceChart(data.pace(limit,day))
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
private fun EditCategoryLimit(model: BookModel, data: Snapshot, day: LocalDate, id: String, window: Window, limit: Allowance?) {
    var editing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    TextButton({ editing = true }) { Text(if (limit == null) "设置额度" else "调整预算") }
    if (!editing) return
    val cycle = limit?.cycle ?: when (window) {
        Window.MONTH -> Cycle.MONTH
        Window.WEEK -> Cycle.WEEK
        Window.DAY -> Cycle.WORKDAY
    }
    val plan = Plan(id,cycle,data.calendar.anchor(cycle,day),limit?.cap)
    PlanEditor(model,day,data.plans,plan,null,saving,{ editing = false }) { changes ->
        if (!saving) {
            saving = true
            scope.launch {
                try {
                    model.savePlans(changes)
                    editing = false
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    android.widget.Toast.makeText(context,"预算未保存，请重试",android.widget.Toast.LENGTH_SHORT).show()
                } finally {
                    saving = false
                }
            }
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
