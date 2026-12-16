package io.github.deeplycoffee.mutsumi.data

import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.LocalDate

internal enum class Window(val count: Int) {
    MONTH(3), WEEK(4), DAY(7);

    fun matches(cycle: Cycle) = when (this) {
        MONTH -> cycle == Cycle.MONTH
        WEEK -> cycle == Cycle.WEEK || cycle == Cycle.REPEAT
        DAY -> cycle == Cycle.WORKDAY || cycle == Cycle.WEEKEND
    }

    fun span(day: LocalDate, calendar: BillingCalendar) = when (this) {
        MONTH -> calendar.periodOf(day)
        WEEK -> Span.week(day)
        DAY -> Span(day)
    }
}

internal data class HistoryMean(val minor: Long, val samples: Int)

internal fun Snapshot.meanBalance(category: String, window: Window, day: LocalDate): HistoryMean? {
    var cursor = day
    val balances = List(window.count) {
        cursor = window.span(cursor, calendar).start.minusDays(1)
        budgets(cursor).firstOrNull { it.category == category && window.matches(it.cycle) }?.left
    }.filterNotNull()
    if (balances.isEmpty()) return null
    return HistoryMean((balances.sumOf { it.toBigInteger() } / balances.size.toBigInteger()).toLong(), balances.size)
}

internal fun Snapshot.lastWeek(category: String, day: LocalDate) = List(7) { index ->
    val date = day.minusDays(6L - index)
    Spend(date, category, spend.usage(Span(date), category))
}

internal fun Snapshot.otherSpend(span: Span, pinned: List<String>) =
    spend.filterNot { it.category in pinned }.usage(span)

internal fun Snapshot.otherShare(span: Span, pinned: List<String>): Int {
    val other = otherSpend(span,pinned)
    return categoryPercentages(listOf(other) + pinned.map { spend.usage(span,it) }).first()
}

internal fun DailyGuide.freeBalance(remaining: Long) = (remaining.coerceAtLeast(0) - reserved).coerceAtLeast(0)

internal data class TodayFigures(val spent: Long, val available: Long?, val estimated: Boolean)

internal fun Snapshot.todayFigures(day: LocalDate, totals: MonthlyTotals, guide: DailyGuide): TodayFigures {
    val spent = spend.usage(Span(day))
    val free = totals.remaining?.let(guide::freeBalance)
    val daily = guide.daily
    val available = when {
        daily != null -> daily.coerceIn(0, free ?: Long.MAX_VALUE)
        free == null -> null
        else -> {
            val opening = totals.limit!!.toBigInteger() - totals.expense.toBigInteger() +
                spent.toBigInteger() - guide.reserved.toBigInteger()
            val target = opening.max(java.math.BigInteger.ZERO) / guide.days.toBigInteger()
            (target - spent.toBigInteger()).coerceIn(java.math.BigInteger.ZERO, free.toBigInteger()).toLong()
        }
    }
    return TodayFigures(spent, available, daily == null)
}
