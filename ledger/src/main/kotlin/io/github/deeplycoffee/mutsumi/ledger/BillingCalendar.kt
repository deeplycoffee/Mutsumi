package io.github.deeplycoffee.mutsumi.ledger

import java.time.LocalDate
import java.time.YearMonth

/** The stable budget key is the month in which the period starts. */
data class BillingCalendar(val payday: Int = 1) {
    init { require(payday in 1..31) }

    fun start(month: YearMonth): LocalDate = month.atDay(minOf(payday, month.lengthOfMonth()))

    fun monthOf(day: LocalDate): YearMonth {
        val month = YearMonth.from(day)
        return if (day < start(month)) month.minusMonths(1) else month
    }

    fun span(month: YearMonth) = Span(start(month), start(month.plusMonths(1)).minusDays(1))

    fun periodOf(day: LocalDate) = span(monthOf(day))

    fun shift(range: Span, period: Period, delta: Long): Span =
        if (period == Period.MONTH) span(monthOf(range.start).plusMonths(delta))
        else range.shift(period, delta)
}
