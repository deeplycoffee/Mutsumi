package io.github.deeplycoffee.mutsumi.feature.entry

import io.github.deeplycoffee.mutsumi.data.Choice
import io.github.deeplycoffee.mutsumi.data.Group
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.LocalDate
import java.util.UUID

data class Draft(
    val kind: Kind = Kind.EXPENSE,
    val account: String = "cash",
    val target: String? = null,
    val category: String? = null,
    val date: LocalDate = LocalDate.now(),
    val note: String = "",
    val fee: String = "",
    val targetCurrency: String? = null,
    val received: String = ""
) {
    fun sources(items: List<Choice>) = items.filter {
        !it.archived && it.type.account && (kind != Kind.REPAYMENT || it.type == Group.ACCOUNT)
    }

    fun destinations(items: List<Choice>) = items.filter {
        !it.archived && it.type.account && it.id != account && (kind != Kind.REPAYMENT || it.type == Group.CREDIT)
    }

    fun select(next: Kind, items: List<Choice>): Draft {
        if (kind == next) return this
        val draft = copy(kind = next, category = null, fee = "", target = null, targetCurrency = null, received = "")
        val sources = draft.sources(items)
        val from = draft.copy(account = sources.find { it.id == account }?.id ?: "cash")
        return if (next.movesFunds) from.copy(target = from.destinations(items).firstOrNull()?.id) else from
    }

    fun request(money: Money): Request {
        require(fee.length <= 22)
        val cost = if (fee.isBlank() || fee.matches(Regex("0+([.]0{1,2})?"))) 0L else Money.parse(fee,money.currency).minor
        require(cost <= Long.MAX_VALUE - money.minor)
        return Request(UUID.randomUUID().toString(), kind, money, account, target,
            category = category, note = note.trim(), date = date, fee = cost, received = targetCurrency?.let { Money.parse(received,it) })
    }
}
