package io.github.deeplycoffee.mutsumi.feature.entry

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.sp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.ui.*

@Composable
internal fun EntryPanel(model: BookModel) {
    val colors = MaterialTheme.colorScheme
    val amount = model.amount
    val hidden = model.display.privateMode
    val error = model.error
    val month = model.budgetMonth
    var confirming by remember { mutableStateOf(false) }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("移除 $month 的预算？") },
            text = { Text("保留所有流水，改为显示当月结余。") },
            confirmButton = { TextButton(onClick = { confirming = false; model.save(remove = true) }) { Text("移除") } },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("取消") } }
        )
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BookHeader(if (month == null) "记一笔" else "月预算") {
            if (model.existingBudget != null) {
                TextButton(onClick = { confirming = true }, enabled = !model.saving) { Text("移除预算") }
            }
            IconButton(onClick = { model.edit(false) }, enabled = !model.saving) {
                Icon(Icons.Outlined.Close, if (month == null) "取消记账" else "取消设置")
            }
        }
        if (roomy()) Spacer(Modifier.weight(0.5f))
        Column(
            Modifier.padding(horizontal = Margin).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(if (month == null) "现金支出" else "$month  ·  个人账本", color = colors.onPrimaryContainer, modifier = Modifier
                .background(colors.primaryContainer, MaterialTheme.shapes.large)
                .padding(horizontal = Margin, vertical = 6.dp))
            Text(
                when {
                    hidden -> "••••"
                    amount.isEmpty() -> "¥ 0.00"
                    else -> "¥ $amount"
                },
                Modifier.padding(vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = AmountStyle.copy(fontSize = if (amount.length > 9) 22.sp else if (roomy()) 46.sp else 40.sp),
                color = colors.primary
            )
            val previous = model.existingBudget
            val hint = when {
                month == null -> "人民币  ·  本机账本"
                previous != null -> "原预算 ${yuan(previous, hidden)}  ·  输入新预算"
                else -> "仅适用于所选月份，单位为元"
            }
            Text(error ?: hint, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = if (error == null) colors.onSurfaceVariant else colors.error,
                style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(Section))
        Spacer(Modifier.weight(1f))
        AmountPad(!model.saving, model::press)
        Button(
            onClick = { model.save() },
            enabled = !model.saving && model.rows != null && !model.unavailable,
            modifier = Modifier.padding(horizontal = Margin, vertical = 12.dp).fillMaxWidth().heightIn(min = if (roomy()) 60.dp else 52.dp)
        ) { Text(if (model.saving) "保存中…" else if (month == null) "保存支出" else "保存预算", style = MaterialTheme.typography.bodyLarge) }
        if (model.unavailable) Text("账本暂时无法打开，请解锁设备后重试。", Modifier.padding(Margin))
    }
}

@Composable
private fun AmountPad(enabled: Boolean, press: (String) -> Unit) {
    Column(Modifier.padding(horizontal = Margin), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (line in listOf("123", "456", "789", ".0⌫")) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (key in line) {
                    Surface(
                        onClick = { press(key.toString()) }, enabled = enabled,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f).heightIn(min = if (roomy()) 68.dp else 54.dp).semantics {
                            if (key == '⌫') contentDescription = "退格"
                            if (key == '.') contentDescription = "小数点"
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(key.toString(), style = AmountStyle.copy(fontSize = if (roomy()) 28.sp else 24.sp))
                        }
                    }
                }
            }
        }
    }
}
