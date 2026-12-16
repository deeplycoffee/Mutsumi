package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import io.github.deeplycoffee.mutsumi.R
import io.github.deeplycoffee.mutsumi.data.EntryRow
import io.github.deeplycoffee.mutsumi.data.Choice
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ledger.Money
import java.time.*
import java.time.format.DateTimeFormatter
@Composable
internal fun Cover(artwork: Boolean, compact: Boolean = false,
                   imageId: Int = R.drawable.rain, motion: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    val height = with(LocalDensity.current) {
        val cap = maxOf(150.dp, window.width.toDp() * .635f)
        (window.height.toDp() * .34f).coerceIn(150.dp, cap)
    }
    val minHeight = when {
        !artwork -> 0.dp
        compact -> if (roomy()) 184.dp else 148.dp
        else -> height
    }
    Box(Modifier.fillMaxWidth().heightIn(min = minHeight).background(sceneInk),
        contentAlignment = Alignment.CenterStart
    ) {
        if (artwork) {
            CoverPainting(imageId,motion,Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(0f to sceneInk.copy(alpha=.72f), .42f to sceneInk.copy(alpha=.44f), .72f to Color.Transparent)))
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
    choices: List<Choice> = emptyList(), expenseDetail: Boolean = false,
    selectionMode: Boolean = false, selected: Boolean = false, home: Boolean = false, onClick: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val (label, sign) = when (entry.kind) {
        Kind.EXPENSE -> "支出" to "−"
        Kind.INCOME -> "收入" to "+"
        Kind.REFUND -> "退款" to "+"
        Kind.REPAYMENT -> "还款" to ""
        Kind.TRANSFER -> when {
            entry.peerId == null -> "转账" to ""
            entry.incoming -> "转入" to "+"
            else -> "转出" to "−"
        }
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
    val time = remember(entry.createdAt, entry.zoneId) {
        Instant.ofEpochMilli(entry.createdAt).atZone(ZoneId.of(entry.zoneId)).format(clock)
    }
    val currency = if (entry.currency == "CNY") "¥" else entry.currency + " "
    val amount = remember(entry, hidden, feeOnly) {
        if (hidden) "••••" else if (feeOnly) "−" + currency + Money(entry.fee, entry.currency).decimal()
        else sign + currency + Money(entry.minor, entry.currency).decimal()
    }
    val separate = amount.length > 11 || LocalDensity.current.fontScale > 1.3f
    val rowModifier = Modifier.fillMaxWidth().background(
        if (selected) colors.primaryContainer else Color.Transparent
    ).then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
        .padding(horizontal = Margin).semantics(mergeDescendants = true) {}
    Column(rowModifier) {
        Row(Modifier.padding(vertical = if (roomy()) 12.dp else 9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { onClick?.invoke() }, enabled = onClick != null)
                Spacer(Modifier.width(4.dp))
            }
            Box(if (home) Modifier.size(30.dp) else Modifier.size(35.dp)
                .background(Amber.copy(alpha = .14f),androidx.compose.foundation.shape.CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(categoryIcon(entry.category)), null, Modifier.size(if (home) 25.dp else 21.dp), tint = if (home) colors.primary else colors.onSurface)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val headline = if (!hidden && !transfer && !feeOnly && entry.note.isNotBlank()) entry.note else name
                Text(if (entry.voided) "已撤销 · $headline" else headline,
                    textDecoration = if (entry.voided) TextDecoration.LineThrough else TextDecoration.None)
                if (!hidden && !feeOnly && entry.peerCurrency != null && entry.peerMinor != null) {
                    Text((if (entry.incoming) "转出 " else "到账 ") + entry.peerCurrency + " " +
                        Money(entry.peerMinor,entry.peerCurrency).decimal(),style = MaterialTheme.typography.bodyMedium)
                }
                if (!hidden && !feeOnly && entry.fee > 0) {
                    Text("手续费 −" + currency + Money(entry.fee, entry.currency).decimal(),
                        style = MaterialTheme.typography.bodyMedium)
                }
                if (!hidden && transfer && entry.note.isNotBlank()) Text(entry.note, style = MaterialTheme.typography.bodyMedium)
                Text(if (showDate) "${entry.bookDate}  $time" else if (headline == name) time else "$name  ·  $time",
                    style = if (home) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            if (!separate) MoneyText(amount, sign == "+", muted = entry.voided, strike = entry.voided)
        }
        if (separate) MoneyText(amount, sign == "+", Modifier.fillMaxWidth().padding(bottom = 10.dp),
            muted = entry.voided, strike = entry.voided)
        HorizontalDivider(thickness = 0.5.dp)
    }
}

@Composable
internal fun MoneyText(value: String, positive: Boolean, modifier: Modifier = Modifier, muted: Boolean = false,
    strike: Boolean = false
) {
    Text(value, modifier, style = AmountStyle.copy(fontFamily = DisplayFigures,fontSize = if (roomy()) 20.sp else 18.sp), textAlign = TextAlign.End,
        color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant
            else if (positive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        textDecoration = if (strike) TextDecoration.LineThrough else TextDecoration.None)
}
