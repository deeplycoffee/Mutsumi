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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import java.math.BigDecimal

private fun capOf(input: String): Long? = when {
    input.matches(Regex("0+([.]0{1,2})?")) -> 0L
    else -> runCatching { Money.parse(input).minor }.getOrNull()
}

@Composable
internal fun PlanEditor(model: BookModel, day: LocalDate, plans: List<Plan>, initial: Plan?, saving: Boolean,
                        close: () -> Unit, save: (Plan) -> Unit) {
    var category by rememberSaveable { mutableStateOf(initial?.category) }
    var cycle by rememberSaveable { mutableStateOf(initial?.cycle ?: Cycle.MONTH) }
    var input by rememberSaveable { mutableStateOf(initial?.cap?.let { BigDecimal.valueOf(it,2).toPlainString() }.orEmpty()) }
    var remove by remember { mutableStateOf(false) }
    val anchor = planKey(cycle,day)
    val existing = plans.forDay(day).find { it.category == category &&
        (it.cycle == cycle || (cycle in weekly && it.cycle in weekly)) }
    val cap = capOf(input)
    val available = model.choices.filter { it.type == Group.EXPENSE && !it.archived }
    val valid = category != null && (category == "" || available.any { it.id == category })
    AlertDialog(onDismissRequest = close,title = { Text(when {
            remove -> "确认移除限制？"
            initial == null -> "添加预算"
            initial.category.isEmpty() && initial.cycle == Cycle.MONTH -> "月总预算"
            else -> "调整预算"
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (initial == null && !remove) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            HistoryPicker("范围",category?.let(model::categoryName) ?: "请选择",
                                listOf("全部支出" to "") + available.map { it.name to it.id }) { category = it.orEmpty() }
                        }
                        AddCategory(model,Group.EXPENSE) { category = it }
                    }
                } else Text(model.categoryName(category.orEmpty()))
                if (!remove && (initial == null || initial.cycle in weekly)) {
                    HistoryPicker("周期",cycles.getValue(cycle),cycles.filterKeys { initial == null || it in weekly }
                        .map { it.value to it.key.name }) { cycle = Cycle.valueOf(requireNotNull(it)) }
                } else Text(cycles.getValue(cycle))
                Text(when (cycle) {
                    Cycle.REPEAT -> "从 $anchor 起，覆盖本周及以后该范围的所有周设置"
                    Cycle.WEEK -> Span.week(day).label() + "，不影响其他周"
                    else -> Span.month(day).label() + "，仅当月生效"
                },style = MaterialTheme.typography.bodyMedium)
                if (!remove) {
                    existing?.let { Text("当前上限 ${yuan(it.cap!!,false)}，保存后替换") }
                    OutlinedTextField(input,{ if (it.length <= 14) input = it },singleLine = true,
                        label = { Text("限额（元）") },keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = input.isNotEmpty() && cap == null)
                    if (category != null && !valid) Text("分类已归档，只可移除")
                }
            }
        }, confirmButton = {
            TextButton({ save(Plan(requireNotNull(category),cycle,anchor,if (remove) null else cap)) },
                enabled = !saving && (remove || (valid && cap != null))) { Text(if (remove) "确认移除" else "保存") }
        },dismissButton = {
            Row {
                if (!remove && initial != null && existing != null) TextButton({ remove = true }) { Text("移除",color = MaterialTheme.colorScheme.error) }
                TextButton(close) { Text("取消") }
            }
        })
}

private val weekly = setOf(Cycle.WEEK,Cycle.REPEAT)

@Composable
internal fun CopyPlans(model: BookModel, day: LocalDate, plans: List<Plan>, saving: Boolean,
                       close: () -> Unit, save: (List<Plan>) -> Unit) {
    val changes = plans.forDay(day.minusMonths(1)).filter { plan ->
        plan.cycle !in weekly && (plan.category.isEmpty() || model.choices.any { it.id == plan.category && !it.archived })
    }.map { it.copy(anchor = planKey(it.cycle,day)) }
    AlertDialog(onDismissRequest = close,title = { Text("复制至 ${YearMonth.from(day)}") },text = {
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("仅替换以下月度和每日上限。保留其他限制、周计划及调休。")
            if (changes.isEmpty()) Text("上月没有可复制的限制")
            changes.forEach { next ->
                val old = plans.find { it.category == next.category && it.anchor == next.anchor && it.cycle == next.cycle }
                Text(model.categoryName(next.category) + " · " + cycles[next.cycle] + "\n" +
                    (old?.cap?.let { yuan(it,false) } ?: "未设") + " → " + yuan(next.cap!!,false))
            }
        }
    },confirmButton = {
        TextButton({ save(changes) },enabled = !saving && changes.isNotEmpty()) { Text("确认复制") }
    },dismissButton = { TextButton(close) { Text("取消") } })
}
