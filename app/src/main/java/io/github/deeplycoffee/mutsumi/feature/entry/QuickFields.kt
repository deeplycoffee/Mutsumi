package io.github.deeplycoffee.mutsumi.feature.entry

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Edit
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.R
import io.github.deeplycoffee.mutsumi.data.Choice
import io.github.deeplycoffee.mutsumi.data.Group
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ui.*
import java.time.LocalDate
import kotlinx.coroutines.flow.catch

internal val modes = linkedMapOf(
    Kind.EXPENSE to "支出", Kind.INCOME to "收入", Kind.TRANSFER to "转账", Kind.REPAYMENT to "还款"
)

@Composable
internal fun Modes(model: BookModel) {
    val kinds = modes.keys.toList()
    BookTabs(modes.values.toList(), kinds.indexOf(model.draft.kind), Modifier.padding(horizontal = Margin)) {
        model.updateDraft(model.draft.select(kinds[it], model.choices))
    }
}

private enum class Field(val title: String) {
    SOURCE("选择账户"), TARGET("收款账户"), CATEGORY("选择分类"), FEE("手续费"), NOTE("备注")
}

@Composable
internal fun QuickFields(model: BookModel) {
    val d = model.draft
    val choices = model.choices
    val colors = MaterialTheme.colorScheme
    val hidden = model.display.privateMode
    val group = if (d.kind == Kind.INCOME) Group.INCOME else Group.EXPENSE
    val scope = model.selection
    val usage by produceState(emptyMap<String,Int>(),scope,hidden) {
        value = if (hidden) emptyMap() else runCatching { model.recentCategories(scope) }.getOrDefault(emptyMap())
    }
    val categories = remember(choices,group,usage) {
        choices.filter { it.type == group && !it.archived }.sortedByDescending { usage[it.id] ?: 0 }
    }
    fun name(id: String?) = choices.find { it.id == id }?.name
    var field by remember { mutableStateOf<Field?>(null) }
    Column(Modifier.padding(horizontal = Margin)) {
        if (!d.kind.movesFunds) {
            Row(Modifier.padding(vertical = 5.dp),horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                val current = categories.find { it.id == d.category }
                val shown = if (current == null || current in categories.take(3)) categories.take(3)
                    else categories.take(2) + current
                for (item in shown) {
                    val selected = d.category == item.id
                    Surface(selected = selected, onClick = {
                        model.updateDraft(d.copy(category = if (selected) null else item.id))
                    }, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium,
                        color = if (selected) colors.primaryContainer else colors.surface,
                        border = if (selected) androidx.compose.foundation.BorderStroke(1.dp,colors.primary.copy(alpha = .4f)) else null) {
                        Column(Modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(painterResource(categoryIcon(item.id)), null, tint = colors.primary)
                            Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
                TextButton(onClick = { field = Field.CATEGORY }, modifier = Modifier.weight(1f)) { Text("全部") }
            }
        }
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_wallet), null, tint = colors.primary)
            TextButton(onClick = { field = Field.SOURCE }, modifier = Modifier.weight(1f)) {
                if (!d.kind.movesFunds) {
                    Text("账户", style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
                    Spacer(Modifier.weight(1f))
                }
                Text((name(d.account) ?: "选择账户") + "  ›", style = MaterialTheme.typography.bodyLarge)
            }
            if (d.kind.movesFunds) {
                Text("→")
                TextButton(onClick = { field = Field.TARGET }, modifier = Modifier.weight(1f)) {
                    Text((name(d.target) ?: "选择账户") + "  ›", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        if (d.kind == Kind.TRANSFER) {
            val source = model.selection.currency
            val codes = io.github.deeplycoffee.mutsumi.data.currencies.keys
            HistoryPicker("到账币种", d.targetCurrency ?: source, codes.map { it to it }) {
                model.updateDraft(d.copy(targetCurrency = it?.takeUnless { code -> code == source },received = ""))
            }
            d.targetCurrency?.let { code ->
                OutlinedTextField(d.received,{ if (it.length <= 22) model.updateDraft(d.copy(received = it)) },
                    Modifier.fillMaxWidth(),singleLine = true,label = { Text("实际到账 · $code") },
                    visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Text("上方填转出本金，手续费另扣 $source",style = MaterialTheme.typography.bodyMedium)
            }
        }
        HorizontalDivider()
        Row {
            TextButton(onClick = datePicker(d.date, pastOnly = true) {
                model.updateDraft(d.copy(date = it))
            }, modifier = Modifier.weight(if (d.kind.movesFunds) 1.5f else 1.35f), contentPadding = PaddingValues(2.dp)) {
                Icon(Icons.Outlined.DateRange, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(when {
                    d.date == LocalDate.now() -> "今天  ˅"
                    d.date.year == LocalDate.now().year -> "${d.date.monthValue}月${d.date.dayOfMonth}日"
                    else -> d.date.toString()
                })
            }
            if (d.kind.movesFunds) TextButton(onClick = { field = Field.FEE }, modifier = Modifier.weight(1f)) {
                Text(if (d.fee.isBlank() || hidden) "手续费" else "费 ${model.selection.symbol}${d.fee}")
            }
            TextButton(onClick = { field = Field.NOTE }, modifier = Modifier.weight(1f)) {
                if (!d.kind.movesFunds) {
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (d.kind.movesFunds) "备注" else if (d.note.isBlank()) "添加备注" else "编辑备注")
            }
        }
    }

    val target = field ?: return
    val options = when (target) {
        Field.SOURCE -> d.sources(choices)
        Field.TARGET -> d.destinations(choices)
        Field.CATEGORY -> categories
        else -> null
    }
    val fee = target == Field.FEE
    var value by remember(target) { mutableStateOf(if (fee) d.fee else d.note) }
    val suggestShop = target == Field.NOTE && !hidden && scope.personalCny && d.kind == Kind.EXPENSE
    val rules = if (suggestShop) remember { model.rules.catch { emit(emptyList()) } }.collectAsState(emptyList()).value else emptyList()
    val suggested = rules.firstOrNull { it.merchant == value.trim() }?.let { rule ->
        categories.find { it.id == rule.category }
    }
    var applySuggestion by remember(value, suggested) { mutableStateOf(d.category == null) }
    fun choose(item: Choice) {
        val next = when (target) {
            Field.SOURCE -> {
                val from = d.copy(account = item.id)
                if (item.id == d.target) from.copy(target = from.destinations(choices).firstOrNull()?.id) else from
            }
            Field.TARGET -> d.copy(target = item.id)
            else -> d.copy(category = item.id)
        }
        model.updateDraft(next)
        field = null
    }
    AlertDialog(
        onDismissRequest = { field = null },
        title = { Text(target.title) },
        text = {
            when {
                options == null -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value, { value = if (fee) it else it.take(160) }, singleLine = fee,
                        visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
                        keyboardOptions = KeyboardOptions(keyboardType = if (fee) KeyboardType.Decimal else KeyboardType.Text),
                        placeholder = { Text(if (fee) "留空表示免手续费" else "写下商家或用途") }
                    )
                    if (suggestShop) {
                        val recent by remember { model.recentShops.catch { } }.collectAsState(emptyList())
                        val names = (recent + rules.map { it.merchant }).distinct()
                            .filter { it.contains(value.trim(), ignoreCase = true) && it != value }.take(8)
                        if (names.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            names.forEach { name -> SuggestionChip({ value = name }, { Text(name) }) }
                        }
                        if (suggested != null && suggested.id != d.category) {
                            Row(Modifier.fillMaxWidth().clickable { applySuggestion = !applySuggestion }.heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(applySuggestion, null)
                                Text("使用商家分类 · ${suggested.name}", Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
                options.isEmpty() -> Text(if (target == Field.CATEGORY) "还没有可用分类" else "请先到设置的账户与分类中新增或恢复。")
                else -> LazyColumn {
                    items(options, key = { it.id }) { item ->
                        val selected = item.id == when (target) {
                            Field.SOURCE -> d.account
                            Field.TARGET -> d.target
                            else -> d.category
                        }
                        Surface(selected = selected,onClick = { choose(item) },shape = MaterialTheme.shapes.medium,
                            color = if (selected) colors.primaryContainer else colors.surface) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(painterResource(categoryIcon(item.id)),null,tint = colors.primary)
                                Text(item.name,Modifier.weight(1f).padding(horizontal = 12.dp))
                                if (selected) Text("✓",color = colors.primary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (target == Field.CATEGORY) {
                io.github.deeplycoffee.mutsumi.ui.AddCategory(model,group) {
                    model.updateDraft(d.copy(category = it))
                    field = null
                }
            }
            if (options == null) TextButton(onClick = {
                model.updateDraft(if (fee) d.copy(fee = value.trim()) else d.copy(note = value,
                    category = suggested?.id?.takeIf { applySuggestion } ?: d.category))
                field = null
            }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = { field = null }) { Text("取消") } }
    )
}
