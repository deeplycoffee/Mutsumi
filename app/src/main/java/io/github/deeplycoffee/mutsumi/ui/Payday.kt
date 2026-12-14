package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.ledger.BillingCalendar
import java.time.LocalDate

@Composable
internal fun PaydayDialog(model: BookModel, close: () -> Unit) {
    var day by rememberSaveable { mutableIntStateOf(model.calendar.payday) }
    val calendar = BillingCalendar(day)
    val colors = MaterialTheme.colorScheme
    AlertDialog(onDismissRequest = close, title = { Text("每月哪天发薪？") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("每月 $day 日起算，选 1 日恢复自然月。")
            Text("历史汇总会重算，交易日期和各月预算金额保留。", color = colors.primary)
            (1..31).chunked(6).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { n ->
                        val selected = n == day
                        Box(Modifier.weight(1f).heightIn(min = 48.dp).clickable { day = n }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(36.dp).background(if (selected) colors.primary else colors.surfaceContainerHigh, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Text("$n",color = if (selected) colors.onPrimary else colors.onSurface)
                            }
                        }
                    }
                    if (row.size < 6) Spacer(Modifier.weight((6-row.size).toFloat()))
                }
            }
            val current = calendar.monthOf(LocalDate.now())
            QuietCompanion(model)
            Text("本期  " + calendar.span(current).label(), color = colors.primary)
            Text("下期  " + calendar.span(current.plusMonths(1)).label())
            if (day > 28) Text("当月没有这一天时，从月末开始。")
            Text("仅调整账期，不会自动记入工资。",Modifier.padding(top = 8.dp))
        }
    }, confirmButton = {
        Button({ model.setPayday(day); close() }) { Text("应用账期") }
    }, dismissButton = { TextButton(close) { Text("取消") } })
}
