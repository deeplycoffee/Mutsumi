package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import io.github.deeplycoffee.mutsumi.Display
import io.github.deeplycoffee.mutsumi.R
import io.github.deeplycoffee.mutsumi.data.EntryRow
import io.github.deeplycoffee.mutsumi.data.Choice
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ledger.Money
import java.time.*
import java.time.format.DateTimeFormatter

@Composable
internal fun History(
    rows: List<EntryRow>?, unavailable: Boolean, display: Display,
    scroll: LazyListState, choices: List<Choice>
) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = Section)) {
        item {
            BookHeader("流水") {
                Text("最近 20 笔", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        when {
            unavailable -> item { Text("账本暂时无法打开。请解锁设备后重启应用，保留本机数据。", Modifier.padding(Margin)) }
            rows == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            rows.isEmpty() -> item { Text("还没有流水，点下方 ＋ 记一笔。", Modifier.padding(Margin)) }
            else -> {
                rows.groupBy { it.bookDate }.forEach { (date, entries) ->
                    item(key = "date:$date") {
                        Text(date, Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            .fillMaxWidth().background(colors.primaryContainer, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onPrimaryContainer)
                    }
                    items(entries, key = { it.id }) { TransactionRow(it, display.privateMode, false, choices) }
                }
            }
        }
    }
}

@Composable
internal fun Cover(artwork: Boolean, compact: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    val height = with(LocalDensity.current) {
        val cap = maxOf(150.dp, window.width.toDp() * 0.76f)
        (window.height.toDp() * 0.36f).coerceIn(150.dp, cap)
    }
    val minHeight = when {
        !artwork -> 0.dp
        compact -> if (roomy()) 184.dp else 148.dp
        else -> height
    }
    Box(Modifier.fillMaxWidth().heightIn(min = minHeight).background(CoverInk),
        contentAlignment = Alignment.CenterStart
    ) {
        if (artwork) {
            Image(painterResource(R.drawable.rain), null, Modifier.matchParentSize(),
                contentScale = ContentScale.Crop, alignment = Alignment.CenterEnd)
        }
        content()
    }
}
internal fun categoryIcon(category: String?) = when (category) {
    "food" -> R.drawable.ic_cup
    "ride" -> R.drawable.ic_train
    "daily" -> R.drawable.ic_bag
    else -> R.drawable.ic_wallet
}

private val clock = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun TransactionRow(entry: EntryRow, hidden: Boolean, showDate: Boolean,
    choices: List<Choice> = emptyList(), expenseDetail: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val (label, sign) = when (entry.kind) {
        Kind.EXPENSE -> "支出" to "−"
        Kind.INCOME -> "收入" to "+"
        Kind.REFUND -> "退款" to "+"
        Kind.REPAYMENT -> "还款" to ""
        Kind.TRANSFER -> "转账" to ""
    }
    fun title(id: String) = choices.find { it.id == id }?.name ?: id
    val account = title(entry.account)
    val transfer = entry.kind.movesFunds
    val feeOnly = expenseDetail && transfer
    val name = when {
        feeOnly -> "${label}手续费"
        transfer -> "$label · $account → ${title(checkNotNull(entry.destination))}"
        entry.category != null -> "${title(entry.category)} · $account"
        else -> account + label
    }
    val time = Instant.ofEpochMilli(entry.createdAt).atZone(ZoneId.of(entry.zoneId)).format(clock)
    val currency = if (entry.currency == "CNY") "¥" else entry.currency + " "
    val amount = if (hidden) "••••" else if (feeOnly) "−" + currency + Money(entry.fee, entry.currency).decimal()
        else sign + currency + Money(entry.minor, entry.currency).decimal()
    val separate = amount.length > 11 || LocalDensity.current.fontScale > 1.3f
    Column(Modifier.padding(horizontal = Margin).semantics(mergeDescendants = true) {}) {
        Row(Modifier.padding(vertical = if (roomy()) 17.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(categoryIcon(entry.category)), null, tint = colors.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name)
                if (!hidden && !feeOnly && entry.fee > 0) {
                    Text("手续费 −" + currency + Money(entry.fee, entry.currency).decimal(),
                        style = MaterialTheme.typography.bodyMedium)
                }
                if (!hidden && entry.note.isNotBlank()) Text(entry.note, style = MaterialTheme.typography.bodyMedium)
                Text(if (showDate) "${entry.bookDate}  $time" else time,
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            if (!separate) MoneyText(amount, sign == "+")
        }
        if (separate) MoneyText(amount, sign == "+", Modifier.fillMaxWidth().padding(bottom = 10.dp))
        HorizontalDivider(thickness = 0.5.dp)
    }
}

@Composable
internal fun MoneyText(value: String, positive: Boolean, modifier: Modifier = Modifier) {
    Text(value, modifier, style = AmountStyle.copy(fontSize = if (roomy()) 23.sp else 20.sp), textAlign = TextAlign.End,
        color = if (positive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
}
