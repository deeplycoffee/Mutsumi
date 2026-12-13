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
                                Page.Reports -> Reports(model)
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
