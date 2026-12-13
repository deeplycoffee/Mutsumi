package io.github.deeplycoffee.mutsumi.ui

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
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

private val covers = listOf("自动轮换","晨光","雨窗","谢幕","花火","初雪","折叠")
internal val Display.folded get() = if (stage) stageFolded else cover == 6

// A five-day cycle keeps the picture stable across navigation and app restarts.
private val daylight = listOf(1,2,4,5,3)
private val evening = listOf(3,4,5,2,1)

internal fun Display.artId(month: Int, now: LocalDateTime): Int? {
    if (!artwork || company == 0 || folded) return null
    if (stage) return R.drawable.mortis
    val scene = when {
        cover in 1..5 -> cover
        month == now.monthValue -> {
            val cycle = if (now.hour in 6..17) daylight else evening
            cycle[Math.floorMod(now.toLocalDate().toEpochDay(),cycle.size.toLong()).toInt()]
        }
        month in 3..5 -> 1
        month == 6 -> 2
        month in 7..8 -> 4
        month in 9..11 -> 3
        else -> 5
    }
    return when (scene) {
        1 -> R.drawable.dawn
        3 -> R.drawable.dusk
        4 -> R.drawable.summer
        5 -> R.drawable.winter
        else -> R.drawable.rain
    }
}

@Composable
internal fun currentArt(display: Display, month: Int): Int? {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(LocalDateTime.now(),lifecycle,display,month) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            do {
                val time = LocalDateTime.now()
                value = time
                if (!display.artwork || display.company == 0 || display.stage || display.cover != 0) break
                kotlinx.coroutines.delay((60L - time.minute) * 60_000 - time.second * 1000)
            } while (true)
        }
    }
    return display.artId(month,now)
}

@Composable
internal fun CoverPicker(d: Display, update: (Display) -> Unit) {
    val resources = LocalContext.current.resources
    val now = remember { LocalDateTime.now() }
    if (d.stage) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp),verticalAlignment = Alignment.CenterVertically) {
            Text("墨提斯封面",Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
            Switch(!d.stageFolded,{ update(d.copy(stageFolded = !it)) })
        }
        return
    }
    val strip = rememberLazyListState(d.cover.coerceIn(covers.indices))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("月度封面",Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
        Text("左右滑动选画",style = MaterialTheme.typography.labelMedium,color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    LazyRow(Modifier.padding(vertical = 12.dp),state = strip,horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(covers.size) { index ->
            val active = d.cover == index
            val choice = d.copy(cover = index)
            val id = choice.artId(now.monthValue,now)
            val small by produceState<Bitmap?>(null,id) {
                value = if (id == null) null else withContext(Dispatchers.IO) {
                    try {
                        BitmapFactory.decodeResource(resources,id,BitmapFactory.Options().apply { inSampleSize = 4 })
                    } catch (_: Resources.NotFoundException) { null }
                }
            }
            val colors = MaterialTheme.colorScheme
            val shape = MaterialTheme.shapes.medium
            Column(Modifier.width(94.dp).clip(shape).selectable(active) { update(choice) },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(64.dp).border(if (active) 2.dp else 1.dp,
                    if (active) colors.primary else colors.outlineVariant,shape)
                    .padding(4.dp).clip(MaterialTheme.shapes.small).background(sceneInk),contentAlignment = Alignment.Center) {
                    small?.let { Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale = ContentScale.Crop) }
                    if (id == null) Text("—",color = androidx.compose.ui.graphics.Color.White)
                }
                Text(covers[index],Modifier.padding(top = 5.dp),style = MaterialTheme.typography.labelMedium,
                    color = if (active) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}

// At most two decoded paintings. A missing optional image leaves the themed ink background.
private val paintings = android.util.LruCache<Int,Bitmap>(2)

internal fun painting(resources: Resources, id: Int?): Bitmap? {
    if (id == null) return null
    paintings.get(id)?.let { return it }
    return try {
        BitmapFactory.decodeResource(resources,id)?.also { paintings.put(id,it) }
    } catch (_: Resources.NotFoundException) { null }
}

@Composable
internal fun CoverPainting(id: Int, motion: Boolean, modifier: Modifier) {
    val resources = LocalContext.current.resources
    key(id) {
        val image by produceState(paintings.get(id)) {
            if (value == null) value = withContext(Dispatchers.IO) { painting(resources,id) }
        }
        image?.let {
            val alpha = remember { Animatable(if (motion) 0f else 1f) }
            LaunchedEffect(motion) {
                if (motion) alpha.animateTo(1f,tween(180)) else alpha.snapTo(1f)
            }
            Image(it.asImageBitmap(),null,modifier,contentScale = ContentScale.Crop,
                alignment = androidx.compose.ui.Alignment.CenterEnd,alpha = alpha.value)
        }
    }
}
