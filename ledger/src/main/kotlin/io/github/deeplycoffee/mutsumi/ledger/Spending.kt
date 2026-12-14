package io.github.deeplycoffee.mutsumi.ledger

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class Period { WEEK, MONTH, QUARTER, YEAR, CUSTOM }

// Distribute leftover points by largest remainder. Ties retain the chart order.
fun categoryPercentages(amounts: List<Long>): List<Int> {
    val weights = amounts.map { it.coerceAtLeast(0).toBigInteger() }
    val total = weights.sumOf { it }
    if (total.signum() == 0) return List(amounts.size) { 0 }
    val shares = weights.map { (it * 100.toBigInteger()).divideAndRemainder(total) }
    val result = shares.map { it[0].toInt() }.toMutableList()
    val remaining = 100 - result.sum()
    shares.indices.sortedByDescending { shares[it][1] }.take(remaining).forEach { result[it]++ }
    return result
}

data class Span(val start: LocalDate, val end: LocalDate = start) {
    init { require(start <= end) }
    val days get() = ChronoUnit.DAYS.between(start, end).toInt() + 1
    operator fun contains(day: LocalDate) = day >= start && day <= end
    fun shift(period: Period, delta: Long): Span = when (period) {
        Period.WEEK, Period.CUSTOM -> Span(start.plusDays(days * delta), end.plusDays(days * delta))
        Period.MONTH -> month(start.plusMonths(delta))
        Period.QUARTER -> quarter(start.plusMonths(3 * delta))
        Period.YEAR -> year(start.plusYears(delta))
    }
    companion object {
        fun week(day: LocalDate): Span {
            val monday = day.minusDays(day.dayOfWeek.value - 1L)
            return Span(monday, monday.plusDays(6))
        }
        fun month(day: LocalDate) = Span(day.withDayOfMonth(1), YearMonth.from(day).atEndOfMonth())
        fun quarter(day: LocalDate): Span {
            val first = day.withDayOfMonth(1).minusMonths((day.monthValue - 1L) % 3)
            return Span(first, first.plusMonths(3).minusDays(1))
        }
        fun year(day: LocalDate) = Span(day.withDayOfYear(1), day.withDayOfYear(day.lengthOfYear()))
    }
}

enum class Cycle { MONTH, WORKDAY, WEEKEND, WEEK, REPEAT, CALENDAR }

data class Spend(val day: LocalDate, val category: String, val minor: Long)

data class Allowance(val cycle: Cycle, val category: String, val span: Span, val cap: Long, val used: Long) {
    val left = Math.subtractExact(cap, used)
    val remainingPercent get() = percentOf(left,cap)
    val pressure = if (cap > 0) used.toDouble() / cap else if (used > 0) Double.POSITIVE_INFINITY else 0.0
    val fraction get() = pressure.coerceIn(0.0, 1.0).toFloat()
}

fun List<Spend>.usage(span: Span, category: String = ""): Long =
    fold(0L) { sum, item ->
        if (item.day in span && (category.isEmpty() || category == item.category))
            Math.addExact(sum, item.minor) else sum
    }

fun List<Spend>.pace(span: Span, today: LocalDate, category: String = ""): List<Long> {
    val daily = filter { it.day in span && (category.isEmpty() || category == it.category) }
        .groupingBy { it.day }.fold(0L) { sum, item -> Math.addExact(sum, item.minor) }
    var sum = 0L
    return (0 until span.days).map { span.start.plusDays(it.toLong()) }.takeWhile { it <= today }
        .map { sum = Math.addExact(sum, daily[it] ?: 0L); sum }
}
