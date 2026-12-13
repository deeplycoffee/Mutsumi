package io.github.deeplycoffee.mutsumi

import io.github.deeplycoffee.mutsumi.ui.greeting
import io.github.deeplycoffee.mutsumi.ui.artId
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class CompanionTest {
    private val morning = LocalDateTime.parse("2026-12-13T08:00")
    private val display = Display(company = 3,city = "杭州",weather = "2026-12-13|雨")

    @Test fun automaticAndExplicitCoversRespectVisibility() {
        assertEquals(R.drawable.dawn,display.artId(12,morning))
        assertEquals(R.drawable.dusk,display.artId(12,morning.plusHours(11)))
        assertEquals(R.drawable.winter,display.artId(2,morning))
        assertEquals(R.drawable.mortis,display.copy(style = "Mortis·舞台").artId(12,morning))
        assertEquals(R.drawable.summer,display.copy(cover = 4).artId(1,morning))
        assertNull(display.copy(company = 0,cover = 7).artId(12,morning))
        assertNull(display.copy(cover = 6).artId(12,morning))
        assertNull(display.copy(artwork = false).artId(12,morning))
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
}
