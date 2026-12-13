package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import io.github.deeplycoffee.mutsumi.BookModel

@Composable
internal fun Settings(model: BookModel) {
    val display = model.display
    val update = model::changeDisplay
    var automation by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (automation) {
        Automation(model) { automation = false }
        return
    }
    var manage by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (manage) {
        Catalog(model) { manage = false }
        return
    }
    var inbox by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Boolean?>(null) }
    inbox?.let { pending ->
        androidx.activity.compose.BackHandler { inbox = null }
        InboxPage(model, pending, "设置") { inbox = null }
        return
    }
    var payday by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (payday) PaydayDialog(model) { payday = false }
    var picking by remember { mutableStateOf(false) }
    if (picking) BookPicker(model) { picking = false }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.verticalScroll(rememberScrollState())) {
        BookHeader("设置") { TextButton({ automation = true }) { Text("权限管理") } }
        if (display.artwork) {
            Cover(true, compact = true) {
                Column(Modifier.padding(Margin)) {
                    Text("小睦账本", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.size(42.dp, 2.dp).background(Amber))
                    Spacer(Modifier.height(Section))
                    Text("本机加密存储", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else BookHeader("小睦账本") { Text("本机加密存储", style = MaterialTheme.typography.labelMedium) }
        Column(Modifier.padding(Margin)) {
            MenuLine("自动记账", "权限与来源",
                io.github.deeplycoffee.mutsumi.R.drawable.ic_capture) { automation = true }
            HorizontalDivider()
            MenuLine("账户与分类", "管理", io.github.deeplycoffee.mutsumi.R.drawable.ic_wallet) { manage = true }
            if (model.selection.personalCny) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton({ inbox = true }, Modifier.weight(1f)) { Text("待确认") }
                    OutlinedButton({ inbox = false }, Modifier.weight(1f)) { Text("识别记录") }
                }
                BillImport(model)
            } else {
                TextButton({ model.selectBook(io.github.deeplycoffee.mutsumi.data.BookScope()) }) {
                    Text("返回个人 CNY 查看待确认与文件对账")
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Option("隐私模式", "隐藏金额并限制截屏", display.privateMode) { update(display.copy(privateMode = it)) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            if (!display.privateMode) MenuLine("账本与币种", model.selection.currency,
                io.github.deeplycoffee.mutsumi.R.drawable.ic_ledgers) { picking = true }
            MenuLine("发薪日与账期", "每月 ${model.calendar.payday} 日", io.github.deeplycoffee.mutsumi.R.drawable.ic_payday) { payday = true }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("外观", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().selectableGroup().clip(CircleShape).background(colors.primaryContainer)) {
                listOf(null to "系统", false to "浅色", true to "深色").forEach { (dark, label) ->
                    val active = display.dark == dark
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp)
                            .background(if (active) colors.primary else colors.primaryContainer, CircleShape)
                            .selectable(active, role = Role.RadioButton) { update(display.copy(dark = dark)) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = if (active) colors.onPrimary else colors.onPrimaryContainer)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Option("小睦插画", "总览与设置的雨窗封面", display.artwork) { update(display.copy(artwork = it)) }

        }
    }
}

@Composable
internal fun Option(title: String, hint: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(hint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onCheckedChange = null)
    }
}
