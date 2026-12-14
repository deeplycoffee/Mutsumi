package io.github.deeplycoffee.mutsumi

import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ui.*
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CharacterWeatherTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun offlineForecast() {
        val hours = parseHours("""{"hourly":{"time":[3600,7200,10800],"temperature_2m":[8.6,null,11],
            "weather_code":[3,0,61],"precipitation_probability":[10,20,90]}}""")
        val city = City("示例","",30.0,120.0)
        val now = requireNotNull(hours.atHour(city,1,true))
        assertEquals(9,now.current.degrees)
        assertEquals("雨",now.upcoming?.sky)
        assertTrue(now.cached)
        assertNull(hours.atHour(city,2,true))
        assertNull(hours.atHour(city,4,true))
    }

    @Test fun installRejectAndRevert() {
        val app = object : android.content.ContextWrapper(context) {
            override fun getNoBackupFilesDir() = java.io.File(cacheDir,"pack-test").apply { mkdirs() }
        }
        fun pack(vararg names: String) = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zip ->
                for (name in names) {
                    zip.putNextEntry(ZipEntry(name))
                    val image = if (name.endsWith("png")) R.drawable.mortis_0 else R.drawable.tuning
                    context.resources.openRawResource(image).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }.toByteArray().inputStream()
        val time = LocalDateTime.parse("2026-12-14T08:00")
        val d = Display(company = 3,cover = 1000)
        try {
            CharacterPack.install(app,pack("daily_1000_试.jpg","stage_1000_测试.jpg","mortis_0.png"))
            assertEquals(-1000,d.liveCover(12,time))
            assertNotNull(CharacterPack.decode(-1000))
            assertNotNull(CharacterPack.decode(R.drawable.mortis_0))
            val draws = (0L..45L).map { d.copy(randomTheme = true).liveCover(12,time.plusHours(8*it)) }
            assertEquals(23,draws.toSet().size)
            assertTrue(runCatching { CharacterPack.install(app,pack("../daily_1000_试.jpg")) }.isFailure)
            assertTrue(runCatching { CharacterPack.install(app,pack("daily_1000_甲.jpg","daily_1000_乙.jpg")) }.isFailure)
            assertNotNull(CharacterPack.decode(-1000))
        } finally { CharacterPack.install(app,null) }
        assertTrue(requireNotNull(d.liveCover(12,time)) > 0)
    }

    @Test fun optionalServiceProbe() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("weather") == "yes")
        runBlocking {
            val store = WeatherStore(context)
            val city = store.search("杭州").first()
            val hour = System.currentTimeMillis()/3600000L
            assertEquals(hour,store.refresh(city,hour).current.hour)
        }
    }
}
