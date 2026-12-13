package io.github.deeplycoffee.mutsumi

import io.github.deeplycoffee.mutsumi.ui.greeting
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class CompanionTest {
    private val morning = LocalDateTime.parse("2026-12-13T08:00")
    private val display = Display(company = 3,city = "杭州",weather = "2026-12-13|雨")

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
