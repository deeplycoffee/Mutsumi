package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.feature.entry.EntryPanel

@Composable
internal fun BookRoot(model: BookModel) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext
    if (model.display.company > 0) LaunchedEffect(app) { CharacterPack.load(app) }
    FollowCover(model)
    var page by rememberSaveable { mutableStateOf(Page.Home) }
    CompositionLocalProvider(LocalWeather provides weatherSession(model.display), LocalSymbol provides model.selection.symbol,
        LocalReading provides remember(model.selection, model.display.privateMode, model.display.stage) { ReadingHistory() }) {
        key(model.selection) { BookPages(model, page) { page = it } }
    }
}

@Composable
private fun BookPages(model: BookModel, page: Page, navigate: (Page) -> Unit) {
    val pages = rememberSaveableStateHolder()
    fun switchTo(target: Page) {
        if (page == target) return
        // A tab change ends its subpage. Quick entry and rotation keep their own saved state.
        pages.removeState(page.name)
        navigate(target)
    }
    val display = model.display
    val view = androidx.compose.ui.platform.LocalView.current
    fun feedback() {
        if (display.touch) view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
    }
    LaunchedEffect(model.savedAt) {
        if (model.savedAt > 0 && android.os.SystemClock.elapsedRealtime() - model.savedAt < 400) feedback()
    }
    BookTheme(display.dark, display.style) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                if (model.reviewId != null) {
                    BackHandler { model.reviewId = null }
                    key(model.reviewId) { InboxPage(model, true, page.title) { model.reviewId = null } }
                } else if (model.editing) {
                    BackHandler { model.edit(false) }
                    EntryPanel(model)
                } else {
                    BackHandler(page != Page.Home) { switchTo(Page.Home) }
                    Box(Modifier.weight(1f)) {
                        pages.SaveableStateProvider(page.name) {
                            when (page) {
                                Page.Home -> OverviewPage(model, rememberLazyListState())
                                Page.History -> History(model, model.unavailable, display, rememberLazyListState(), model.choices)
                                Page.Reports -> Reports(model)
                                Page.Settings -> Settings(model)
                            }
                        }
                    }
                    BookBar(page, { if (it != page) feedback(); switchTo(it) }, { feedback(); model.edit(true) })
                }
            }
        }
    }
}

@Composable
internal fun BookHeader(title: String, subtitle: String? = null, action: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Margin).heightIn(min = if (roomy()) 68.dp else 54.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        action()
    }
}

@Composable
internal fun SubHeader(parent: String, title: String, back: () -> Unit, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") }
        Column(Modifier.weight(1f).clickable(onClick = back).padding(vertical = 6.dp)) {
            Text("$parent  ›", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleLarge)
        }
        action()
    }
}

@Composable
internal fun BookTabs(labels: List<String>, selected: Int, modifier: Modifier = Modifier, choose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.selectableGroup().padding(horizontal = 2.dp)
        .background(colors.surfaceContainer,MaterialTheme.shapes.extraLarge).padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Box(Modifier.weight(maxOf(2, label.length).toFloat()).heightIn(min = 48.dp).clip(CircleShape)
                .selectable(active, role = Role.Tab) { choose(index) }, contentAlignment = Alignment.Center) {
                Text(label, Modifier.fillMaxWidth().background(
                    if (active) colors.primary else androidx.compose.ui.graphics.Color.Transparent, CircleShape).padding(vertical = 8.dp),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                    color = if (active) colors.onPrimary else colors.onSurfaceVariant)
            }
        }
    }
}
