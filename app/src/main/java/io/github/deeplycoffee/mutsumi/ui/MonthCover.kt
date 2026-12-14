package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.deeplycoffee.mutsumi.Display
import io.github.deeplycoffee.mutsumi.R
import io.github.deeplycoffee.mutsumi.ledger.MonthlyTotals
import java.time.YearMonth

@Composable
internal fun MonthCover(
    model: io.github.deeplycoffee.mutsumi.BookModel,
    month: YearMonth, current: YearMonth, totals: MonthlyTotals?, display: Display, range: String?,
    bookName: String, currency: String, choose: () -> Unit,
    change: (YearMonth) -> Unit, privacy: () -> Unit, open: (Detail) -> Unit
) {
    var choosing by remember { mutableStateOf(false) }
    if (choosing) CoverOverride(display,model::changeDisplay) { choosing = false }
    val hidden = display.privateMode || display.maskHome
    val expense = totals?.let { funds(it.expense, hidden) } ?: "—"
    fun shift(delta: Long) {
        val target = month.plusMonths(delta)
        if (target.year in 1..9998) change(target)
    }
    val shade = LocalDensity.current.fontScale > 1.25f || expense.length > 9
    val art = currentArt(display,if (month == current) java.time.LocalDate.now().monthValue else month.monthValue)
    Cover(art != null, imageId = art ?: R.drawable.rain, motion = display.motion) {
        if (shade && art != null) {
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                listOf(sceneInk.copy(alpha = .65f), sceneInk.copy(alpha = .4f)))))
        }
        Column(Modifier.fillMaxWidth().pointerInput(month) {
            var travel = 0f
            detectHorizontalDragGestures(
                onDragStart = { travel = 0f },
                onDragEnd = {
                    if (travel > 52.dp.toPx()) shift(-1)
                    if (travel < -52.dp.toPx()) shift(1)
                }
            ) { _, dx -> travel += dx }
        }.padding(horizontal = Margin, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                if (display.privateMode) Spacer(Modifier.weight(1f)) else {
                    val label = if (currency == "CNY") bookName else "$bookName · $currency"
                    Column(Modifier.weight(1f).clickable(onClickLabel = "切换账本",onClick = choose)
                        .heightIn(min = 48.dp),verticalArrangement = Arrangement.Center) {
                        Text("$label ▾", color = Color.White.copy(alpha = .94f), style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Medium,letterSpacing = .7.sp),
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        CoverFlourish()
                    }
                }
                if (!display.privateMode && month == current && display.company > 0) {
                    val weather = LocalWeather.current
                    val today = java.time.LocalDate.now()
                    val sky = weather?.now
                    if (sky != null) WeatherSummary(sky,display)
                    else if (weather?.city == null && display.weather.startsWith("$today|"))
                        Text(display.weather.substringAfter('|'),Modifier.padding(horizontal = 10.dp),color = Color.White)
                }
                IconButton(onClick = privacy, enabled = !display.privateMode,modifier = Modifier.background(sceneInk.copy(alpha = .48f),CircleShape)) {
                    Icon(painterResource(if (hidden) R.drawable.ic_hidden else R.drawable.ic_eye),
                        if (hidden) "显示汇总金额" else "隐藏汇总金额", modifier = Modifier.size(20.dp), tint = Color.White)
                }
            }
            if (art != null) Spacer(Modifier.height(if (roomy()) 56.dp else 32.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val date = if (month.year == current.year) "${month.monthValue}月" else "${month.year}年${month.monthValue}月"
                Text(date, color = Color.White,
                    modifier = Modifier.semantics { contentDescription = "${month.year} 年 ${month.monthValue} 月" },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                if (!display.folded) Text("  ·  净支出", Modifier.clearAndSetSemantics { },color = Color.White.copy(alpha = .84f),style = MaterialTheme.typography.bodyMedium)
                IconButton(onClick = { shift(-1) }, modifier = Modifier.semantics { contentDescription = "上个月" }) {
                    Text("‹", color = Color.White, fontSize = 23.sp)
                }
                IconButton(onClick = { shift(1) }, modifier = Modifier.semantics { contentDescription = "下个月" }) {
                    Text("›", color = Color.White, fontSize = 23.sp)
                }
            }
            if (display.folded) {
                Text("净支出  $expense",color = Color.White,
                    modifier = Modifier.clickable { open(Detail.All) }.heightIn(min = 48.dp))
                return@Cover
            }
            if (range != null) Text(range, Modifier.padding(bottom = 6.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
            Column(Modifier.clickable(enabled = totals != null) { open(Detail.Expense) }
                .semantics { contentDescription = "净支出" }.heightIn(min = 48.dp)) {
                Text(expense,color = Color.White,style = AmountStyle.copy(
                    letterSpacing = (-.4).sp,
                    fontSize = when {
                        expense.length > 10 -> 22.sp
                        shade -> 28.sp
                        roomy() -> 38.sp
                        else -> 34.sp
                    }))
            }
            Spacer(Modifier.height(10.dp))
        }
        if (art != null && !display.privateMode) ChangeCoverButton(Modifier.align(Alignment.BottomEnd)) { choosing = true }
    }
}

@Composable
internal fun CoverFlourish() {
    Canvas(Modifier.size(42.dp,8.dp)) {
        val w = size.width
        val h = size.height
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f,.8f*h)
            cubicTo(.35f*w,0f,.55f*w,h,w,.1f*h)
            cubicTo(.56f*w,1.28f*h,.39f*w,.14f*h,0f,.8f*h)
            moveTo(.32f*w,h)
            lineTo(.45f*w,.48f*h)
            lineTo(.63f*w,0f)
        }
        drawPath(path,Color(0xFFF2D7A4))
    }
}

@Composable
internal fun ChangeCoverButton(modifier: Modifier, click: () -> Unit) {
    Box(modifier.padding(end = 10.dp).heightIn(min = 48.dp).clickable(onClickLabel = "临时换封面",onClick = click),
        contentAlignment = Alignment.Center) {
        Text("换封面",Modifier.background(sceneInk.copy(alpha = .63f),CircleShape).padding(horizontal = 10.dp,vertical = 5.dp),
            color = Color.White,style = MaterialTheme.typography.labelMedium)
    }
}
