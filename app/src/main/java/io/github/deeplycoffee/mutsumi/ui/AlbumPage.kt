package io.github.deeplycoffee.mutsumi.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.Album
import java.time.LocalDateTime
import java.time.YearMonth
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch

@Composable
internal fun AlbumPage(model: BookModel, initial: Int, back: () -> Unit, open: (YearMonth) -> Unit) {
    var year by rememberSaveable { mutableIntStateOf(initial) }
    var attempt by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf(false) }
    val leave = { if (preview) preview = false else back() }
    BackHandler(onBack = leave)
    Column {
        if (preview) SubHeader("年度画册","分享预览",leave)
        else SubHeader("统计","年度画册",back) {
            TextButton({ preview = true }) { Text("分享预览") }
        }
        if (!preview) PeriodBar("$year 年 · ${model.selection.currency}",{ year = (year + it).toInt().coerceIn(2,9996) })
        key(year,attempt,model.calendar) {
            var failed by remember { mutableStateOf(false) }
            val album by remember { model.album(year).catch { failed = true } }.collectAsState(null)
            when {
                failed -> TextButton({ attempt++ }) { Text("读取失败，点此重试") }
                album == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> AlbumLeaves(model,requireNotNull(album),open,preview,leave)
            }
        }
    }
}

@Composable
private fun AlbumLeaves(model: BookModel, album: Album, open: (YearMonth) -> Unit, preview: Boolean, leave: () -> Unit) {
    val pager = rememberPagerState { 13 }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val now = remember { LocalDateTime.now() }
    val calendar = model.calendar
    val currency = model.selection.currency
    val display = model.display
    val ink = sceneInk.toArgb()
    fun sheet(index: Int, hidden: Boolean): AlbumPrint {
        val span = album.months.getOrNull(index-1)?.let { calendar.span(it.month) }
        val start = span?.start ?: calendar.start(album.months.first().month)
        val end = span?.end ?: calendar.span(album.months.last().month).end
        val art = display.artId(if (index == 0) now.monthValue else index, now)
        return album.print(index,art,ink,currency,"$start  —  $end",hidden,display.chibi && display.company > 0 && art != null)
            .copy(title = display.title)
    }
    val page = pager.settledPage
    var hidden by remember(preview) { mutableStateOf(true) }
    if (preview) {
        PrintPreview(sheet(page,hidden),hidden,{ hidden = it }) { leave() }
        return
    }
    val scroll = rememberScrollState()
    fun turn(index: Int) {
        scope.launch {
            scroll.scrollTo(0)
            if (display.motion && kotlin.math.abs(index-page) == 1) pager.animateScrollToPage(index)
            else pager.scrollToPage(index)
        }
    }
    Column(Modifier.verticalScroll(scroll).padding(horizontal = Margin)) {
        HorizontalPager(pager, pageSpacing = 12.dp, beyondViewportPageCount = 1) { index ->
            val print = remember(album,index,display,ink,CharacterPack.active) { sheet(index,false) }
            key(print,CharacterPack.active) {
                val image by produceState<Bitmap?>(null) {
                    value = withContext(Dispatchers.Default) { print.render(context.resources) }
                }
                PrintImage(image,print)
            }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
            TextButton({ turn((page+12)%13) }) { Text("‹ 上页") }
            Text(if (page == 0) "全年  ·  1 / 13" else "$page 月  ·  ${page+1} / 13",Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton({ turn((page+1)%13) }) { Text("下页 ›") }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
            FilledTonalButton({ if (page == 0) turn(calendar.monthOf(now.toLocalDate()).monthValue)
                else open(album.months[page-1].month) }) {
                Text(if (page == 0) "翻到本月" else "查看月报")
            }
            if (page != 0) TextButton({ turn(0) }) { Text("回到全年") }
        }
        HorizontalDivider(Modifier.padding(vertical = 14.dp))
        Text("每月净支出",style = MaterialTheme.typography.titleMedium)
        Text("按账期起始月归档 · ${model.bookName}",style = MaterialTheme.typography.labelMedium)
        album.months.forEachIndexed { i, leaf ->
            Row(Modifier.fillMaxWidth().clickable { turn(i+1) }.heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("${i+1} 月",Modifier.width(66.dp))
                Text(if (leaf.count == 0L) "无数据" else "净支出  " + funds(leaf.totals.expense,false),Modifier.weight(1f))
                Text("›")
            }
        }
        QuietCompanion(model)
    }
}

@Composable
private fun PrintImage(image: Bitmap?, print: AlbumPrint) {
    Box(Modifier.fillMaxWidth().aspectRatio(.75f).background(sceneInk,MaterialTheme.shapes.medium)) {
        if (image != null) Image(image.asImageBitmap(),
            "${print.period}，${print.summary}，${print.currency} 净支出 ${print.expense}，收入 ${print.income}",
            Modifier.fillMaxSize())
    }
}

@Composable
private fun PrintPreview(print: AlbumPrint, hidden: Boolean, toggle: (Boolean) -> Unit, back: () -> Unit) {
    BackHandler(onBack = back)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Bitmap?>(null) }
    val save = rememberLauncherForActivityResult(CreateDocument("image/jpeg")) { uri ->
        val exact = pending
        if (uri == null || exact == null) pending = null
        else scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use {
                        check(exact.compress(Bitmap.CompressFormat.JPEG,93,it))
                    }
                }
                message = "图片已保存"
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                message = "保存失败，请重新选择位置"
            } finally { pending = null }
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Margin)) {
        Option("隐藏金额","仅保存当前页，不含账本名与明细",hidden,toggle)
        key(print) {
            val image by produceState<Bitmap?>(null) {
                value = withContext(Dispatchers.Default) { print.render(context.resources) }
            }
            PrintImage(image,print)
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(back) { Text("返回画册") }
                Button({
                    pending = image
                    save.launch("${print.title}-${print.year}-${print.page}.jpg")
                },enabled = image != null && pending == null) { Text("保存图片") }
            }
        }
        Text(message)
    }
}
