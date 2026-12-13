package io.github.deeplycoffee.mutsumi.data

import io.github.deeplycoffee.mutsumi.ledger.BillingCalendar
import java.time.LocalDate
import java.time.YearMonth

data class AccountChange(val account: String, val day: String, val minor: Long)
data class Position(val balances: Map<String, Long>, val assets: Long, val owed: Long,
                    val trend: Map<YearMonth, Long>) {
    val net get() = trend.values.last()
}

// Dates before the chart are folded into the opening balance by the query.
internal fun List<AccountChange>.position(first: YearMonth, calendar: BillingCalendar, choices: List<Choice>): Position {
    val balances = mutableMapOf<String,Long>()
    val changes = groupBy { calendar.monthOf(LocalDate.parse(it.day)) }
    val trend = (0L..5L).associate { index ->
        val month = first.plusMonths(index)
        for (change in changes[month].orEmpty()) {
            balances[change.account] = Math.addExact(balances[change.account] ?: 0L,change.minor)
        }
        month to balances.values.fold(0L,Math::addExact)
    }
    val cards = choices.filter { it.type == Group.CREDIT }.map { it.id }.toSet()
    val debt = balances.filterKeys { it in cards }.values.filter { it < 0 }.fold(0L,Math::subtractExact)
    return Position(balances,Math.addExact(trend.values.last(),debt),debt,trend)
}
