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
import io.github.deeplycoffee.mutsumi.Display

@Composable
internal fun Settings(display: Display, update: (Display) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.verticalScroll(rememberScrollState())) {
        BookHeader("设置")
        Cover(display.artwork, compact = true)
        Column(Modifier.padding(Margin)) {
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
            HorizontalDivider()
            Option("隐私模式", "隐藏金额并限制截屏", display.privateMode) { update(display.copy(privateMode = it)) }
        }
    }
}

@Composable
private fun Option(title: String, hint: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change)
            .padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(hint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onCheckedChange = null)
    }
}
