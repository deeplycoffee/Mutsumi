package io.github.deeplycoffee.mutsumi.ledger

import java.math.BigDecimal
import java.util.Currency

data class Money(val minor: Long, val currency: String) {
    init {
        require(minor > 0)
        require(Currency.getInstance(currency).defaultFractionDigits >= 0)
    }

    fun decimal(): String = BigDecimal.valueOf(
        minor, Currency.getInstance(currency).defaultFractionDigits
    ).toPlainString()

    companion object {
        private val syntax = Regex("[0-9]{1,19}(?:[.][0-9]{1,4})?")

        fun parse(input: String, currency: String = "CNY"): Money {
            val value = input.trim()
            require(syntax.matches(value))
            val digits = Currency.getInstance(currency).defaultFractionDigits
            val decimal = BigDecimal(value)
            require(decimal.scale() <= digits)
            val units = decimal.movePointRight(digits)
            require(units <= BigDecimal.valueOf(Long.MAX_VALUE))
            return Money(units.longValueExact(), currency)
        }
    }
}
