package io.github.deeplycoffee.mutsumi.data

import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.LocalDate

data class Segment(val key: String, val rows: List<Line>) {
    val purchases by lazy { rows.filter { it.entry.kind == Kind.EXPENSE } }
    val averagePurchase: Long? get() = if (purchases.isEmpty()) null else
        (purchases.sumOf { it.amount.toBigInteger() } / purchases.size.toBigInteger()).toLong()
    val amount = rows.fold(0L) { total, line -> Math.addExact(total, line.amount) }
}

data class Breakdown(val span: Span, val rows: List<Line>) {
    val expenses = rows.filter { it.role == Role.EXPENSE }
    val incomes = rows.filter { it.role == Role.INCOME }
    val expense = Segment("", expenses).amount
    val income = Segment("", incomes).amount
    val days = expenses.groupBy { it.date }.mapValues { Segment(it.key.toString(), it.value) }
    val categories = rank { it.groupId }
    val percentages = categoryPercentages(categories.map { it.amount })
    val merchants = rank { it.shop ?: "" }.sortedBy { it.key.isEmpty() }
    fun comparison(previous: Breakdown, currency: String = "CNY"): String {
        if (previous.expenses.isEmpty()) return "上期无记录"
        val delta = expense.toBigDecimal().subtract(previous.expense.toBigDecimal()).movePointLeft(2)
        return "较上期 " + (if (delta.signum() > 0) "+" else "") + delta.toPlainString() + if (currency == "CNY") " 元" else " $currency"
    }

    val positive = categories.filter { it.amount > 0 }.sumOf { it.amount }

    private fun rank(group: (Line) -> String) = expenses.groupBy(group)
        .map { Segment(it.key, it.value) }.sortedByDescending { it.amount }
}

fun Snapshot.breakdown(span: Span) = Breakdown(span, rows.filter { it.date in span })

fun Snapshot.details(limit: Allowance) = rows.filter {
    it.role == Role.EXPENSE && it.date in limit.span && (limit.category.isEmpty() || it.groupId == limit.category)
}

data class DailyGuide(
    val reserved: Long, val days: Int, val average: Long?, val daily: Long?,
    val warning: Allowance?, val earlyDays: Int
)

fun Snapshot.guide(day: LocalDate, bills: List<Recurring>): DailyGuide {
    val period = calendar.periodOf(day)
    val days = Span(day,period.end).days
    val limits = budgets(day)
    val month = limits.find { it.category.isEmpty() && it.cycle == Cycle.MONTH }
    val daily = limits.find { it.category.isEmpty() && it.span.days == 1 }
    val warning = limits.filter { it.pressure >= .8 }.maxByOrNull { it.pressure }
    var reserved = 0L
    for (bill in bills) {
        if (bill.income) continue
        var next = bill
        while (next.date <= period.end) {
            if (next.date in period) reserved += next.minor.coerceAtMost(Long.MAX_VALUE - reserved)
            next = next.next()
        }
    }
    val available = month?.let { (it.left.coerceAtLeast(0) - reserved).coerceAtLeast(0) }
    val elapsed = period.days - days + 1
    val early = if (month != null && month.used > 0 && month.left > 0 && elapsed >= 3) {
        val fundedDays = (month.cap.toDouble() / month.used * elapsed).toInt()
        (period.days - fundedDays).coerceAtLeast(0)
    } else 0
    return DailyGuide(reserved,days,available?.div(days),daily?.left,warning,early)
}

// Only monthly category caps are additive. All spending counts against the home envelope.
fun List<Allowance>.combined(expense: Long): MonthlyTotals? {
    val caps = filter { it.cycle == Cycle.MONTH && it.category.isNotEmpty() }
    if (caps.isEmpty()) return null
    return try {
        val total = caps.fold(0L) { sum, item -> Math.addExact(sum,item.cap) }
        Math.subtractExact(total,expense)
        MonthlyTotals(expense,0,total,explicitZero = total == 0L)
    } catch (_: ArithmeticException) { null }
}

fun Snapshot.todayFor(limit: Allowance, day: LocalDate): Pair<Long,Long> {
    val spent = spend.usage(Span(day), limit.category)
    return spent to limit.left.coerceAtLeast(0).div(Span(day,limit.span.end).days)
}

internal data class DailyPace(val date: LocalDate, val spent: Long, val available: Long, val average: Long)

// Reconstruct each day's opening allowance, then deduct that day's net expense once.
internal fun Snapshot.pace(limit: Allowance, through: LocalDate): List<DailyPace> {
    val end = minOf(through,limit.span.end)
    if (end < limit.span.start) return emptyList()
    val first = maxOf(limit.span.start,end.minusDays(6))
    val amounts = spend.filter { it.category == limit.category && it.day in limit.span && it.day <= end }
        .groupBy { it.day }.mapValues { (_,items) -> items.sumOf { it.minor.toBigInteger() } }
    var balance = limit.cap.toBigInteger() - amounts.filterKeys { it < first }.values.sumOf { it }
    fun money(n: java.math.BigInteger) = n.coerceIn(Long.MIN_VALUE.toBigInteger(),Long.MAX_VALUE.toBigInteger()).toLong()
    return List(Span(first,end).days) { i ->
        val date = first.plusDays(i.toLong())
        val spent = amounts[date] ?: java.math.BigInteger.ZERO
        val days = Span(date,limit.span.end).days.toBigInteger()
        val target = balance.max(java.math.BigInteger.ZERO) / days
        balance -= spent
        val left = balance.max(java.math.BigInteger.ZERO)
        DailyPace(date,money(spent),money((target - spent).coerceIn(java.math.BigInteger.ZERO,left)),money(left / days))
    }
}
