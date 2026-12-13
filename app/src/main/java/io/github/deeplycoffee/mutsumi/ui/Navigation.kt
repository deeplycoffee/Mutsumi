package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.R

internal enum class Page(val title: String, val icon: ImageVector?) {
    Home("总览", Icons.Outlined.Home),
    History("流水", Icons.AutoMirrored.Outlined.List),
    Reports("统计", null),
    Settings("设置", Icons.Outlined.Settings)
}

@Composable
internal fun BookBar(current: Page, select: (Page) -> Unit, add: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    HorizontalDivider(thickness = 0.5.dp)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).selectableGroup(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Page.entries.forEach { page ->
            if (page == Page.Reports) {
                IconButton(
                    onClick = add,
                    modifier = Modifier.size(if (roomy()) 60.dp else 52.dp).clip(CircleShape).background(
                        Brush.linearGradient(listOf(sceneAccent, sceneInk))
                    )
                ) {
                    Icon(Icons.Outlined.Add, "记一笔", Modifier.size(30.dp), tint = Color.White)
                }
            }
            val active = current == page
            val tint = if (active) colors.primary else colors.onSurfaceVariant
            Column(
                Modifier.weight(1f).heightIn(min = if (roomy()) 64.dp else 54.dp)
                    .selectable(active, role = Role.Tab) { select(page) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier.clip(CircleShape).background(if (active) colors.primaryContainer else colors.surface)
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    if (page.icon != null) Icon(page.icon, null, tint = tint)
                    else Icon(painterResource(R.drawable.ic_chart), null, tint = tint)
                }
                Text(page.title, style = MaterialTheme.typography.labelMedium, color = tint)
            }
        }
    }
}
