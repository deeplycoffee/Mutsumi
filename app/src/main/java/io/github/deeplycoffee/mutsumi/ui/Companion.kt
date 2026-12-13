package io.github.deeplycoffee.mutsumi.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.Display
import io.github.deeplycoffee.mutsumi.R
import java.time.LocalDateTime
import kotlinx.coroutines.delay

@Composable
internal fun Appearance(model: BookModel, back: () -> Unit) {
    BackHandler(onBack = back)
    val d = model.display
    val update = model::changeDisplay
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SubHeader("设置","主题与陪伴",back)
        val now = java.time.LocalDateTime.now()
        val art = d.artId(now.monthValue,now)
        Cover(art != null,compact = true,imageId = art ?: R.drawable.rain) {
            Text(d.style,Modifier.padding(Margin),color = androidx.compose.ui.graphics.Color.White,
                style = MaterialTheme.typography.headlineMedium)
        }
        Column(Modifier.padding(horizontal = Margin, vertical = 12.dp)) {
            if (d.artwork && d.company > 0) CoverPicker(d,update)
            Text("配色",style = MaterialTheme.typography.titleMedium)
            val shortLabels = LocalDensity.current.fontScale > 1.2f
            Row(Modifier.fillMaxWidth().selectableGroup().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("若葉·日常","雨音","Mortis·舞台").forEach { name ->
                    CompositionLocalProvider(LocalStyle provides name) {
                        val selected = d.style == name
                        val shape = MaterialTheme.shapes.medium
                        Column(Modifier.weight(1f).background(if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,shape)
                            .selectable(selected, role = Role.RadioButton) { update(d.copy(style = name)) }.padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(44.dp,10.dp).background(androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(sceneAccent,sceneInk)),MaterialTheme.shapes.large))
                            Text(if (shortLabels) name.substringAfter('·') else name,
                                Modifier.padding(top = 6.dp),style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("小睦的陪伴",Modifier.weight(1f),style = MaterialTheme.typography.titleLarge)
                if (d.company > 0 && d.chibi) Chibi(when (d.company) {
                    1 -> R.drawable.eyes_watch
                    2 -> R.drawable.eyes_wink
                    else -> R.drawable.eyes_joy
                },Modifier.size(68.dp,38.dp),d.style == "Mortis·舞台" || d.cover == 7)
            }
            Row {
                listOf("关闭","克制","适中","丰富").forEachIndexed { index, label ->
                    TextButton({ update(d.copy(company = index)) },Modifier.weight(1f),
                        contentPadding = PaddingValues(2.dp),colors = ButtonDefaults.textButtonColors(
                            containerColor = if (index == d.company) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface)) { Text(label) }
                }
            }
            Text(listOf("隐藏插画、角色和对白","只在本期流水问候","也出现在历史月份和核对页","增加保存反馈和天气问候")[d.company],
                style = MaterialTheme.typography.bodyMedium)
            if (d.company > 0) {
                Option("小睦插画","总览、设置与快记",d.artwork) { update(d.copy(artwork = it)) }
                Option("Q 版小睦","流水中的探头形象",d.chibi) { update(d.copy(chibi = it)) }
                if (d.chibi) Option("微动效","滚动时静止，跟随系统动画设置",d.motion) { update(d.copy(motion = it)) }
                Option("对白","时段问候与当日收支反馈",d.dialogue) { update(d.copy(dialogue = it)) }
                if (d.company == 3 && d.dialogue && !d.privateMode) {
                    Text("今日天气 · 手动选择，次日失效",style = MaterialTheme.typography.labelMedium)
                    Row {
                        listOf("关闭","晴","阴","雨","雪").forEach { label ->
                            TextButton({
                                update(d.copy(weather = if (label == "关闭") "" else "${java.time.LocalDate.now()}|$label"))
                            }, Modifier.weight(1f),contentPadding = PaddingValues(0.dp)) {
                                Text(if (d.weather == "${java.time.LocalDate.now()}|$label") "✓$label" else label)
                            }
                        }
                    }
                    OutlinedTextField(d.city,{ update(d.copy(city = it.take(16))) },singleLine = true,
                        label = { Text("城市（选填，随备份保存）") })
                }
            }
            Option("触觉反馈","切换页面、打开快记和保存成功",d.touch) { update(d.copy(touch = it)) }
        }
    }
}

internal fun greeting(d: Display, now: LocalDateTime, expense: Long?, remaining: Long?, saved: Boolean): String {
    val mortis = d.style == "Mortis·舞台" || d.cover == 7
    val hello = if (mortis) {
        if (now.hour in 6..17) "今天的开场，交给我吧。" else "嘘，夜场才刚开始。"
    } else when (now.hour) {
        in 5..10 -> "早。今天也慢慢来。"
        in 11..13 -> "中午好。休息一会儿吧。"
        in 14..17 -> "下午好。要听首歌吗？"
        in 18..21 -> "晚上好。今天辛苦啦。"
        else -> "夜深了。早点休息吧。"
    }
    if (d.privateMode) return hello
    if (saved && d.company == 3) return if (mortis) "记好了。漂亮的收尾！" else "嗯，刚才那笔记好了。"
    if (expense != null && expense < 0) return "今天的退款比支出多。"
    if (remaining != null && remaining < 0) return "本期已超预算。一起看看吧。"
    if (remaining == 0L) return "本期预算刚好用完了。"
    if (d.company == 3 && d.weather.startsWith("${now.toLocalDate()}|")) {
        val place = d.city.ifBlank { "今天" }
        when (d.weather.substringAfter('|')) {
            "雨" -> return "$place 有雨。记得带伞。"
            "雪" -> return "$place 下雪了。路上小心。"
            "阴" -> return "$place 阴天。适合听歌。"
            "晴" -> return "$place 天晴了。出去走走吧。"
        }
    }
    if (expense != null && expense > 0 && remaining != null) return "今天有支出，本期还有余量。"
    return hello
}

@Composable
internal fun Chibi(face: Int, modifier: Modifier, beret: Boolean = LocalStyle.current == "Mortis·舞台") {
    Box(modifier) {
        Image(painterResource(R.drawable.peek), null, Modifier.matchParentSize())
        if (beret) Image(painterResource(R.drawable.beret),null,Modifier.matchParentSize())
        Image(painterResource(face), null, Modifier.matchParentSize())
    }
}

@Composable
internal fun HistoryCompanion(model: BookModel, scroll: LazyListState) {
    val d = model.display
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val day = now.toLocalDate()
    var totals by remember(day,model.selection,model.calendar,d.privateMode) { mutableStateOf<Pair<Long,Long?>?>(null) }
    val visible by remember(scroll) { derivedStateOf { scroll.layoutInfo.visibleItemsInfo.any { it.key == "companion" } } }
    if (visible) {
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) { now = LocalDateTime.now(); delay(60_000) }
            }
        }
        if (!d.privateMode) LaunchedEffect(day,model.selection,model.calendar,lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                model.todaySummary(day).collect { totals = it }
            }
        }
    }
    val saved = model.savedAt > 0 && android.os.SystemClock.elapsedRealtime() - model.savedAt < 60_000
    val message = greeting(d,now,totals?.first,totals?.second,saved)
    Row(Modifier.fillMaxWidth().padding(horizontal = Margin, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (d.chibi) {
            val pose = remember { Animatable(0f) }
            var reaction by remember { mutableIntStateOf(0) }
            var played by remember(message,reaction) { mutableStateOf(false) }
            val tilt = when {
                (totals?.second ?: 1) <= 0 -> -6f
                (totals?.first ?: 0) < 0 -> 5f
                now.hour in 5..17 -> 3f
                else -> -3f
            }
            if (visible && d.motion && !played && !scroll.isScrollInProgress && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                LaunchedEffect(message,lifecycle,reaction) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        pose.snapTo(1f)
                        try { pose.animateTo(0f,tween(520)) } finally { played = true }
                    }
                }
            }
            val face = when {
                reaction == 1 -> R.drawable.eyes_wink
                reaction == 2 || saved && !d.privateMode -> R.drawable.eyes_joy
                reaction == 3 || now.hour !in 6..21 -> R.drawable.eyes_sleep
                now.hour < 11 -> R.drawable.eyes_wink
                else -> R.drawable.eyes_watch
            }
            Chibi(face,Modifier.size(86.dp,48.dp).clickable(onClickLabel = "换个表情") {
                reaction = (reaction + 1) % 4
            }.graphicsLayer {
                val amount = if (d.motion && !played && !scroll.isScrollInProgress) pose.value else 0f
                rotationZ = tilt * amount
                translationY = 5.dp.toPx() * amount - 6.dp.toPx() * kotlin.math.sin(amount * Math.PI).toFloat()
            },d.style == "Mortis·舞台" || d.cover == 7)
        }
        if (d.dialogue) Text(message,Modifier.padding(start = 10.dp),style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
