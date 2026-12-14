package io.github.deeplycoffee.mutsumi

import io.github.deeplycoffee.mutsumi.ui.*
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import io.github.deeplycoffee.mutsumi.ui.artId
import io.github.deeplycoffee.mutsumi.ui.togglePainting
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class CompanionTest {
    private val morning = LocalDateTime.parse("2026-12-13T08:00")
    private val display = Display(company = 3,city = "杭州",weather = "2026-12-13|雨")

    private val original = display.copy(dailyRotation = setOf("1","2","3","4","5","8"),
        stageRotation = (1..6).map(Int::toString).toSet())

    @Test fun remainingSharesUseNetSpend() {
        val day = morning.toLocalDate()
        val row = Allowance(Cycle.MONTH,"food",Span(day,day.plusDays(1)),300,100)
        assertEquals("66.7",row.remainingPercent)
        assertEquals("-10",row.copy(used = 330).remainingPercent)
        assertEquals("110",row.copy(used = -30).remainingPercent)
        assertNull(row.copy(cap = 0).remainingPercent)
        assertEquals("68.5",MonthlyTotals(63050,0,200000).remainingPercent)
    }

    @Test fun hourlyWeatherAndPrivateMode() {
        val city = City("杭州","浙江",30.0,120.0)
        val hours = listOf(ForecastHour(10,33,1,0),ForecastHour(12,20,2,60))
        assertNull(hours.atHour(city,11,true))
        val forecast = requireNotNull(hours.atHour(city,10,true))
        assertEquals("两小时内可能有雨",forecast.reminder)
        assertEquals("记得带伞",hours.atHour(city,12,true)?.reminder)
        for (d in listOf(display,display.copy(style = "Mortis·舞台"))) {
            fun messages(x: Display) = readings(x,morning,Scene.HOME,forecast = forecast).map { it.text }
            assertTrue(messages(d).any { "33°C" in it })
            assertTrue(messages(d).any { "伞" in it })
            assertFalse(messages(d.copy(privateMode = true)).any { "33°C" in it })
            assertFalse(messages(d.copy(company = 1)).any { "33°C" in it })
        }
    }

    @Test fun automaticAndExplicitCoversRespectVisibility() {
        assertEquals(R.drawable.dawn,original.artId(12,morning))
        assertEquals(R.drawable.dusk,original.artId(12,morning.plusHours(11)))
        assertEquals(R.drawable.winter,display.artId(2,morning))
        assertEquals(R.drawable.mortis,original.copy(style = "Mortis·舞台").artId(12,morning))
        assertEquals(R.drawable.summer,display.copy(cover = 4).artId(1,morning))
        assertNull(display.copy(company = 0,cover = 7).artId(12,morning))
        assertNull(display.copy(cover = 6).artId(12,morning))
        assertNull(display.copy(artwork = false).artId(12,morning))
    }

    @Test fun automaticRotationAndStageNeverMixArt() {
        assertEquals("小睦账本",display.title)
        assertEquals("Mortis账本",display.copy(style = "Mortis·舞台").title)
        val paintings = (1..5).map { display.copy(cover = it).artId(12,morning) }.toSet()
        assertEquals(5,paintings.size)
        val six = paintings + R.drawable.garden
        assertEquals(six,(0L..5L).map { original.artId(12,morning.plusDays(it)) }.toSet())
        for (cover in 0..7) {
            val normal = display.copy(cover = cover)
            val stage = normal.copy(style = "Mortis·舞台",stageCover = 1)
            for (month in 1..12) {
                assertNotEquals(R.drawable.mortis,normal.artId(month,morning))
                assertEquals(R.drawable.mortis,stage.artId(month,morning))
                assertNull(stage.copy(stageFolded = true).artId(month,morning))
            }
        }
    }

    @Test fun sixPicturesPerPersonaWithIndependentRotation() {
        val stage = display.copy(style = "Mortis·舞台")
        val images = setOf(R.drawable.mortis,R.drawable.stitch,R.drawable.encore,
            R.drawable.cafe,R.drawable.lasttrain,R.drawable.rehearsal)
        assertEquals(images,(0L..5L).map { original.copy(style = stage.style).artId(12,morning.plusDays(it)) }.toSet())
        assertEquals(images,(1..6).map { stage.copy(stageCover = it).artId(1,morning) }.toSet())
        val picked = stage.copy(stageRotation = setOf("2","6"), dailyRotation = setOf("8"))
        assertEquals(setOf(R.drawable.stitch,R.drawable.rehearsal),(1..12).map { picked.artId(it,morning) }.toSet())
        assertNotEquals(picked.artId(12,morning),picked.artId(12,morning.plusHours(12)))
        assertNotEquals(picked.artId(12,morning.plusHours(12)),picked.artId(12,morning.plusDays(1)))
        assertEquals(R.drawable.garden,picked.copy(style = "雨音").artId(1,morning))
        assertEquals(setOf("6"),picked.togglePainting(2).togglePainting(6).stageRotation)
        assertEquals(stage.artId(12,morning.plusHours(11)),stage.artId(12,morning.plusHours(19)))
    }

    @Test fun temporaryArtKeepsPlaylistAndResetsOnTime() {
        val d = display.copy(dailyRotation = setOf("1","8"),stageCover = 4)
        val pick = d.forThisSlot(2,morning)
        assertEquals(R.drawable.rain,pick.liveCover(12,morning))
        assertEquals(d.dailyRotation,pick.dailyRotation)
        val noon = morning.withHour(11)
        assertEquals(d.liveCover(12,noon),pick.liveCover(12,noon))
        val random = d.copy(randomTheme = true)
        val evening = morning.withHour(19)
        val theatre = random.forThisSlot(-11,evening)
        assertTrue(theatre.randomTheme && theatre.stage)
        assertEquals(4,theatre.stageCover)
        assertEquals(R.drawable.sunset,theatre.liveCover(12,evening.plusHours(10)))
        val next = evening.plusHours(11)
        assertEquals(random.liveCover(12,next),theatre.liveCover(12,next))
        assertEquals(random.matchTheme(next).style,theatre.matchTheme(next).style)
        assertEquals(random.matchTheme(evening),theatre.forThisSlot(0,evening))
    }

    @Test fun allAlbumsFollowTheirCharacterAndStayStableWithinSlot() {
        val random = display.copy(randomTheme = true,cover = 6,stageFolded = true)
        val images = (0L..41L).map {
            val time = morning.plusHours(it*8)
            val d = random.matchTheme(time)
            assertEquals(d.artId(12,time),d.artId(12,time.plusMinutes(15)))
            assertTrue((1..if (d.stage) 11 else 10).any { key ->
                d.copy(randomTheme = false,cover = if (key >= 6) key+2 else key,stageFolded = false,stageCover = key)
                    .artId(12,time) == d.artId(12,time)
            })
            d.artId(12,time)
        }
        assertEquals(21,images.toSet().size)
    }

    @Test fun categoryTotalExcludesDailyWeeklyAndOverallCaps() {
        val day = morning.toLocalDate()
        val food = Allowance(Cycle.MONTH,"food",Span(day,day.plusDays(2)),1000,400)
        val rows = listOf(food,food.copy(category = "home"),food.copy(category = ""),
            food.copy(cycle = Cycle.WEEK),food.copy(cycle = Cycle.WEEKEND))
        assertEquals(1500L,rows.combined(500)?.remaining)
        assertNull(listOf(food.copy(cap = Long.MAX_VALUE),food).combined(500))
        val snapshot = Snapshot(emptyList(),emptyList(),emptyList(),spend = listOf(Spend(day,"food",300)))
        assertEquals(300L to 200L,snapshot.todayFor(food,day))
    }

    @Test fun liveSelectionChangesAtEachBoundaryIncludingAcrossDecks() {
        val start = morning.withHour(6)
        for (size in 1..11) {
            val d = display.copy(style = "Mortis·舞台", stageRotation = (1..size).map { it.toString() }.toSet())
            val draws = (0L..13L).flatMap { n ->
                listOf(6,11,18).map { h ->
                    val time = start.plusDays(n).withHour(h)
                    val art = d.liveCover(12,time)
                    assertEquals(art,d.liveCover(12,time.plusHours(4)))
                    if (size > 1) assertNotEquals(art,d.liveCover(12,time.minusMinutes(1)))
                    art
                }
            }
            assertEquals((1..size).map { d.copy(stageCover = it).liveCover(12,start) }.toSet(),draws.toSet())
        }
    }

    @Test fun dailyPaceUsesOpeningBalanceAndOnlyInPeriodExpenses() {
        val day = morning.toLocalDate()
        val item = Allowance(Cycle.MONTH,"food",Span(day.minusDays(8),day.plusDays(1)),1200,500)
        val data = Snapshot(emptyList(), emptyList(), emptyList(),spend = listOf(
            Spend(day.minusDays(9),"food",900),Spend(day.minusDays(8),"food",200),
            Spend(day,"food",300),Spend(day,"ride",100),Spend(day.plusDays(1),"food",50)))
        val history = data.pace(item,day)
        assertEquals(7,history.size)
        assertEquals(DailyPace(day,300,200,350),history.last())
        assertEquals(0L,data.pace(item.copy(cap = 0),day).last().available)
        assertTrue(data.pace(item,day.minusDays(9)).isEmpty())
        assertEquals(650L,data.pace(item,day.plusDays(3)).last().available)
    }

    @Test fun privacyWinsOverWeatherBalanceAndSave() {
        val hidden = display.copy(privateMode = true)
        assertEquals("早。今天也慢慢来。",greeting(hidden,morning,-1,-1,true))
        assertTrue(greeting(display,morning,0,null,false).contains("杭州"))
        assertFalse(greeting(display,morning.plusDays(1),0,null,false).contains("杭州"))
    }

    @Test fun refundsAndLimitsDoNotInventSpending() {
        assertTrue(greeting(display,morning,-1,30,false).contains("退款"))
        assertTrue(greeting(display,morning,50,-1,false).contains("超预算"))
        assertTrue(greeting(display,morning,50,0,false).contains("用完"))
        assertTrue(greeting(Display(),morning.plusHours(12),0,null,false).contains("晚上"))
        assertTrue(greeting(display,morning,50,null,true).contains("记好了"))
    }

    @Test fun refreshChangesBothWordsAndPose() {
        for (scene in Scene.entries) {
            val pool = readings(display, morning, scene, 10, 100)
            for (last in pool) {
                val next = pool.nextReading(last)
                assertNotEquals(last.text, next.text)
                assertNotEquals(last.pose, next.pose)
            }
            val hidden = readings(display.copy(privateMode = true), morning, scene, -1, -1, true)
            assertEquals(readings(display.copy(privateMode = true), morning, scene), hidden)
        }
    }

    @Test fun scenesRespectPrivacyAndCoolDownBudgetHints() {
        val lines = readings(display, morning, Scene.REPORT, remaining = -1, periodStart = true)
        assertTrue(lines.any { it.action == SceneAction.COUNT })
        assertTrue(lines.any { it.action == SceneAction.TREAT })
        val history = ReadingHistory()
        history.shown(lines.first { it.reminder })
        repeat(20) { assertFalse(history.choose(lines).reminder) }
        val night = readings(display.copy(privateMode = true), morning.withHour(23), Scene.HOME, remaining = -1, periodStart = true)
        assertFalse(night.any { it.reminder })
        assertTrue(night.any { it.action == SceneAction.YAWN })
    }

    @Test fun shortHistoryAvoidsRepeatingTheLastFourPhrasesWhenPossible() {
        val history = ReadingHistory()
        val pool = Pose.entries.map { LineReading(it.name,it) }
        val seen = mutableListOf<LineReading>()
        repeat(30) {
            val next = history.choose(pool)
            assertFalse(next in seen.takeLast(4))
            assertNotEquals(seen.lastOrNull()?.pose,next.pose)
            history.shown(next)
            seen += next
        }
        assertEquals(pool.first(),history.choose(pool.take(1)))
    }
}
