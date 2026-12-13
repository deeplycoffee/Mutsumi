package io.github.deeplycoffee.mutsumi.feature.entry

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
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
    var more by remember { mutableStateOf(false) }
    if (!hidden && (more || model.shared != null)) {
        key(model.shared) { EntryTools(model) { model.shared = null; more = false } }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BookHeader("记一笔") {
            if (!hidden) TextButton({ more = true }, enabled = !model.saving) { Text("更多补记") }
            IconButton(onClick = { model.edit(false) }, enabled = !model.saving) {
                Icon(Icons.Outlined.Close, "取消记账")
            }
        }
        if (!roomy() && !model.selection.personalCny && !hidden) Text("${model.bookName} · ${model.selection.currency}", Modifier.padding(horizontal = Margin))
        Modes(model)
        if (roomy()) Spacer(Modifier.height(14.dp))
        Column(
            Modifier.padding(horizontal = Margin).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                when {
                    hidden -> "••••"
                    amount.isEmpty() -> "${model.selection.symbol} 0.00"
                    else -> "${model.selection.symbol} $amount"
                },
                Modifier.padding(vertical = if (roomy()) 12.dp else 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = AmountStyle.copy(fontSize = if (amount.length > 9) 22.sp else if (roomy()) 46.sp else 40.sp),
                color = colors.primary
            )
            if (error != null) Text(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.error,
                style = MaterialTheme.typography.bodyMedium)
        }
        if (!hidden && model.draft.note.isNotBlank()) Text(model.draft.note, Modifier.padding(horizontal = Margin), maxLines = 2)
        QuickFields(model)
        if (roomy() && model.display.company >= 2 && model.display.chibi && !hidden) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp),contentAlignment = Alignment.Center) {
                Chibi(if (amount.isBlank()) Pose.WATCH else Pose.THINK,Modifier.size(90.dp,50.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        if (roomy() && !hidden) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Margin,vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(model.bookName + "  ·  " + model.selection.currency,Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,color = colors.onSurfaceVariant)
                HorizontalDivider(Modifier.weight(1.6f))
            }
        }
        AmountPad(!model.saving, model::press, model::clearAmount)
        Button(
            onClick = { model.save() },
            enabled = !model.saving && model.ready && !model.unavailable,
            modifier = Modifier.padding(horizontal = Margin, vertical = if (roomy()) 12.dp else 6.dp).fillMaxWidth().heightIn(min = if (roomy()) 60.dp else 52.dp)
        ) { Text(if (model.saving) "保存中…" else "保存${modes[model.draft.kind]}", style = MaterialTheme.typography.bodyLarge) }
        if (model.unavailable) Text("账本暂时无法打开，请解锁设备后重试。", Modifier.padding(Margin))
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun AmountPad(enabled: Boolean, press: (String) -> Unit, clear: () -> Unit) {
    Column(Modifier.padding(horizontal = Margin), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (line in listOf("123", "456", "789", ".0⌫")) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (key in line) {
                    Surface(
                        color = if (key == '⌫') MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                            .combinedClickable(enabled = enabled,
                                onLongClickLabel = if (key == '⌫') "清空金额" else null,
                                onLongClick = if (key == '⌫') clear else null,
                                onClick = { press(key.toString()) })
                            .heightIn(min = if (roomy()) 68.dp else 48.dp).semantics {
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
