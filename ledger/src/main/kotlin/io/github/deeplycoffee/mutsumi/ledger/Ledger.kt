package io.github.deeplycoffee.mutsumi.ledger

enum class Kind { EXPENSE, INCOME, TRANSFER, REFUND }
enum class Role { ACCOUNT, EXPENSE, INCOME }

data class Request(
    val id: String,
    val kind: Kind,
    val amount: Money,
    val account: String = "cash",
    val destination: String? = null,
    val originalId: String? = null
)

data class Posting(val role: Role, val minor: Long, val account: String? = null)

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
        require((request.kind == Kind.TRANSFER) == (request.destination != null))
        require((request.kind == Kind.REFUND) == (request.originalId != null))
        val units = request.amount.minor
        val debit = Posting(Role.ACCOUNT, -units, request.account)
        val credit = Posting(Role.ACCOUNT, units, request.account)
        return when (request.kind) {
            Kind.EXPENSE -> listOf(debit, Posting(Role.EXPENSE, units))
            Kind.INCOME -> listOf(credit, Posting(Role.INCOME, units))
            Kind.TRANSFER -> {
                require(!request.destination.isNullOrBlank() && request.destination != request.account)
                listOf(debit, Posting(Role.ACCOUNT, units, request.destination))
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
