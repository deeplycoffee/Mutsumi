package io.github.deeplycoffee.mutsumi.ledger

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SpendingTest {
    @Test fun chartLabelsAddUpWithoutCountingRefunds() {
        assertEquals(listOf(88,12), categoryPercentages(listOf(2800L,400L)))
        assertEquals(listOf(34,33,33,0), categoryPercentages(listOf(1L,1L,1L,-100L)))
        assertEquals(listOf(0,0), categoryPercentages(listOf(-10L,0L)))
        assertEquals(listOf(50,50), categoryPercentages(listOf(Long.MAX_VALUE,Long.MAX_VALUE)))
    }

    @Test fun calendarWindowsKeepWholePeriods() {
        val leap = LocalDate.parse("2024-02-29")
        assertEquals(29, Span.month(leap).days)
        assertEquals(366, Span.year(leap).days)
        assertEquals(91, Span.quarter(leap).days)
        assertEquals(31, Span.month(leap).shift(Period.MONTH,-1).days)
        assertEquals("2023-12-31",Span.quarter(leap).shift(Period.QUARTER,-1).end.toString())
        assertEquals("2024-03-03",Span.week(leap).end.toString())
        assertEquals(Span(leap.minusDays(3),leap.minusDays(1)),Span(leap,leap.plusDays(2)).shift(Period.CUSTOM,-1))
    }

    @Test fun paceStopsTodayWithRefundAndDoesNotCarryOver() {
        val day = LocalDate.of(2026,12,1)
        val spend = listOf(Spend(day.minusDays(1),"food",500),Spend(day,"food",100),
            Spend(day,"fun",200),Spend(day.plusDays(2),"food",-360))
        assertEquals(listOf(300L,300L,-60L),spend.pace(Span.month(day),day.plusDays(2)))
        assertEquals(listOf(100L),spend.pace(Span.month(day),day,"food"))
        assertEquals(1f,Allowance(Cycle.MONTH,"",Span.month(day),0,1).fraction)
        assertEquals(0f,Allowance(Cycle.MONTH,"",Span.month(day),0,-1).fraction)
    }
}
