package io.github.deeplycoffee.mutsumi.ledger

import org.junit.Assert.*
import org.junit.Test

class MonthlyTotalsTest {
    @Test fun refundInOtherwiseEmptyMonth() {
        val totals = MonthlyTotals(-800, 0, 600000)
        assertEquals(800L, totals.surplus)
        assertEquals(600800L, totals.remaining)
        assertEquals(0f, totals.fraction)
    }

    @Test fun noBudgetAndInvalidLimits() {
        assertNull(MonthlyTotals(0, 0, null).usedPercent)
        assertThrows(IllegalArgumentException::class.java) { MonthlyTotals(0, 0, 0) }
        assertThrows(IllegalArgumentException::class.java) { MonthlyTotals(-1, Long.MAX_VALUE, null) }
    }
}
