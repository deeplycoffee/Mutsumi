package io.github.deeplycoffee.mutsumi.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.*
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Composable
internal fun InstantDeck(model: BookModel, row: Candidate?, modifier: Modifier = Modifier, compare: Boolean = false,
                        advance: ((Candidate?) -> Unit)? = null) {
    if (model.display.privateMode) return
    var previous by remember { mutableStateOf<Candidate?>(null) }
    var suggested by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<Candidate?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var nextTap by remember { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val account = row?.quickAccount(model.choices)
    if (account == null && previous == null && message.isEmpty() && detail == null) return
    Column(modifier) {
        if (row != null && account != null) key(row, model.choices) {
            val matches by remember { model.matches(row, requireNotNull(row.minor))
                .catch { message = "比对失败，请手动核对" } }.collectAsState(null)
            if (compare && !matches.isNullOrEmpty()) {
                Comparison(model, row, matches.orEmpty(), { detail = row }) { message = it }
            } else {
                val picks by remember { model.shortcuts(row).catch { message = "请手动选择分类" } }.collectAsState(null)
                val ready = matches?.isEmpty() == true && !picks.isNullOrEmpty()
                val hint = when {
                    matches == null || picks == null -> "正在比对流水…"
                    matches!!.isNotEmpty() || picks!!.isEmpty() -> "需核对相同金额或分类"
                    else -> "点分类入账"
                }
                Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(6.dp).background(Amber, MaterialTheme.shapes.small))
                            Spacer(Modifier.width(8.dp))
                            Text(row.source.title + " · " + stamp(row.time, row.zone), Modifier.weight(1f),
                                style = MaterialTheme.typography.labelMedium)
                            TextButton({ detail = row }, enabled = !busy) { Text(if (ready) "修改 ›" else "核对 ›") }
                        }
                        Text(yuan(requireNotNull(row.minor), false), style = AmountStyle.copy(
                            fontSize = if (row.minor >= 100000000) 23.sp else 34.sp))
                        if (row.merchant != null) Text(row.merchant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("从${account.name}支出 · $hint", style = MaterialTheme.typography.bodyMedium)
                        if (ready && compare && row.merchant == null) {
                            val shops by remember { model.recentShops.catch { emit(emptyList()) } }.collectAsState(emptyList())
                            if (shops.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("最近", style = MaterialTheme.typography.labelMedium)
                                shops.forEach { shop ->
                                    SuggestionChip({ suggested = shop; detail = row }, { Text(shop) }, enabled = !busy)
                                }
                            }
                        }
                        if (ready) Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            picks.orEmpty().forEachIndexed { index, pick ->
                                val accent = index == 0 && pick.reason != null
                                Surface(onClick = {
                                    if (busy || SystemClock.uptimeMillis() < nextTap) return@Surface
                                    busy = true
                                    scope.launch {
                                        val result = runCatching { model.quickPost(row, pick.choice.id) }.getOrNull()
                                        message = if (result == null) "记录已变化，请重新核对" else ""
                                        if (result != null) previous = result
                                        nextTap = SystemClock.uptimeMillis() + 420
                                        busy = false
                                    }
                                }, enabled = !busy, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.large,
                                    color = if (accent) colors.primary else colors.surfaceContainerLowest) {
                                    Column(Modifier.heightIn(min = 64.dp).padding(6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                        if (accent) Text(requireNotNull(pick.reason), style = MaterialTheme.typography.labelSmall)
                                        else Icon(painterResource(categoryIcon(pick.choice.id)), null, Modifier.size(19.dp))
                                        Text(pick.choice.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (message.isNotEmpty()) Text(message, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
        previous?.let { posted ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val name = model.choices.find { it.id == posted.category }?.name.orEmpty()
                Text("已记 $name · " + yuan(requireNotNull(posted.minor), false),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton({
                    busy = true
                    scope.launch {
                        val ok = runCatching { model.undo(posted) }.getOrDefault(false)
                        previous = null
                        message = if (ok) "" else "记录已变更，请到识别记录核对"
                        busy = false
                    }
                }, enabled = !busy) { Text("撤回") }
            }
        }
    }
    detail?.let { item ->
        val next = advance?.let { proceed ->
            { paired: Candidate? ->
                suggested = null
                detail = null
                proceed(paired)
            }
        }
        Review(model, item, initialShop = suggested, next = next) {
            suggested = null
            detail = null
            message = it.orEmpty()
        }
    }
}
