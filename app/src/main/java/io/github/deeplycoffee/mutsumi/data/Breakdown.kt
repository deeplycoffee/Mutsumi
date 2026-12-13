package io.github.deeplycoffee.mutsumi.data

import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.LocalDate

data class Segment(val key: String, val rows: List<Line>) {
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

fun Snapshot.homeLimits(day: LocalDate): Pair<Long?, Allowance?> {
    val closest = budgets(day).filter { it.category.isNotEmpty() || it.span.days == 7 }
        .maxByOrNull { it.pressure }
    return dailyLeft(day) to closest
}
