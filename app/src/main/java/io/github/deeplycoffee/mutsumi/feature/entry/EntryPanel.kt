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
    var more by remember { mutableStateOf(false) }
    if (!hidden && month == null && (more || model.shared != null)) {
        key(model.shared) { EntryTools(model) { model.shared = null; more = false } }
    }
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
            if (!hidden && month == null) TextButton({ more = true }, enabled = !model.saving) { Text("更多补记") }
            if (model.existingBudget != null) {
                TextButton(onClick = { confirming = true }, enabled = !model.saving) { Text("移除预算") }
            }
            IconButton(onClick = { model.edit(false) }, enabled = !model.saving) {
                Icon(Icons.Outlined.Close, if (month == null) "取消记账" else "取消设置")
            }
        }
        if (month == null) Modes(model)
        if (roomy()) Spacer(Modifier.weight(0.3f))
        Column(
            Modifier.padding(horizontal = Margin).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (month != null) Text("$month  ·  个人账本", color = colors.onPrimaryContainer, modifier = Modifier
                .background(colors.primaryContainer, MaterialTheme.shapes.large)
                .padding(horizontal = Margin, vertical = 6.dp))
            Text(
                when {
                    hidden -> "••••"
                    amount.isEmpty() -> "¥ 0.00"
                    else -> "¥ $amount"
                },
                Modifier.padding(vertical = if (roomy()) 12.dp else 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = AmountStyle.copy(fontSize = if (amount.length > 9) 22.sp else if (roomy()) 46.sp else 40.sp),
                color = colors.primary
            )
            val previous = model.existingBudget
            val hint = when {
                month == null -> "人民币  ·  本机账本"
                previous != null -> "原预算 ${yuan(previous, hidden)}  ·  输入新预算"
                else -> "仅适用于所选月份，单位为元"
            }
            if (month != null || error != null) Text(error ?: hint, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = if (error == null) colors.onSurfaceVariant else colors.error,
                style = MaterialTheme.typography.bodyMedium)
        }
        if (!hidden && month == null && model.draft.note.isNotBlank()) Text(model.draft.note, Modifier.padding(horizontal = Margin), maxLines = 2)
        if (month == null) QuickFields(model) else Spacer(Modifier.height(Section))
        Spacer(Modifier.weight(1f))
        AmountPad(!model.saving, model::press)
        Button(
            onClick = { model.save() },
            enabled = !model.saving && model.rows != null && !model.unavailable,
            modifier = Modifier.padding(horizontal = Margin, vertical = if (roomy()) 12.dp else 6.dp).fillMaxWidth().heightIn(min = if (roomy()) 60.dp else 52.dp)
        ) { Text(if (model.saving) "保存中…" else if (month == null) "保存${modes[model.draft.kind]}" else "保存预算", style = MaterialTheme.typography.bodyLarge) }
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
                        modifier = Modifier.weight(1f).heightIn(min = if (roomy()) 68.dp else 48.dp).semantics {
                            if (key == '⌫') contentDescription = "退格"
                            if (key == '.') contentDescription = "小数点"
                            if (key.isDigit()) contentDescription = "数字 $key"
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
