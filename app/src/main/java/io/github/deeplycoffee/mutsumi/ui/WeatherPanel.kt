package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.Canvas
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.deeplycoffee.mutsumi.Display
import io.github.deeplycoffee.mutsumi.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class WeatherSession(val store: WeatherStore) {
    var city by mutableStateOf(store.selected())
    var now by mutableStateOf<WeatherNow?>(null)
    var failed by mutableStateOf(false)
    var retry by mutableIntStateOf(0)

    fun choose(place: City?) {
        store.choose(place)
        city = store.selected()
        now = null
        failed = false
        retry++
    }
}

internal val LocalWeather = staticCompositionLocalOf<WeatherSession?> { null }

@Composable
internal fun weatherSession(d: Display): WeatherSession {
    val context = LocalContext.current.applicationContext
    val session = remember(context) { WeatherSession(WeatherStore(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val enabled = d.company > 0 && !d.privateMode
    val city = session.city
    LaunchedEffect(enabled,city,lifecycle,session.retry) {
        session.now = null
        if (!enabled || city == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val hour = System.currentTimeMillis()/3600000L
                val cache = session.store.cached(city,hour)
                session.now = cache
                session.failed = false
                if (cache == null || cache.cached) {
                    try {
                        session.now = session.store.refresh(city,hour)
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { session.failed = true }
                }
                delay(((hour+1)*3600000L-System.currentTimeMillis()).coerceIn(1000L,3600000L))
            }
        }
    }
    return session
}

@Composable
internal fun WeatherEntry(d: Display, update: (Display) -> Unit) {
    val session = LocalWeather.current ?: return
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val city = session.city
    val status = when {
        d.privateMode -> "隐私暂停"
        d.company == 0 -> "陪伴关闭"
        city != null -> city.name
        d.weather.startsWith("${java.time.LocalDate.now()}|") -> "今日 · ${d.weather.substringAfter('|')}"
        else -> "选择城市"
    }
    MenuLine("天气陪伴",status,io.github.deeplycoffee.mutsumi.R.drawable.ic_weather) { open = true }
    if (open) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { open = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = Margin),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SubHeader("设置","天气陪伴",{ open = false })
                    when {
                        d.privateMode -> Text("隐私模式已暂停天气，关闭隐私模式后可设置。")
                        d.company == 0 -> TextButton({ update(d.copy(company = 1)) }) { Text("开启克制陪伴并设置天气") }
                        else -> WeatherPanel(d,update)
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherPanel(d: Display, update: (Display) -> Unit) {
    val session = LocalWeather.current ?: return
    var searching by remember { mutableStateOf(false) }
    val city = session.city
    val now = session.now
    if (city == null) {
        val manual = d.weather.takeIf { it.startsWith("${java.time.LocalDate.now()}|") }?.substringAfter('|')
        Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surface,
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = .56f)))),verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(12.dp)) {
                Text(manual?.let { "今天 · $it" } ?: "今天的天气",style = MaterialTheme.typography.titleLarge)
                Text("手动选择仅当天有效。选城市后按小时更新。",Modifier.padding(top = 8.dp),style = MaterialTheme.typography.bodyMedium)
            }
            if (d.chibi) {
                val pose = Modifier.fillMaxWidth(.4f).aspectRatio(1f)
                when (manual) {
                    "晴" -> Chibi(Pose.MUSIC,pose,d.stage)
                    "雪" -> SceneArt(d,pose,SceneAction.SCARF)
                    "阴" -> SceneArt(d,pose,SceneAction.SLEEP)
                    else -> SceneArt(d,pose,SceneAction.RAIN)
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val today = java.time.LocalDate.now()
            listOf("关闭","晴","阴","雨","雪").forEach { label ->
                val value = if (label == "关闭") "" else "$today|$label"
                FilterChip(d.weather.takeIf { it.startsWith("$today|") }.orEmpty() == value,
                    { update(d.copy(weather = value)) },label = { Text(label) })
            }
        }
        if (d.weather.startsWith("${java.time.LocalDate.now()}|")) OutlinedTextField(d.city,{ update(d.copy(city = it.take(16))) },
            singleLine = true,label = { Text("手动地点（选填）") })
    } else {
        Text(city.name,style = MaterialTheme.typography.titleLarge)
        if (now != null) {
            WeatherBanner(now,d)
            HourlyForecast(now)
        } else Text(if (session.failed) "天气暂不可用，联网后可重试" else "正在更新…")
    }
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        TextButton({ searching = true }) { Text(if (city == null) "开启小时天气" else "更换城市") }
        if (city != null) {
            if (session.failed) TextButton({ session.retry++ }) { Text("重试") }
            TextButton({ session.choose(null) }) { Text("关闭联网") }
        }
    }
    WeatherCredit()
    if (searching) CitySearch(session) {
        if (session.city != null && d.weather.isNotBlank()) update(d.copy(weather = "",city = ""))
        searching = false
    }
}

@Composable
private fun CitySearch(session: WeatherSession, close: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(emptyList<City>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = close,title = { Text("选择天气城市") },text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("搜索会将城市名发送至 Open-Meteo。选中后仅以城市坐标查询，前台每小时更新。无需定位，不发送账务数据。")
            OutlinedTextField(query,{ query = it.take(32); options = emptyList(); message = "" },
                enabled = !busy,singleLine = true,label = { Text("城市名") })
            TextButton({
                busy = true
                scope.launch {
                    try {
                        options = session.store.search(query)
                        message = if (options.isEmpty()) "没有匹配结果，试试去掉“市”或用拼音。" else ""
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { message = "无法连接天气服务，请稍后重试。" }
                    finally { busy = false }
                }
            },enabled = !busy && query.trim().length >= 2) { Text(if (busy) "搜索中…" else "联网搜索") }
            if (message.isNotBlank()) Text(message)
            options.forEach { city ->
                TextButton({ session.choose(city); close() }) { Text(city.name + " · " + city.area) }
            }
        }
    },confirmButton = { TextButton(close) { Text("取消") } })
}

@Composable
private fun WeatherCredit() {
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    Text("天气由 Open-Meteo 提供 · 地名来自 GeoNames，CC BY 4.0",
        Modifier.clickable(onClickLabel = "访问天气来源") {
            runCatching { links.openUri("https://open-meteo.com/") }
        },style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun WeatherSummary(sky: WeatherNow, display: Display) {
    var expanded by remember { mutableStateOf(false) }
    val label = if (sky.upcoming != null && !sky.current.wet) "备伞" else sky.current.sky
    val summary = (if (sky.cached) "约 " else "") + label + "  ${sky.current.degrees}°"
    Row(Modifier.clickable(onClickLabel = "逐小时天气") { expanded = true }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SkyIcon(sky.current.sky,Color.White,21.dp)
        Text(summary,color = Color.White,style = MaterialTheme.typography.titleMedium)
    }
    if (expanded) AlertDialog(onDismissRequest = { expanded = false },title = { Text(sky.city.name) },text = {
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WeatherBanner(sky,display)
            HourlyForecast(sky)
            WeatherCredit()
        }
    },confirmButton = { TextButton({ expanded = false }) { Text("知道了") } })
}

internal fun weatherAction(sky: WeatherNow) = when {
    sky.current.wet || sky.upcoming != null -> SceneAction.RAIN
    sky.current.degrees <= 15 -> SceneAction.SCARF
    else -> null
}

@Composable
private fun WeatherBanner(sky: WeatherNow, display: Display) {
    val colors = MaterialTheme.colorScheme
    val action = weatherAction(sky)
    val lines = remember(display,sky) { weatherReadings(display,sky) }
    var line by remember(lines) { mutableStateOf(
        if (action != SceneAction.RAIN && sky.current.degrees !in 6..29) lines.last() else lines.first()
    ) }
    var alternate by remember(sky) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().heightIn(min = 150.dp)
        .background(Brush.verticalGradient(listOf(colors.surface,colors.primaryContainer,colors.surface)))
        .clickable(enabled = display.chibi || display.company == 3 && display.dialogue,
            onClickLabel = "换个动作") {
            alternate = !alternate
            line = lines.nextReading(line)
        }) {
        val localHour = java.time.Instant.ofEpochSecond(sky.current.hour * 3600)
            .atZone(java.time.ZoneId.systemDefault()).hour
        WeatherSky(Modifier.matchParentSize(), localHour !in 6..17, sky.current.sky)
        if (display.chibi) {
            val pose = Modifier.align(Alignment.BottomEnd).fillMaxWidth(.48f).aspectRatio(1f)
                .offset(y = if (action != null && !alternate) 12.dp else 0.dp)
            if (action != null && !alternate) SceneArt(display,pose,action)
            else Chibi(line.pose,pose,display.stage)
        }
        Column(Modifier.fillMaxWidth(if (display.chibi) .54f else 1f).align(Alignment.CenterStart)
            .padding(start = 6.dp,top = 12.dp,bottom = 12.dp)) {
            Text("${sky.current.degrees}°",style = AmountStyle.copy(fontSize = 52.sp),color = colors.primary)
            Text(sky.current.sky,style = MaterialTheme.typography.titleLarge)
            if (display.company == 3 && display.dialogue) {
                Text(line.text.substringAfter("°C。"),Modifier.padding(top = 8.dp),style = MaterialTheme.typography.bodyMedium)
            }
        }
        HorizontalDivider(Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun WeatherSky(modifier: Modifier, night: Boolean, sky: String) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val glow = Offset(.62f*w,.28f*h)
        drawCircle(Brush.radialGradient(listOf(Amber.copy(.35f),Color.Transparent),glow,.19f*w),.19f*w,glow)
        drawCircle(if (night) colors.surface else Amber.copy(.65f),h*.105f,glow)
        if (night) {
            drawCircle(colors.primaryContainer,h*.093f,glow+Offset(h*.05f,-h*.038f))
            for (i in 1..13) drawCircle(colors.primary.copy(.36f),.85.dp.toPx(),
                Offset(w*(.39f + i*37%58/100f),h*(.10f + i*17%35/100f)))
        }
        for (layer in 0..1) {
            val y = if (layer == 0) .55f else .78f
            for (i in 0..7) {
                val center = Offset(w*(.34f+i*.105f),h*(y-(i*7%5)*.045f))
                val radius = w*(.10f+(i%3)*.017f)
                drawCircle(Brush.radialGradient(listOf(colors.surface,colors.surface.copy(.7f),
                    colors.surface.copy(0f)),center,radius),radius,center)
            }
        }
        if (sky == "雨" || sky == "雷雨" || sky == "雪") repeat(24) {
            val point = Offset(w*(.44f+it*17%55/100f),h*(.35f+it*13%60/100f))
            if (sky == "雪") drawCircle(colors.surface,1.8.dp.toPx(),point)
            else drawLine(colors.primary.copy(.22f),point,point+Offset(-2.dp.toPx(),6.dp.toPx()),1.dp.toPx())
        }
    }
}

@Composable
internal fun SkyIcon(sky: String, tint: Color, edge: Dp) {
    Canvas(Modifier.size(edge)) {
        val u = size.width / 24
        val stroke = Stroke(1.55f*u,cap = StrokeCap.Round)
        if (sky == "晴") {
            drawCircle(tint,5*u,style = stroke)
            repeat(8) {
                val angle = Math.PI*it/4
                val ray = Offset(kotlin.math.cos(angle).toFloat(),kotlin.math.sin(angle).toFloat())
                drawLine(tint,center+ray*(8*u),center+ray*(11*u),stroke.width,StrokeCap.Round)
            }
        } else {
            val cloud = Path().apply {
                moveTo(6*u,16*u)
                cubicTo(-1*u,16*u,0f,7*u,6*u,7*u)
                cubicTo(8*u,0f,18*u,1*u,18*u,8*u)
                cubicTo(24*u,8*u,24*u,16*u,18*u,16*u)
                close()
            }
            drawPath(cloud,tint,style = stroke)
            if (sky in listOf("雨","雷雨","雪")) for (x in listOf(7,12,17)) {
                if (sky == "雪") drawCircle(tint,u,Offset(x*u,20*u))
                else drawLine(tint,Offset(x*u,19*u),Offset((x-1)*u,22*u),stroke.width,StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun HourlyForecast(sky: WeatherNow) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (sky.cached) "缓存预报" else "小时预报",Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
        Text("手机时间",color = MaterialTheme.colorScheme.onSurfaceVariant,style = MaterialTheme.typography.labelMedium)
    }
    Row(Modifier.fillMaxWidth()) {
        sky.hours.forEach { h ->
            val time = java.time.Instant.ofEpochSecond(h.hour*3600).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
            Column(Modifier.weight(1f).padding(vertical = 8.dp),
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (h == sky.current) "现在" else time.toString(),style = MaterialTheme.typography.bodyMedium)
                SkyIcon(h.sky,MaterialTheme.colorScheme.primary,31.dp)
                Text(h.sky,style = MaterialTheme.typography.labelMedium)
                Text("${h.degrees}°",style = MaterialTheme.typography.titleLarge)
                h.chance?.let { Text("降水 $it%",style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
    sky.reminder?.let {
        Text(it,Modifier.fillMaxWidth().background(Amber.copy(alpha = .18f),MaterialTheme.shapes.medium)
            .padding(12.dp),style = MaterialTheme.typography.bodyMedium)
    }
    HorizontalDivider()
}
