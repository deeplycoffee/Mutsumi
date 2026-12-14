package io.github.deeplycoffee.mutsumi.ledger

import java.math.BigDecimal
import java.math.RoundingMode

data class MonthlyTotals(val expense: Long, val income: Long, val limit: Long?, val explicitZero: Boolean = false) {
    init {
        require(limit == null || limit > 0 || (limit == 0L && explicitZero))
        // Reject totals outside the supported range before they reach a rendering callback.
        if (expense < 0) {
            require(income <= Long.MAX_VALUE + expense)
            require(limit == null || limit <= Long.MAX_VALUE + expense)
        }
    }

    val surplus get() = Math.subtractExact(income, expense)
    val remaining get() = limit?.let { Math.subtractExact(it, expense) }

    // Only the visual meter is capped. A refund can make net expenditure negative.
    val fraction get() = limit?.let { if (it == 0L) return if (expense > 0) 1f else 0f
        (expense.toDouble() / it).coerceIn(0.0, 1.0).toFloat() }
    val usedPercent get() = percentOf(expense,limit)
    val remainingPercent get() = remaining?.let { percentOf(it,limit) }
}

internal fun percentOf(amount: Long, cap: Long?) = cap?.takeIf { it > 0 }?.let {
    BigDecimal.valueOf(amount).movePointRight(2)
        .divide(BigDecimal.valueOf(it), 1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}
