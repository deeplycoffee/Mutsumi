package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.Choice
import io.github.deeplycoffee.mutsumi.data.Group
import kotlinx.coroutines.launch

@Composable
internal fun ExpensePicker(model: BookModel, current: String?, income: Boolean = false, choose: (String?) -> Unit) {
    val group = if (income) Group.INCOME else Group.EXPENSE
    val options = model.choices.filter { !it.archived && it.type == group }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            HistoryPicker("分类", options.find { it.id == current }?.name ?: "未分类",
                listOf("未分类" to null) + options.map { it.name to it.id }, choose)
        }
        AddCategory(model,group,choose)
    }
}

@Composable
internal fun AddCategory(model: BookModel, fixed: Group?, choose: (String) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    TextButton({ adding = true }) { Text("＋ 新增分类") }
    if (adding) {
        var group by remember(fixed) { mutableStateOf(fixed ?: Group.EXPENSE) }
        var name by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        AlertDialog(onDismissRequest = { if (!busy) adding = false }, title = { Text("新增" + group.label) },
            text = {
                Column {
                    if (fixed == null) HistoryPicker("类型",group.label,
                        listOf(Group.EXPENSE,Group.INCOME).map { it.label to it.name }) {
                        group = Group.valueOf(requireNotNull(it))
                    }
                    OutlinedTextField(name, { name = it.take(16); failed = false }, singleLine = true,
                    label = { Text("分类名称") }, isError = failed,
                    supportingText = { Text(if (failed) "未保存，请检查是否重名" else "保存在本机，取消当前操作仍保留") })
                }
            }, confirmButton = {
                Button({
                    busy = true
                    val item = Choice(java.util.UUID.randomUUID().toString(), group, name.trim())
                    scope.launch {
                        failed = !model.storeChoice(item)
                        if (!failed) { choose(item.id); adding = false }
                        busy = false
                    }
                }, enabled = !busy && name.isNotBlank()) { Text("保存并选用") }
            }, dismissButton = { TextButton({ adding = false }, enabled = !busy) { Text("取消") } })
    }
}
