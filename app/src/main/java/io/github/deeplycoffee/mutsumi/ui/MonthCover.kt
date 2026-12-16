package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.em
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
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
import io.github.deeplycoffee.mutsumi.BookModel.HomeSection
import io.github.deeplycoffee.mutsumi.R
import io.github.deeplycoffee.mutsumi.ledger.MonthlyTotals
import java.time.YearMonth
import java.time.LocalDate

@Composable
internal fun MonthCover(
    model: io.github.deeplycoffee.mutsumi.BookModel,
    month: YearMonth, current: YearMonth, totals: MonthlyTotals?, display: Display,
    bookName: String, currency: String, choose: () -> Unit,
    change: (YearMonth) -> Unit, privacy: () -> Unit, open: (Detail) -> Unit
) {
    var choosing by remember { mutableStateOf(false) }
    if (choosing) CoverOverride(display,model::changeDisplay) { choosing = false }
    var calendar by remember { mutableStateOf(false) }
    if (calendar) MonthPicker(month, current, { calendar = false }) {
        calendar = false
        change(it)
    }
    val hidden = display.privateMode || display.maskHome
    val expense = totals?.let { funds(it.expense, hidden) } ?: "—"
    fun shift(delta: Long) {
        val target = month.plusMonths(delta)
        if (target.year in 1..9998) change(target)
    }
    val largeText = LocalDensity.current.fontScale > 1.25f
    val shade = largeText || expense.length > 9
    val today = LocalDate.now()
    val sky = LocalWeather.current
    val weather = sky?.now
    val manual = display.weather.takeIf { sky?.city == null && it.startsWith("$today|") }?.substringAfter('|')
    val showWeather = model.shows(HomeSection.WEATHER) && !display.privateMode && display.company != 0 && (weather != null || !manual.isNullOrBlank())
    val art = currentArt(display,if (month == current) java.time.LocalDate.now().monthValue else month.monthValue)
    Cover(art != null, imageId = art ?: R.drawable.rain, motion = display.motion) {
        if (shade && art != null) {
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                0f to sceneInk.copy(alpha = .46f),.7f to Color.Transparent)))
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
            if (!display.privateMode) {
                val label = if (currency == "CNY") bookName else "$bookName · $currency"
                Column(Modifier.fillMaxWidth(if (art == null) .82f else .65f)
                    .clickable(onClickLabel = "切换账本",onClick = choose)
                    .heightIn(min = 48.dp),verticalArrangement = Arrangement.Center) {
                    val title = buildAnnotatedString {
                        append(label)
                        if (label.startsWith("Mortis")) addStyle(SpanStyle(
                            fontFamily = FontFamily.Serif, fontSize = 1.06.em, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, letterSpacing = 0.sp), 0, 6)
                    }
                    Text(title, color = Color(0xFFFFFAEF), style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
                        shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = .28f),Offset(0f,2f),6f),
                        fontSize = if (largeText) 23.sp else 30.sp, lineHeight = 38.sp, letterSpacing = 1.5.sp),
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    CoverFlourish()
                }
            }
            if (art != null && !display.privateMode) Spacer(Modifier.height(if (showWeather) 17.dp else 31.dp))
            Row(Modifier.clickable(onClickLabel = "选择月份") { calendar = true }.heightIn(min = 40.dp),
                verticalAlignment = Alignment.Bottom) {
                val date = if (month == current) "${month.monthValue} 月" else "${month.year} 年 ${month.monthValue} 月"
                Text(date, color = Color.White,
                    modifier = Modifier.semantics { contentDescription = "${month.year} 年 ${month.monthValue} 月" },
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.SansSerif, fontSize = 17.sp, letterSpacing = .6.sp))
                if (!display.folded) Text("  ·  净支出", Modifier.clearAndSetSemantics { },
                    color = Color.White.copy(alpha = .9f),style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.SansSerif, fontSize = 17.sp, letterSpacing = .6.sp))
            }
            if (display.folded) {
                Text("净支出  $expense",color = Color.White,
                    modifier = Modifier.clickable { open(Detail.All) }.heightIn(min = 48.dp))
            } else {
                Column(Modifier.clickable(enabled = totals != null) { open(Detail.Expense) }
                    .semantics { contentDescription = "净支出" }.heightIn(min = 48.dp).padding(top = 3.dp)) {
                    Text(buildAnnotatedString {
                        append(expense)
                        val small = SpanStyle(fontSize = .68.em)
                        if (expense.startsWith("¥") || expense.startsWith("￥")) addStyle(small,0,1)
                        val dot = expense.lastIndexOf('.')
                        if (dot > 0) addStyle(small,dot,expense.length)
                    },color = Color.White,style = AmountStyle.copy(
                        fontFamily = DisplayFigures, letterSpacing = (-.25).sp, fontFeatureSettings = "pnum",
                        fontSize = when {
                            expense.length > 10 -> 22.sp
                            shade -> 28.sp
                            roomy() -> 43.sp
                            else -> 39.sp
                        }))
                }
            }
            if (showWeather) {
                Spacer(Modifier.height(6.dp))
                if (weather != null) WeatherSummary(weather, display)
                else Row(Modifier.heightIn(min = 36.dp),verticalAlignment = Alignment.CenterVertically) {
                    SkyIcon(manual.orEmpty(),Color.White,18.dp)
                    Text("  $manual",color = Color.White,style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (!display.privateMode) IconButton(onClick = privacy,modifier = Modifier.align(Alignment.TopEnd).coverContrast()) {
            Icon(painterResource(if (hidden) R.drawable.ic_hidden else R.drawable.ic_eye),
                if (hidden) "显示汇总金额" else "隐藏汇总金额", modifier = Modifier.size(20.dp), tint = Color.White)
        }
        if (art != null && !display.privateMode) ChangeCoverButton(Modifier.align(Alignment.BottomEnd)) { choosing = true }
    }
}

@Composable
internal fun CoverFlourish() {
    Canvas(Modifier.size(56.dp,9.dp)) {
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

private fun Modifier.coverContrast() = background(Brush.radialGradient(
    listOf(Color.Black.copy(alpha = .42f),Color.Transparent)
))

@Composable
internal fun ChangeCoverButton(modifier: Modifier, click: () -> Unit) {
    IconButton(click,modifier.coverContrast().semantics { contentDescription = "换封面" }) {
        Canvas(Modifier.size(22.dp)) {
            val stroke = Stroke(1.4.dp.toPx())
            drawRoundRect(Color.White,Offset(0f,3.dp.toPx()),androidx.compose.ui.geometry.Size(size.width,16.dp.toPx()),
                CornerRadius(4.dp.toPx()),style = stroke)
            drawCircle(Color.White,2.dp.toPx(),Offset(7.dp.toPx(),8.dp.toPx()))
            drawLine(Color.White,Offset(3.dp.toPx(),18.dp.toPx()),Offset(14.dp.toPx(),10.dp.toPx()),stroke.width)
            drawLine(Color.White,Offset(14.dp.toPx(),10.dp.toPx()),Offset(size.width,16.dp.toPx()),stroke.width)
        }
    }
}

@Composable
private fun MonthPicker(month: YearMonth, current: YearMonth, dismiss: () -> Unit, pick: (YearMonth) -> Unit) {
    var year by remember(month) { mutableIntStateOf(month.year) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("选择月份") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(),Arrangement.SpaceBetween,Alignment.CenterVertically) {
                TextButton({ year-- },enabled = year > 1) { Text("上一年") }
                Text("$year 年",style = MaterialTheme.typography.titleMedium)
                TextButton({ year++ },enabled = year < 9998) { Text("下一年") }
            }
            (1..12).chunked(3).forEach { row ->
                Row {
                    row.forEach {
                        val item = YearMonth.of(year,it)
                        TextButton({ pick(item) },Modifier.weight(1f).background(
                            if (item == month) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            MaterialTheme.shapes.large)) { Text("$it 月") }
                    }
                }
            }
        }
    },confirmButton = { TextButton({ pick(current) }) { Text("回到本期") } },
        dismissButton = { TextButton(dismiss) { Text("取消") } })
}
