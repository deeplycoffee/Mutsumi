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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import java.math.BigDecimal

private fun capOf(input: String, currency: String): Long? = when {
    input.matches(Regex("0+([.]0{1,2})?")) -> 0L
    else -> runCatching { Money.parse(input,currency).minor }.getOrNull()
}

@Composable
internal fun PlanEditor(model: BookModel, day: LocalDate, plans: List<Plan>, initial: Plan?, adding: Cycle?,
                        saving: Boolean, close: () -> Unit, save: (List<Plan>) -> Unit) {
    val calendar = model.calendar
    var cycle by rememberSaveable { mutableStateOf(initial?.cycle ?: requireNotNull(adding)) }
    val daily = cycle == Cycle.WORKDAY || cycle == Cycle.WEEKEND
    var category by rememberSaveable { mutableStateOf(initial?.category ?: if (daily) "" else null) }
    var remove by remember { mutableStateOf(false) }
    val available = model.choices.filter { it.type == Group.EXPENSE && !it.archived }
    val valid = category != null && (category == "" || available.any { it.id == category })
    val active = remember(plans,day) { plans.forDay(day,calendar) }
    val fields = if (daily) listOf(Cycle.WORKDAY,Cycle.WEEKEND) else listOf(cycle)
    fun existing(field: Cycle) = active.find { it.category == category &&
        (it.cycle == field || field in weekly && it.cycle in weekly) }
    fun amount(field: Cycle) = existing(field)?.cap?.let { BigDecimal.valueOf(it,2).toPlainString() }.orEmpty()
    var first by rememberSaveable { mutableStateOf<String?>(null) }
    var second by rememberSaveable { mutableStateOf<String?>(null) }
    val inputs = fields.zip(listOf(first ?: amount(fields.first()),second ?: amount(Cycle.WEEKEND)))
    val changes = inputs.mapNotNull { (field,value) ->
        if (value.isEmpty() && existing(field) == null) null
        else Plan(category.orEmpty(),field,calendar.anchor(field,day),if (remove) null else capOf(value,model.selection.currency))
    }
    val ready = changes.isNotEmpty() && inputs.all { (field,value) ->
        capOf(value,model.selection.currency) != null || daily && value.isEmpty() && (valid || existing(field) == null)
    }
    val title = when {
        remove -> "移除这项预算？"
        daily -> "工作日与周末"
        cycle in weekly -> "按周设置"
        category == "" -> "月总预算"
        else -> "分类预算"
    }
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (initial == null && !remove) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        val options = available.map { it.name to it.id }
                        HistoryPicker("范围",category?.let(model::categoryName) ?: "请选择",
                            if (cycle == Cycle.MONTH) options else listOf("全部支出" to "") + options) { category = it }
                    }
                    AddCategory(model,Group.EXPENSE) { category = it }
                }
            } else Text(model.categoryName(category.orEmpty()))
            if (!remove && cycle in weekly) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    weekly.forEach { option ->
                        FilterChip(cycle == option, { cycle = option }, { Text(cycles.getValue(option)) })
                    }
                }
            }
            Text(if (cycle in weekly) Span.week(day).label() else calendar.periodOf(day).label(),
                style = MaterialTheme.typography.bodyMedium)
            if (cycle == Cycle.REPEAT) {
                val replaces = active.any { it.category == category && it.cycle in weekly } ||
                    plans.any { it.category == category && it.cycle in weekly && it.anchor >= planKey(Cycle.WEEK,day) }
                if (replaces) Text("将替换本周及以后该范围的周设置",color = MaterialTheme.colorScheme.error)
                else Text("每周一重新计算，跨月继续。")
            }
            if (!remove) {
                inputs.forEachIndexed { index,(field,value) ->
                    OutlinedTextField(value, { if (it.length <= 14) { if (index == 0) first = it else second = it } },
                        singleLine = true, label = { Text(if (daily) cycles.getValue(field) + "（${model.selection.currency}）" else "限额（${model.selection.currency}）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = value.isNotEmpty() && capOf(value,model.selection.currency) == null)
                }
                if (cycle != Cycle.REPEAT && initial == null && fields.any { existing(it) != null }) Text("保存后会替换该范围已有上限",style = MaterialTheme.typography.bodyMedium)
                if (daily) Text("留空表示不设限，清空会移除原限额。零额度表示不能花。",style = MaterialTheme.typography.bodyMedium)
                if (category != null && !valid) Text("分类已归档，只可移除")
                if (valid && ready) Text(model.categoryName(category.orEmpty()) + " · " + changes.joinToString("，") {
                    (if (it.cycle == Cycle.MONTH) "本期" else cycles.getValue(it.cycle)) + (it.cap?.let { n -> "上限 " + yuan(n,false,model.selection.symbol) } ?: "不限")
                }, color = MaterialTheme.colorScheme.primary)
            } else Text(if (daily) "同时移除工作日和周末限额，保留流水。" else "保留已有流水。")
        }
    }, confirmButton = {
        Button({ save(changes) }, enabled = !saving && (remove || valid && ready)) { Text(if (remove) "确认移除" else "保存") }
    },dismissButton = {
        Row {
            if (!remove && initial?.cap != null && cycle == initial.cycle) TextButton({ remove = true }) { Text("移除",color = MaterialTheme.colorScheme.error) }
            TextButton(close) { Text("取消") }
        }
    })
}

private val weekly = setOf(Cycle.WEEK,Cycle.REPEAT)

@Composable
internal fun CopyPlans(model: BookModel, day: LocalDate, plans: List<Plan>, saving: Boolean,
                       close: () -> Unit, save: (List<Plan>) -> Unit) {
    val key = model.calendar.monthOf(day)
    val changes = plans.forDay(model.calendar.start(key.minusMonths(1)),model.calendar).filter { plan ->
        plan.cycle !in weekly && (plan.category.isEmpty() || model.choices.any { it.id == plan.category && !it.archived })
    }.map { it.copy(anchor = model.calendar.anchor(it.cycle,day)) }
    AlertDialog(onDismissRequest = close,title = { Text("复制至 $key") },text = {
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("仅替换以下月度和每日上限。保留其他限制、周计划及调休。")
            if (changes.isEmpty()) {
                Text("上月没有可复制的限制")
                QuietCompanion(model)
            }
            changes.forEach { next ->
                val old = plans.find { it.category == next.category && it.anchor == next.anchor && it.cycle == next.cycle }
                Text(model.categoryName(next.category) + " · " + cycles[next.cycle] + "\n" +
                    (old?.cap?.let { funds(it,false) } ?: "未设") + " → " + funds(next.cap!!,false))
            }
        }
    },confirmButton = {
        TextButton({ save(changes) },enabled = !saving && changes.isNotEmpty()) { Text("确认复制") }
    },dismissButton = { TextButton(close) { Text("取消") } })
}
