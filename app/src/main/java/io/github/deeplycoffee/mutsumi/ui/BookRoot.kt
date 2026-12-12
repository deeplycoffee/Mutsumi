package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.feature.entry.EntryPanel

@Composable
internal fun BookRoot(model: BookModel) {
    var page by rememberSaveable { mutableStateOf(Page.Home) }
    val pages = rememberSaveableStateHolder()
    // Keep item keys alive across the editor so inserts above the viewport preserve its anchor.
    val home = rememberLazyListState()
    val history = rememberLazyListState()
    val display = model.display
    BookTheme(display.dark) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                if (model.reviewId != null) {
                    BackHandler { model.reviewId = null }
                    key(model.reviewId) { InboxPage(model, true) { model.reviewId = null } }
                } else if (model.editing) {
                    BackHandler { model.edit(false) }
                    EntryPanel(model)
                } else {
                    BackHandler(page != Page.Home) { page = Page.Home }
                    Box(Modifier.weight(1f)) {
                        pages.SaveableStateProvider(page.name) {
                            when (page) {
                                Page.Home -> OverviewPage(model, home)
                                Page.History -> History(model, model.unavailable, display, history, model.choices)
                                Page.Reports -> Reports()
                                Page.Settings -> Settings(model)
                            }
                        }
                    }
                    BookBar(page, { page = it }, { model.edit(true) })
                }
            }
        }
    }
}

@Composable
internal fun BookHeader(title: String, action: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Margin).heightIn(min = if (roomy()) 68.dp else 54.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
        action()
    }
}

@Composable
private fun Reports() {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        BookHeader("统计")
        Column(
            Modifier.fillMaxWidth().padding(Margin),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(48.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                val colors = MaterialTheme.colorScheme
                listOf(colors.primaryContainer, Mist, colors.primary, Amber).forEachIndexed { i, tint ->
                    Box(Modifier.size(12.dp, listOf(24, 40, 56, 32)[i].dp)
                        .background(tint, MaterialTheme.shapes.small))
                }
            }
            Spacer(Modifier.height(Section))
            Text("统计功能开发中", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text("分类占比和收支趋势将在这里显示。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
