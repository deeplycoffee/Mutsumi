package io.github.deeplycoffee.mutsumi.ui

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.Display
import io.github.deeplycoffee.mutsumi.R
import java.time.LocalDateTime
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Persisted IDs 6 and 7 in the daily theme were fold and legacy Mortis.
internal data class Painting(val key: Int, val name: String, val image: Int)
private val dailyBase = listOf(
    Painting(1,"晨光",R.drawable.dawn), Painting(2,"雨窗",R.drawable.rain),
    Painting(3,"谢幕",R.drawable.dusk), Painting(4,"花火",R.drawable.summer),
    Painting(5,"初雪",R.drawable.winter), Painting(8,"小满",R.drawable.garden),
    Painting(9,"借你一边",R.drawable.earbuds), Painting(10,"调弦",R.drawable.tuning),
    Painting(11,"气泡",R.drawable.soda), Painting(12,"小憩",R.drawable.doze)
)
private val stageBase = listOf(
    Painting(1,"序幕",R.drawable.mortis), Painting(2,"针脚",R.drawable.stitch),
    Painting(3,"返场",R.drawable.encore), Painting(4,"樱桃",R.drawable.cafe),
    Painting(5,"末班车",R.drawable.lasttrain), Painting(6,"休止符",R.drawable.rehearsal),
    Painting(7,"余音",R.drawable.afterglow), Painting(8,"纸鹤",R.drawable.paperbird),
    Painting(9,"回旋",R.drawable.waltz), Painting(10,"未寄",R.drawable.letter),
    Painting(11,"暮窗",R.drawable.sunset)
)
private val dailyArt get() = dailyBase + CharacterPack.active.daily
private val stageArt get() = stageBase + CharacterPack.active.stage
private val Display.collection get() = if (stage) stageArt else dailyArt
private val Display.rotation get() = if (stage) stageRotation else dailyRotation
private val Display.pool get() = collection.filter { it.key.toString() in rotation }.ifEmpty { collection }
internal fun Display.togglePainting(id: Int): Display {
    val chosen = pool.map { it.key.toString() }.toSet()
    val key = id.toString()
    val next = if (key in chosen && chosen.size > 1) chosen - key else chosen + key
    return if (stage) copy(stageRotation = next) else copy(dailyRotation = next)
}
private val Display.choice get() = (if (stage) stageCover else cover).takeIf { id -> collection.any { it.key == id } } ?: 0
internal val Display.folded get() = !randomTheme && (if (stage) stageFolded else cover == 6)

// One stable draw per time slot, including when returning from the background.
private fun slot(now: LocalDateTime): Long {
    val day = now.minusHours(6).toLocalDate().toEpochDay()
    return day * 3 + when (now.hour) { in 6..10 -> 0; in 11..17 -> 1; else -> 2 }
}

// Signed keys are stable across builds, unlike Android resource IDs.
internal fun Display.forThisSlot(key: Int, now: LocalDateTime): Display =
    copy(temporaryKey = key, temporarySlot = if (key == 0) -1L else slot(now)).matchTheme(now)

private fun Display.temporary(now: LocalDateTime): Painting? {
    if (temporaryKey == 0 || temporarySlot != slot(now)) return null
    val theatre = temporaryKey < 0
    if (!randomTheme && theatre != stage) return null
    return (if (theatre) stageArt else dailyArt).find { it.key == kotlin.math.abs(temporaryKey) }
}

private val allArt get() = dailyArt + stageArt
// A complete deck per cycle. Keep the last draw fixed so boundaries never repeat.
private fun draw(now: LocalDateTime, images: List<Painting> = allArt): Painting {
    val n = slot(now)
    val size = images.size.toLong()
    val index = Math.floorMod(n,size).toInt()
    if (size <= 2) return images[index]
    val cycle = Math.floorDiv(n,size)
    val deck = images.shuffled(kotlin.random.Random(cycle))
    if (index < 2 && deck.first() == images.shuffled(kotlin.random.Random(cycle - 1)).last())
        return deck[1-index]
    return deck[index]
}

internal fun Display.matchTheme(now: LocalDateTime): Display {
    if (!randomTheme) return this
    return copy(style = if ((temporary(now) ?: draw(now)) in stageArt) "Mortis·舞台" else "若葉·日常")
}

@Composable
internal fun FollowCover(model: io.github.deeplycoffee.mutsumi.BookModel) {
    val display = model.display
    if ((!display.randomTheme && display.temporaryKey == 0) || display.company == 0) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle,CharacterPack.active,display.temporarySlot,display.randomTheme) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = LocalDateTime.now()
                val d = model.display
                val next = if (d.temporaryKey != 0 && d.temporary(now) == null) d.forThisSlot(0,now) else d.matchTheme(now)
                if (next != d) model.changeDisplay(next)
                kotlinx.coroutines.delay((60L - now.minute) * 60000 - now.second * 1000)
            }
        }
    }
}

// Album prints retain their seasonal assignments, separate from the live cover.
private val seasons = listOf(4,4,0,5,7,1,3,8,6,2,9,4)
internal fun Display.artId(month: Int, now: LocalDateTime): Int? {
    if (!artwork || company == 0 || folded) return null
    if (randomTheme) return draw(now).image
    collection.find { it.key == choice }?.let { return it.image }
    val images = pool
    val index = if (month == now.monthValue) {
        val day = now.minusHours(6).toLocalDate().toEpochDay()
        val size = images.size
        val morning = Math.floorMod(day + 2L,size.toLong()).toInt()
        val night = (morning + 2) % size
        when {
            size <= 2 -> if (now.hour in 6..17) 0 else size - 1
            now.hour in 6..10 -> morning
            now.hour in 11..17 -> images.indices.filter { it != morning && it != night }.random(kotlin.random.Random(day))
            else -> night
        }
    } else if (images.size == collection.size) seasons[month - 1] else (month - 1) % images.size
    return images[index].image
}

internal fun Display.liveCover(month: Int, now: LocalDateTime): Int? {
    if (!artwork || company == 0 || folded) return null
    temporary(now)?.let { return it.image }
    return if (!randomTheme && choice == 0 && month == now.monthValue) draw(now,pool).image
    else artId(month,now)
}

@Composable
internal fun currentArt(display: Display, month: Int): Int? {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(LocalDateTime.now(),lifecycle,display,month,CharacterPack.active) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            do {
                val time = LocalDateTime.now()
                value = time
                if (!display.artwork || display.company == 0 || display.folded || (!display.randomTheme && display.choice != 0)) break
                kotlinx.coroutines.delay((60L - time.minute) * 60_000 - time.second * 1000)
            } while (true)
        }
    }
    return display.liveCover(month,now)
}

@Composable
internal fun CoverPicker(d: Display, save: (Display) -> Unit) {
    fun update(value: Display) = save(value.copy(temporaryKey = 0,temporarySlot = -1L))
    val colors = MaterialTheme.colorScheme
    fun select(id: Int) {
        update(if (d.stage) d.copy(stageCover = id,stageFolded = false) else d.copy(cover = id))
    }
    val rotating = !d.randomTheme && !d.folded && d.choice == 0
    val included = d.pool
    val highlighted = if (d.randomTheme) d.temporary(LocalDateTime.now()) ?: draw(LocalDateTime.now()) else null
    if (d.randomTheme) Text("全画册 · 早午晚随机，点选任一幅固定主题",style = MaterialTheme.typography.labelMedium)
    else Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
        Text("封面",Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
        FilterChip(!d.folded && !rotating,{
            val now = LocalDateTime.now()
            val current = d.liveCover(now.monthValue,now)
            select(d.collection.find { it.image == current }?.key ?: included.first().key)
        },label = { Text("固定") })
        Spacer(Modifier.width(6.dp))
        FilterChip(rotating,{ select(0) },label = { Text("轮播") })
        Spacer(Modifier.width(8.dp))
        FilterChip(d.folded,{
            if (d.folded) select(0)
            else update(if (d.stage) d.copy(stageFolded = true) else d.copy(cover = 6))
        },label = { Text("折叠") })
    }
    if (rotating) {
        val hint = if (included.size == 1) "再选一幅即可轮播" else "已选 ${included.size} 幅    ·    早午晚随机"
        Text(hint,style = MaterialTheme.typography.labelMedium,color = colors.onSurfaceVariant)
    }
    val images = if (d.randomTheme) allArt else d.collection
    Text("共 ${images.size} 幅 · 左右滑动浏览",style = MaterialTheme.typography.labelSmall)
    key(d.randomTheme,d.stage,CharacterPack.active) {
        val focused = images.indexOfFirst { if (d.randomTheme) it == highlighted else it.key == d.choice }
        val scroll = androidx.compose.foundation.lazy.rememberLazyListState(focused.coerceAtLeast(0)/2)
        androidx.compose.foundation.lazy.LazyRow(Modifier.padding(vertical = 8.dp),state = scroll,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items((images.size + 1)/2) { i ->
                Column(Modifier.width(115.dp),verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (art in images.subList(i*2,minOf(i*2+2,images.size))) {
                        val selected = if (d.randomTheme) art == highlighted else if (rotating) art in included else !d.folded && d.choice == art.key
                        val shape = MaterialTheme.shapes.medium
                        Box(Modifier.fillMaxWidth().aspectRatio(1.55f).clip(shape)
                            .selectable(selected,role = if (rotating) Role.Checkbox else Role.RadioButton) {
                                when {
                                    d.randomTheme && art in stageArt -> update(d.copy(randomTheme = false,style = "Mortis·舞台",stageCover = art.key,stageFolded = false))
                                    d.randomTheme -> update(d.copy(randomTheme = false,style = "若葉·日常",cover = art.key))
                                    rotating -> update(d.togglePainting(art.key))
                                    else -> select(art.key)
                                }
                            }
                            .border(2.dp,if (selected && !rotating) colors.primary else Color.Transparent,shape)
                            .padding(4.dp).clip(MaterialTheme.shapes.small).background(sceneInk)) {
                            key(art.image) { Thumbnail(art.image,Modifier.matchParentSize()) }
                            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                                listOf(Color.Transparent,sceneInk.copy(alpha = .6f)))))
                            if (rotating && selected) Text("✓",Modifier.align(Alignment.TopStart).padding(start = 6.dp),
                                color = Color.White,style = MaterialTheme.typography.labelMedium)
                            Text(art.name,Modifier.align(Alignment.BottomStart).padding(5.dp),maxLines = 1,
                                color = Color.White,style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(id: Int, modifier: Modifier) {
    val resources = LocalContext.current.resources
    val small by produceState<Bitmap?>(null,id) {
        value = withContext(Dispatchers.IO) {
            try {
                if (id < 0) CharacterPack.decode(id,4) else BitmapFactory.decodeResource(resources,id,BitmapFactory.Options().apply { inSampleSize = 4 })
            } catch (_: Resources.NotFoundException) { null }
        }
    }
    small?.let { Image(it.asImageBitmap(),null,modifier,contentScale = ContentScale.Crop) }
}

// At most two decoded paintings. A missing optional image leaves the themed ink background.
private val paintings = android.util.LruCache<Int,Bitmap>(2)

internal fun painting(resources: Resources, id: Int?): Bitmap? {
    if (id == null) return null
    if (id < 0) return CharacterPack.decode(id)
    paintings.get(id)?.let { return it }
    return try {
        BitmapFactory.decodeResource(resources,id)?.also { paintings.put(id,it) }
    } catch (_: Resources.NotFoundException) { null }
}

@Composable
internal fun CoverPainting(id: Int, motion: Boolean, modifier: Modifier) {
    val resources = LocalContext.current.resources
    key(id,CharacterPack.active) {
        val image by produceState(paintings.get(id)) {
            if (value == null) value = withContext(Dispatchers.IO) { painting(resources,id) }
        }
        image?.let {
            val alpha = remember { Animatable(if (motion) 0f else 1f) }
            LaunchedEffect(motion) {
                if (motion) alpha.animateTo(1f,tween(180)) else alpha.snapTo(1f)
            }
            Image(it.asImageBitmap(),null,modifier,contentScale = ContentScale.Crop,
                alignment = if (id == R.drawable.sunset) androidx.compose.ui.BiasAlignment(1f,-.48f) else Alignment.CenterEnd,
                alpha = alpha.value)
        }
    }
}

@Composable
internal fun CoverOverride(d: Display, update: (Display) -> Unit, close: () -> Unit) {
    val now = LocalDateTime.now()
    val options = if (d.randomTheme) allArt else d.collection
    val current = d.liveCover(now.monthValue,now)
    fun choose(key: Int) {
        update(d.forThisSlot(key,LocalDateTime.now()))
        close()
    }
    AlertDialog(onDismissRequest = close,title = { Text("临时换封面") },text = {
        Column {
            val end = when (now.hour) { in 6..10 -> "11:00"; in 11..17 -> "18:00"; else -> "06:00" }
            Text("到 $end 恢复原计划，轮播选图不变。",style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
                modifier = Modifier.heightIn(max = 344.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(options.size) { index ->
                    val art = options[index]
                    val selected = art.image == current
                    val shape = MaterialTheme.shapes.medium
                    Box(Modifier.fillMaxWidth().aspectRatio(1.48f).clip(shape).background(sceneInk)
                        .selectable(selected,role = Role.RadioButton) { choose(if (art in stageArt) -art.key else art.key) }) {
                        key(art.image,CharacterPack.active) { Thumbnail(art.image,Modifier.matchParentSize()) }
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent,sceneInk.copy(.8f)))))
                        Text((if (selected) "✓ " else "") + art.name,Modifier.align(Alignment.BottomStart).padding(7.dp),
                            color = Color.White,style = MaterialTheme.typography.labelMedium,maxLines = 1)
                    }
                }
            }
        }
    },dismissButton = {
        if (d.temporary(now) != null) TextButton({ choose(0) }) { Text("恢复原计划") }
    },confirmButton = { TextButton(close) { Text("取消") } })
}
