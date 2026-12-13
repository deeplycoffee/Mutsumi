package io.github.deeplycoffee.mutsumi.ledger

enum class Kind { EXPENSE, INCOME, TRANSFER, REFUND, REPAYMENT;
    val movesFunds get() = this == TRANSFER || this == REPAYMENT
}
enum class Role { ACCOUNT, EXPENSE, INCOME }

data class Request(
    val id: String,
    val kind: Kind,
    val amount: Money,
    val account: String = "cash",
    val destination: String? = null,
    val originalId: String? = null,
    val category: String? = null,
    val note: String = "",
    val date: java.time.LocalDate? = null,
    val fee: Long = 0,
    val received: Money? = null
)

data class Posting(val role: Role, val minor: Long, val account: String? = null, val currency: String? = null)

object Ledger {
    // The caller reads all three facts and commits the plan in one transaction.
    fun plan(
        request: Request,
        existing: Request? = null,
        original: Request? = null,
        refunded: Long = 0
    ): List<Posting> {
        require(request.id.isNotBlank() && request.account.isNotBlank())
        if (existing != null) {
            require(existing == request) { "请求标识已用于不同交易" }
            return emptyList()
        }
        require(request.kind.movesFunds == (request.destination != null))
        require(request.fee >= 0 && (request.kind.movesFunds || request.fee == 0L))
        require(request.category == null || request.kind == Kind.EXPENSE || request.kind == Kind.INCOME)
        require(request.note.length <= 160)
        require((request.kind == Kind.REFUND) == (request.originalId != null))
        request.received?.let { require(request.kind == Kind.TRANSFER && it.currency != request.amount.currency) }
        val units = request.amount.minor
        val debit = Posting(Role.ACCOUNT, -units, request.account)
        val credit = Posting(Role.ACCOUNT, units, request.account)
        return when (request.kind) {
            Kind.EXPENSE -> listOf(debit, Posting(Role.EXPENSE, units))
            Kind.INCOME -> listOf(credit, Posting(Role.INCOME, units))
            Kind.TRANSFER, Kind.REPAYMENT -> {
                require(!request.destination.isNullOrBlank() && request.destination != request.account)
                require(units <= Long.MAX_VALUE - request.fee)
                buildList {
                    add(debit)
                    add(Posting(Role.ACCOUNT, request.received?.minor ?: units, request.destination, request.received?.currency))
                    if (request.fee > 0) {
                        add(Posting(Role.ACCOUNT, -request.fee, request.account))
                        add(Posting(Role.EXPENSE, request.fee))
                    }
                }
            }
            Kind.REFUND -> {
                require(original != null && original.kind == Kind.EXPENSE)
                require(original.id == request.originalId && original.id != request.id)
                require(original.amount.currency == request.amount.currency && original.account == request.account)
                require(refunded in 0..original.amount.minor && units <= original.amount.minor - refunded)
                listOf(credit, Posting(Role.EXPENSE, -units))
            }
        }
    }
}
