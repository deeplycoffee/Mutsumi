package io.github.deeplycoffee.mutsumi.ui

import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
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

internal fun themeLabel(style: String) = when (style) {
    "Mortis·舞台" -> "Mortis"
    "随机" -> "随机"
    "雨音" -> "雨音"
    else -> "日常"
}

@Composable
internal fun Appearance(model: BookModel, back: () -> Unit) {
    BackHandler(onBack = back)
    val d = model.display
    val update = model::changeDisplay
    var temporary by remember { mutableStateOf(false) }
    if (temporary) CoverOverride(d,update) { temporary = false }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SubHeader("设置","主题与陪伴",back)
        val art = currentArt(d,LocalDateTime.now().monthValue)
        Column(Modifier.padding(horizontal = Margin, vertical = 8.dp)) {
            if (art != null) {
                Box(Modifier.fillMaxWidth().aspectRatio(1.78f).clip(MaterialTheme.shapes.extraLarge).background(sceneInk)) {
                    CoverPainting(art,d.motion,Modifier.matchParentSize())
                    ChangeCoverButton(Modifier.align(Alignment.BottomEnd)) { temporary = true }
                }
            }
            Row(Modifier.fillMaxWidth().selectableGroup().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("若葉·日常","雨音","Mortis·舞台","随机").forEach { name ->
                    CompositionLocalProvider(LocalStyle provides name) {
                        val selected = if (d.randomTheme) name == "随机" else d.style == name
                        val shape = MaterialTheme.shapes.medium
                        Column(Modifier.weight(1f).background(if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,shape)
                            .selectable(selected, role = Role.RadioButton) { update(d.copy(randomTheme = name == "随机",style = if (name == "随机") d.style else name).forThisSlot(0,LocalDateTime.now())) }.padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(44.dp,10.dp).background(androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(sceneAccent,sceneInk)),MaterialTheme.shapes.large))
                            Text(themeLabel(name),
                                Modifier.padding(top = 6.dp),style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            if (d.artwork && d.company > 0) CoverPicker(d,update)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (d.stage) "Mortis 的陪伴" else "小睦的陪伴",Modifier.weight(1f),style = MaterialTheme.typography.titleLarge)
                if (d.company > 0 && d.chibi) {
                    var pose by remember(d.stage) { mutableIntStateOf(0) }
                    Chibi(Pose.entries[pose], Modifier.size(82.dp).clickable(onClickLabel = "下一个动作") {
                        pose = (pose + 1) % Pose.entries.size
                    }, d.stage, describe = true)
                }
            }
            BookTabs(listOf("关闭","克制","适中","丰富"), d.company) { update(d.copy(company = it)) }
            Text(listOf("隐藏插画、角色和对白","只在本期流水问候","也在历史月份、核对和大屏快记中出现","总览、统计也会出现，天气对白更丰富")[d.company],
                style = MaterialTheme.typography.bodyMedium)
            if (d.company > 0) {
                Option("主题插画","总览与主题预览",d.artwork) { update(d.copy(artwork = it)) }
                Option(if (d.stage) "Q 版 Mortis" else "Q 版小睦","轻点角色，切换八种动作",d.chibi) { update(d.copy(chibi = it)) }
                if (d.chibi) Option("微动效","滚动时静止，跟随系统动画设置",d.motion) { update(d.copy(motion = it)) }
                Option("对白","时段问候与当日收支反馈",d.dialogue) { update(d.copy(dialogue = it)) }
                PackControls()
                WeatherEntry(d,update)
            }
            Option("触觉反馈","切换页面、打开快记和保存成功",d.touch) { update(d.copy(touch = it)) }
        }
    }
}

internal val LocalReading = staticCompositionLocalOf { ReadingHistory() }

internal enum class Pose(val daily: Int, val stage: Int, val quiet: String, val theatre: String) {
    WATCH(R.drawable.mutsumi_0, R.drawable.mortis_0, "探头", "托腮"),
    CHECK(R.drawable.mutsumi_1, R.drawable.mortis_1, "读书", "拿放大镜"),
    THINK(R.drawable.mutsumi_2, R.drawable.mortis_2, "思考", "轻声示意"),
    HUG(R.drawable.mutsumi_3, R.drawable.mortis_3, "抱黄瓜", "抱人偶"),
    PAUSE(R.drawable.mutsumi_4, R.drawable.mortis_4, "喝茶", "鼓脸"),
    CHEER(R.drawable.mutsumi_5, R.drawable.mortis_5, "点赞", "眨眼"),
    MUSIC(R.drawable.mutsumi_6, R.drawable.mortis_6, "练琴", "举面具"),
    REST(R.drawable.mutsumi_7, R.drawable.mortis_7, "打盹", "小憩");

    fun image(beret: Boolean) = if (beret) stage else daily
}

@Composable
internal fun Chibi(pose: Pose, modifier: Modifier, beret: Boolean = LocalStyle.current == "Mortis·舞台",
                   describe: Boolean = false) {
    val label = if (beret) "墨提斯 · ${pose.theatre}" else "小睦 · ${pose.quiet}"
    val id = pose.image(beret)
    val pack = CharacterPack.active
    key(pack,id) {
        val custom by produceState<android.graphics.Bitmap?>(null) {
            if (id in pack.files) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                CharacterPack.decode(id)
            }
        }
        val sprite = custom
        if (sprite != null) Image(sprite.asImageBitmap(),label.takeIf { describe },modifier)
        else Image(painterResource(id),label.takeIf { describe },modifier)
    }
}

@Composable
internal fun SceneArt(d: Display, modifier: Modifier, action: SceneAction) {
    val id = if (d.stage) action.stage else action.daily
    Image(painterResource(id),action.label,modifier)
}

internal enum class SceneAction(val daily: Int, val stage: Int, val label: String) {
    LISTEN(R.drawable.mutsumi_scene0, R.drawable.mortis_scene0, "准备好了"),
    COUNT(R.drawable.mutsumi_scene1, R.drawable.mortis_scene1, "算账"),
    YAWN(R.drawable.mutsumi_scene2, R.drawable.mortis_scene2, "困了"),
    PEEK(R.drawable.mutsumi_scene3, R.drawable.mortis_scene3, "探头"),
    TREAT(R.drawable.mutsumi_scene4, R.drawable.mortis_scene4, "点心"),
    DREAM(R.drawable.mutsumi_scene5, R.drawable.mortis_scene5, "发呆"),
    SCARF(R.drawable.mutsumi_scarf,R.drawable.mortis_scarf,"裹紧围巾"),
    RAIN(R.drawable.mutsumi_umbrella,R.drawable.mortis_umbrella,"撑伞"),
    AUDIT(R.drawable.mutsumi_audit,R.drawable.mortis_audit,"核对小票"),
    SLEEP(R.drawable.mutsumi_sleep,R.drawable.mortis_sleep,"趴着小憩")
}

@Composable
internal fun HistoryCompanion(model: BookModel, scroll: LazyListState) {
    val d = model.display
    var greeting by remember(d.stage) { mutableStateOf(false) }
    if (d.chibi && !greeting) {
        PeekDivider(Modifier.clickable(onClickLabel = "换个动作") { greeting = true })
        return
    }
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
    CompanionLine(d, Scene.HISTORY, totals?.first, totals?.second, saved, now, scroll, visible)
}

@Composable
internal fun CompanionLine(d: Display, scene: Scene, expense: Long? = null, remaining: Long? = null,
                           saved: Boolean = false, now: LocalDateTime = LocalDateTime.now(),
                           scroll: LazyListState? = null, visible: Boolean = true,
                           periodStart: Boolean = false,
                           summary: (@Composable () -> Unit)? = null) {
    if (d.company == 0 || !d.chibi && !d.dialogue) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val last = LocalReading.current
    val weather = if (d.company == 3 && !d.privateMode) LocalWeather.current?.now else null
    val lines = remember(d,weather,scene,now.toLocalDate(),now.hour,expense,remaining,saved,periodStart) {
        readings(d,now,scene,expense,remaining,saved,weather,periodStart)
    }
    var line by remember(lines,last) { mutableStateOf(last.choose(lines)) }
    LaunchedEffect(visible,line,last) { if (visible) last.shown(line) }
    var taps by remember(scene, d.stage) { mutableIntStateOf(0) }
    var tappedAt by remember { mutableLongStateOf(0L) }
    val message = line.text
    val ledge = summary != null && d.chibi
    val panel = Modifier.padding(horizontal = Margin).then(
        if (ledge) Modifier.padding(top = 6.dp,bottom = 12.dp)
            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(
                MaterialTheme.colorScheme.surfaceContainer,
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .42f)
            )), MaterialTheme.shapes.large).padding(start = 5.dp,end = 12.dp)
        else Modifier
    )
    Row(panel.fillMaxWidth().heightIn(min = 48.dp)
        .clickable(onClickLabel = if (d.dialogue) "换一句" else "换个动作") {
            val time = android.os.SystemClock.uptimeMillis()
            taps = if (time - tappedAt < 900) taps + 1 else 1
            tappedAt = time
            line = if (taps == 3 && d.company >= 2) {
                if (line.action == SceneAction.PEEK) LineReading(if (d.stage) "帽子都要掉了。" else "……听得到。", Pose.MUSIC, action = SceneAction.LISTEN)
                else LineReading(if (d.stage) "抓到你了。" else "……我在。", Pose.WATCH, action = SceneAction.PEEK)
            } else last.choose(lines)
        }.padding(top = 4.dp, bottom = if (ledge) 0.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (d.chibi) {
            val pose = remember { Animatable(0f) }
            var played by remember(line) { mutableStateOf(false) }
            val tilt = if (line.pose.ordinal % 2 == 0) 4f else -4f
            if (visible && d.motion && !played && scroll?.isScrollInProgress != true && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                LaunchedEffect(line,lifecycle) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        pose.snapTo(1f)
                        try { pose.animateTo(0f,tween(520)) } finally { played = true }
                    }
                }
            }
            val special = line.action ?: when {
                line.weather && weather != null -> weatherAction(weather)
                line.pose == Pose.REST && scene == Scene.HISTORY -> SceneAction.SLEEP
                line.pose == Pose.CHECK && (scene == Scene.REVIEW || scene == Scene.REPORT || scene == Scene.HISTORY) -> SceneAction.AUDIT
                else -> null
            }
            val peeking = ledge && (special == SceneAction.PEEK || (taps == 0 && special == null && !line.weather))
            val sprite = if (peeking) Modifier.align(Alignment.Bottom).width(if (roomy()) 116.dp else 96.dp)
                .aspectRatio(1.5f).offset(y = if (d.stage) 0.dp else 3.dp)
                else Modifier.size(when {
                scene == Scene.ENTRY -> 60.dp
                summary != null -> if (roomy()) 110.dp else 98.dp
                special != null -> 98.dp
                else -> 84.dp
            }).graphicsLayer {
                val amount = if (d.motion && !played && scroll?.isScrollInProgress != true) pose.value else 0f
                rotationZ = tilt * amount
                translationY = 5.dp.toPx() * amount - 6.dp.toPx() * kotlin.math.sin(amount * Math.PI).toFloat()
            }
            if (peeking) Image(painterResource(if (d.stage) R.drawable.mortis_ledge else R.drawable.mutsumi_ledge),
                "探头",sprite)
            else if (special != null) SceneArt(d,sprite,special)
            else Chibi(line.pose,sprite,d.stage,describe = true)
        }
        Column(Modifier.padding(start = if (d.chibi) 8.dp else 0.dp)) {
            summary?.invoke()
            if (d.dialogue) Text(message,Modifier.padding(bottom = if (summary == null) 0.dp else 6.dp),
                style = MaterialTheme.typography.bodyMedium,color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ledge && d.dialogue) {
                val ink = MaterialTheme.colorScheme.primary.copy(alpha = .55f)
                Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                    val w = size.width
                    val h = size.height
                    val stem = androidx.compose.ui.graphics.Path().apply {
                        moveTo(0f,h * .55f)
                        cubicTo(.36f*w,.1f*h,.81f*w,1.4f*h,.95f*w,h*.22f)
                    }
                    drawPath(stem,ink,style = androidx.compose.ui.graphics.drawscope.Stroke(.65.dp.toPx()))
                    val leaf = androidx.compose.ui.graphics.Path().apply {
                        moveTo(.93f*w,h*.42f)
                        quadraticTo(.94f*w,0f,.98f*w,0f)
                        quadraticTo(.97f*w,h*.48f,.93f*w,h*.42f)
                    }
                    drawPath(leaf,ink)
                }
            }
        }
    }
}

@Composable
internal fun QuietCompanion(model: BookModel) {
    val d = model.display
    if (d.company != 3 || !d.chibi) return
    val quiet = remember { Pose.entries.filter { it != Pose.CHEER } }
    var pose by remember(d.stage) { mutableStateOf(quiet.random()) }
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp),contentAlignment = Alignment.Center) {
        Chibi(pose,Modifier.size(82.dp).clickable(onClickLabel = "换个动作") {
            pose = quiet.filter { it != pose }.random()
        }, d.stage, describe = true)
    }
}

@Composable
internal fun PeekDivider(modifier: Modifier = Modifier) {
    val stage = LocalStyle.current == "Mortis·舞台"
    Box(modifier.fillMaxWidth().height(76.dp),contentAlignment = Alignment.BottomCenter) {
        HorizontalDivider(Modifier.padding(horizontal = Margin),thickness = .6.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = .44f))
        Image(painterResource(if (stage) R.drawable.mortis_ledge else R.drawable.mutsumi_ledge),
            null,Modifier.width(112.dp).offset(y = if (stage) 2.dp else 7.dp).height(75.dp))
    }
}
