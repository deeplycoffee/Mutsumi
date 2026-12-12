package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.Choice
import io.github.deeplycoffee.mutsumi.data.Group
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.catch

@Composable
internal fun Catalog(model: BookModel, back: () -> Unit) {
    BackHandler(onBack = back)
    var type by rememberSaveable { mutableStateOf(Group.ACCOUNT) }
    var editing by remember { mutableStateOf<Choice?>(null) }
    val items = model.choices.filter { it.type == type }
    var balanceError by remember { mutableStateOf(false) }
    val stream = remember(model) { model.balances.catch { balanceError = true } }
    val balances by stream.collectAsState(initial = null)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回设置") }
            Text("账户与分类", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { editing = Choice(UUID.randomUUID().toString(), type, "") }) { Text("新增") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
            Group.entries.forEach {
                FilterChip(type == it, { type = it }, { Text(it.label) }, Modifier.padding(horizontal = 3.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer))
            }
        }
        if (type.account) {
            Text(if (balanceError) "余额读取失败，请返回后重试" else "余额按已记录的人民币流水估算", Modifier.padding(Margin),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn {
            items(items, key = { it.id }) { item ->
                Row(Modifier.fillMaxWidth().clickable { editing = item }.padding(Margin),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name + if (item.archived) " · 已归档" else "", Modifier.weight(1f))
                    if (type.account) {
                        val amount = balances?.let { data ->
                            yuan(data.find { it.account == item.id }?.minor ?: 0L, model.display.privateMode)
                        }
                        MoneyText(amount ?: "—", false, Modifier.widthIn(max = 192.dp))
                    }
                    Text("  ›")
                }
                HorizontalDivider()
            }
        }
    }
    editing?.let { item ->
        var name by remember { mutableStateOf(item.name) }
        var failed by remember { mutableStateOf(false) }
        var saving by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        fun store(next: Choice) {
            if (saving) return
            saving = true
            scope.launch {
                if (model.storeChoice(next)) editing = null else failed = true
                saving = false
            }
        }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (item.name.isBlank()) "新增${type.label}" else "编辑${type.label}") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it.take(16) }, singleLine = true, label = { Text("名称") })
                    if (failed) Text("名称重复或保存失败，请检查后重试", color = MaterialTheme.colorScheme.error)
                    if (item.name.isNotEmpty() && item.id != "cash") {
                        TextButton(onClick = { store(item.copy(archived = !item.archived)) }) {
                            Text(if (item.archived) "恢复使用" else "归档并保留历史")
                        }
                    }
                }
            },
            confirmButton = { TextButton(enabled = name.isNotBlank() && !saving,
                onClick = { store(item.copy(name = name.trim())) }) { Text("保存") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("取消") } }
        )
    }
}
