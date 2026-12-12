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
import androidx.compose.ui.graphics.Color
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
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ledger.Money
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
internal fun EntriesPage(
    page: Page, rows: List<EntryRow>?, unavailable: Boolean, display: Display,
    scroll: LazyListState, history: () -> Unit
) {
    val home = page == Page.Home
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = Section)) {
        item {
            if (home) {
                Cover(display.artwork)
                Row(
                    Modifier.padding(horizontal = Margin).fillMaxWidth().heightIn(min = 68.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("最近流水", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = history) { Text("查看流水  ›") }
                }
            } else {
                BookHeader("流水") {
                    Text("最近 20 笔", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        when {
            unavailable -> item { Text("账本暂时无法打开。请解锁设备后重启应用，保留本机数据。", Modifier.padding(Margin)) }
            rows == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            rows.isEmpty() -> item { Text("还没有流水，点下方 ＋ 记一笔。", Modifier.padding(Margin)) }
            else -> {
                val visible = if (home) rows.take(3) else rows
                visible.groupBy { it.bookDate }.forEach { (date, entries) ->
                    if (!home) item(key = "date:$date") {
                        Text(date, Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            .fillMaxWidth().background(colors.primaryContainer, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onPrimaryContainer)
                    }
                    items(entries, key = { it.id }) { TransactionRow(it, display.privateMode, home) }
                }
            }
        }
    }
}

@Composable
internal fun Cover(artwork: Boolean, compact: Boolean = false) {
    if (!artwork) {
        BookHeader("小睦账本") {
            if (compact) Text("本机加密存储", style = MaterialTheme.typography.labelMedium)
        }
        return
    }
    val window = LocalWindowInfo.current.containerSize
    val height = with(LocalDensity.current) {
        val cap = maxOf(150.dp, window.width.toDp() * 0.76f)
        (window.height.toDp() * 0.36f).coerceIn(150.dp, cap)
    }
    Box(
        Modifier.fillMaxWidth().heightIn(min = when {
            compact -> if (roomy()) 184.dp else 148.dp
            else -> height
        }).background(CoverInk),
        contentAlignment = Alignment.CenterStart
    ) {
        Image(
            painterResource(R.drawable.rain), null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alignment = Alignment.CenterEnd
        )
        Column(Modifier.padding(Margin)) {
            Text("小睦账本", style = MaterialTheme.typography.headlineMedium, color = Color.White,
                letterSpacing = 1.sp)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.size(42.dp, 2.dp).background(Amber))
            Spacer(Modifier.height(Section))
            if (compact) {
                Text("本机加密存储", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            } else {
                val today by produceState(LocalDate.now()) {
                    while (true) {
                        val now = ZonedDateTime.now()
                        value = now.toLocalDate()
                        val midnight = value.plusDays(1).atStartOfDay(now.zone)
                        delay(Duration.between(now, midnight).toMillis().coerceAtLeast(1))
                    }
                }
                Text(today.format(DateTimeFormatter.ofPattern("M 月 d 日", Locale.CHINA)),
                    color = Color.White, style = MaterialTheme.typography.titleLarge)
                Text(today.format(DateTimeFormatter.ofPattern("EEEE", Locale.CHINA)),
                    color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private val clock = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun TransactionRow(entry: EntryRow, hidden: Boolean, showDate: Boolean) {
    val colors = MaterialTheme.colorScheme
    val (label, sign) = when (entry.kind) {
        Kind.EXPENSE -> "支出" to "−"
        Kind.INCOME -> "收入" to "+"
        Kind.REFUND -> "退款" to "+"
        Kind.TRANSFER -> "转账" to ""
    }
    val account = if (entry.account == "cash") "现金" else entry.account
    val time = Instant.ofEpochMilli(entry.createdAt).atZone(ZoneId.of(entry.zoneId)).format(clock)
    val currency = if (entry.currency == "CNY") "¥" else entry.currency + " "
    val amount = if (hidden) "••••" else sign + currency + Money(entry.minor, entry.currency).decimal()
    val separate = amount.length > 11 || LocalDensity.current.fontScale > 1.3f
    Column(Modifier.padding(horizontal = Margin).semantics(mergeDescendants = true) {}) {
        Row(Modifier.padding(vertical = if (roomy()) 17.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_wallet), null, tint = colors.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(account + label)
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
