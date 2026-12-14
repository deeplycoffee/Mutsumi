package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.clickable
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
    val enabled = d.company == 3 && !d.privateMode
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
internal fun WeatherPanel(d: Display, update: (Display) -> Unit) {
    val session = LocalWeather.current ?: return
    var searching by remember { mutableStateOf(false) }
    val city = session.city
    val now = session.now
    Text("天气陪伴",style = MaterialTheme.typography.titleMedium)
    if (city == null) {
        Text("手选仅当天有效。也可以按城市每小时更新。",style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val today = java.time.LocalDate.now()
            listOf("关闭","晴","阴","雨","雪").forEach { label ->
                val value = if (label == "关闭") "" else "$today|$label"
                FilterChip(d.weather.takeIf { it.startsWith("$today|") }.orEmpty() == value,
                    { update(d.copy(weather = value)) },label = { Text(label) })
            }
        }
        if (d.weather.isNotBlank()) OutlinedTextField(d.city,{ update(d.copy(city = it.take(16))) },
            singleLine = true,label = { Text("手动地点（选填）") })
    } else {
        Text(city.name + " · " + city.area)
        Text(when {
            now != null -> "${now.current.sky}  ${now.current.degrees}°C · " + if (now.cached) "缓存预报" else "本小时预报"
            session.failed -> "天气暂不可用，联网后可重试"
            else -> "正在更新…"
        },style = MaterialTheme.typography.bodyMedium)
    }
    Row {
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
internal fun WeatherSummary(sky: WeatherNow) {
    var expanded by remember { mutableStateOf(false) }
    val summary = listOfNotNull(sky.current.sky,"${sky.current.degrees}°C",sky.reminder,
        if (sky.cached) "缓存" else null).joinToString(" · ")
    Box(Modifier.fillMaxWidth(.65f).clickable(onClickLabel = "逐小时天气") { expanded = true }
        .heightIn(min = 48.dp),contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
        Text("$summary  ›",color = androidx.compose.ui.graphics.Color.White,style = MaterialTheme.typography.labelMedium)
    }
    if (expanded) AlertDialog(onDismissRequest = { expanded = false },title = { Text(sky.city.name) },text = {
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (sky.cached) "缓存预报 · 手机时间" else "小时预报 · 手机时间")
            for (h in sky.hours) {
                val time = java.time.Instant.ofEpochSecond(h.hour*3600).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                Text(listOfNotNull("$time  ${h.sky}  ${h.degrees}°C",h.chance?.let { "降水概率 $it%" }).joinToString("    "))
            }
            WeatherCredit()
        }
    },confirmButton = { TextButton({ expanded = false }) { Text("知道了") } })
}
