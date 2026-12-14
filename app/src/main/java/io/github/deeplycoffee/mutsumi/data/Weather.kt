package io.github.deeplycoffee.mutsumi.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToInt

internal data class City(val name: String, val area: String, val lat: Double, val lon: Double) {
    init { require(name.isNotBlank() && lat in -90.0..90.0 && lon in -180.0..180.0) }
}

internal data class ForecastHour(val hour: Long, val degrees: Int, val code: Int, val chance: Int?) {
    val sky get() = when (code) {
        0,1 -> "晴"
        2 -> "多云"
        3 -> "阴"
        45,48 -> "雾"
        in 51..67, in 80..82 -> "雨"
        in 71..77,85,86 -> "雪"
        95,96,99 -> "雷雨"
        else -> "天气未知"
    }
    val wet get() = sky == "雨" || sky == "雷雨" || sky == "雪" || (chance ?: 0) >= 60
}

internal data class WeatherNow(val city: City, val current: ForecastHour, val upcoming: ForecastHour?, val cached: Boolean,
                               val hours: List<ForecastHour>) {
    val reminder get() = when {
        current.sky == "雪" -> "留意路滑"
        current.wet -> "记得带伞"
        upcoming != null -> if (upcoming.sky == "雪") "可能下雪" else "两小时内可能有雨"
        current.degrees >= 32 -> "记得补水"
        current.degrees <= 5 -> "注意保暖"
        else -> null
    }
}

internal fun List<ForecastHour>.atHour(city: City, hour: Long, cached: Boolean): WeatherNow? {
    val current = firstOrNull { it.hour == hour } ?: return null
    val next = firstOrNull { it.hour in (hour+1)..(hour+2) && it.wet }
    return WeatherNow(city,current,next,cached,filter { it.hour in hour..(hour+2) })
}

internal fun parseHours(raw: String): List<ForecastHour> {
    val hourly = JSONObject(raw).getJSONObject("hourly")
    val time = hourly.getJSONArray("time")
    val degrees = hourly.getJSONArray("temperature_2m")
    val codes = hourly.getJSONArray("weather_code")
    val rain = hourly.optJSONArray("precipitation_probability")
    return (0 until minOf(time.length(),24)).mapNotNull { i ->
        val temp = degrees.optDouble(i)
        if (temp !in -100.0..70.0 || codes.isNull(i)) null else
            ForecastHour(time.getLong(i)/3600,temp.roundToInt(),codes.getInt(i),rain?.optInt(i,-1)?.takeIf { it in 0..100 })
    }
}

// Private to this installation. A ledger restore never grants network consent.
internal class WeatherStore(context: Context) {
    private val prefs = context.getSharedPreferences("weather_local",0)
    fun selected(): City? = prefs.getString("name",null)?.let {
        City(it,prefs.getString("area","").orEmpty(),prefs.getFloat("lat",0f).toDouble(),prefs.getFloat("lon",0f).toDouble())
    }

    fun choose(city: City?) {
        prefs.edit().clear().apply {
            if (city != null) putString("name",city.name).putString("area",city.area)
                .putFloat("lat",city.lat.toFloat()).putFloat("lon",city.lon.toFloat())
        }.apply()
    }

    suspend fun search(query: String): List<City> = withContext(Dispatchers.IO) {
        val name = URLEncoder.encode(query.trim(),"UTF-8")
        val raw = get("https://geocoding-api.open-meteo.com/v1/search?language=zh&count=5&name=$name")
        val results = JSONObject(raw).optJSONArray("results") ?: return@withContext emptyList()
        List(minOf(results.length(),5)) { i ->
            val item = results.getJSONObject(i)
            val area = listOf("country","admin1","admin2").map { item.optString(it) }.filter { it.isNotBlank() }.distinct()
            City(item.getString("name"),area.joinToString(" · "),item.getDouble("latitude"),item.getDouble("longitude"))
        }
    }

    fun cached(city: City, hour: Long): WeatherNow? {
        if (city != selected()) return null
        val raw = prefs.getString("hours",null) ?: return null
        return runCatching { parseHours(raw).atHour(city,hour,prefs.getLong("fetched",-1) != hour) }.getOrNull()
    }

    suspend fun refresh(city: City, hour: Long): WeatherNow {
        val raw = withContext(Dispatchers.IO) {
            get("https://api.open-meteo.com/v1/forecast?latitude=${city.lat}&longitude=${city.lon}" +
                "&hourly=temperature_2m,weather_code,precipitation_probability&forecast_hours=24&timeformat=unixtime")
        }
        val result = requireNotNull(parseHours(raw).atHour(city,hour,false))
        if (city == selected()) prefs.edit().putString("hours",raw).putLong("fetched",hour).apply()
        return result
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 6000
            connection.readTimeout = 8000
            connection.instanceFollowRedirects = false
            check(connection.responseCode == 200)
            return connection.inputStream.bufferedReader().use { input ->
                val buf = CharArray(4096)
                buildString {
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        require(length + n <= 65536)
                        append(buf,0,n)
                    }
                }
            }
        } finally { connection.disconnect() }
    }
}
