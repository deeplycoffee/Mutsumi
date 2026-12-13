package io.github.deeplycoffee.mutsumi.data

import androidx.room.withTransaction
import io.github.deeplycoffee.mutsumi.capture.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.*

val Candidate.localTime: ZonedDateTime
    get() = Instant.ofEpochMilli(time).atZone(ZoneId.of(zone))

// Preserve the v5 identity when an update supplies a previously missing order number.
suspend fun BookDatabase.receive(payment: Payment, now: Long = System.currentTimeMillis()): Candidate? = withTransaction {
    val queue = inbox()
    queue.clear(now - RETENTION)
    val exact = payment.orderId?.let { queue.byOrder(it) }
    val old = exact ?: queue.byEvent(payment.eventId)?.takeIf {
        it.orderId == null || payment.orderId == null || it.orderId == payment.orderId
    }
    if (old != null) {
        queue.link(EventLink(payment.eventId, old.id))
        val bound = old.copy(orderId = old.orderId ?: payment.orderId)
        val updated = if (old.state != "待确认") bound else bound.copy(
            minor = old.minor ?: payment.minor, merchant = old.merchant ?: payment.merchant)
        if (old != updated) {
            queue.update(updated)
            if (updated.state == "待确认" && updated.revision == 0) matchBill(updated)
        }
        return@withTransaction null
    }
    val category = suggestedCategory(payment.merchant)
    val id = if (payment.orderId != null && queue.retired(listOf(payment.id)).isNotEmpty())
        java.util.UUID.randomUUID().toString().replace("-", "") else payment.id
    val row = Candidate(id, payment.source, payment.time, payment.zone, now,
        payment.minor, payment.merchant, payment.version, category, refund = payment.refund, orderId = payment.orderId)
    queue.link(EventLink(payment.eventId, row.id))
    check(queue.insert(row) != -1L)
    if (matchBill(row)) null else row
}

internal suspend fun BookDatabase.suggestedCategory(shop: String?): String? =
    shop?.let { inbox().category(it) ?: suggest(it) }?.takeIf { choices().find(it)?.archived == false }

private suspend fun Inbox.current(row: Candidate) = row.state == "待确认" && find(row.id) == row

private suspend fun Inbox.decide(row: Candidate, state: String, target: String? = null, action: String = state) {
    val next = row.copy(state = state, entryId = target, revision = row.revision + 1)
    update(next)
    log(Decision(row.id, next.revision, action, target ?: row.entryId))
}

internal fun EntryRow.canComplete(row: Candidate) = !row.merchant.isNullOrBlank() &&
    (note.isEmpty() || Source.entries.any { it.title == note })

private fun Candidate.completedNote(previous: String) =
    listOfNotNull(merchant, previous.takeIf { it.isNotEmpty() }).joinToString(" · ")

suspend fun BookDatabase.merge(row: Candidate, target: String, minor: Long? = row.minor, complete: Boolean = false) = withTransaction {
    val queue = inbox()
    if (!queue.current(row) || minor == null ||
        target !in queue.matchIds(row.id, minor)) return@withTransaction false
    val previous = if (complete) {
        val entry = entries().find(target) ?: return@withTransaction false
        if (!entry.canComplete(row) || !LedgerWriter(this).replaceNote(target, entry.note, row.completedNote(entry.note)))
            return@withTransaction false
        entry.note
    } else null
    queue.decide(row.copy(minor = minor, previousNote = previous), "已合并", target)
    true
}

suspend fun BookDatabase.resolve(row: Candidate, amount: Money?, account: String,
    category: String?, rememberShop: Boolean, originalId: String? = null,
    compared: List<String> = emptyList(), paired: Candidate? = null, enteredShop: String? = null) = withTransaction {
    val queue = inbox()
    if (!queue.current(row)) return@withTransaction false
    if (amount == null) {
        queue.decide(row, "已忽略")
        return@withTransaction true
    }
    require(amount.currency == "CNY")
    if (queue.matchIds(row.id, amount.minor) != compared) return@withTransaction false
    if (paired != null) {
        if (!queue.current(paired) || row.id == paired.id || row.refund || paired.refund || row.income != paired.income ||
            row.minor != amount.minor || paired.minor != amount.minor ||
            paired.time !in row.time - 120000..row.time + 120000 ||
            (row.source == paired.source && row.orderId != null && paired.orderId != null) ||
            (row.merchant != null && paired.merchant != null && row.merchant != paired.merchant)) return@withTransaction false
    }
    val manual = enteredShop?.trim()?.takeIf { it.isNotEmpty() }
    require(manual == null || (!row.refund && manual.length <= 80 && manual.none(Char::isISOControl)))
    val merchant = if (enteredShop == null) row.merchant ?: paired?.merchant else manual
    val note = listOfNotNull(merchant, row.source.title, paired?.source?.title).distinct().joinToString(" · ")
    val bill = if (row.refund || row.income || row.batch != null) null
        else dueExpense(row.localTime.toLocalDate().toString(),amount.minor,account,merchant)
    val id = bill?.request()?.id ?: "notice-${row.id}-${row.revision}"
    val request = if (row.refund) {
        val original = requireNotNull(originalId?.let { entries().find(it) })
        require(original.bookDate <= row.localTime.toLocalDate().toString())
        Request(id, Kind.REFUND, amount, original.account, originalId = original.id, note = note)
    } else Request(id, if (row.income) Kind.INCOME else Kind.EXPENSE, amount, account, category = category, note = note)
    check(LedgerWriter(this) { row.localTime }.save(request))
    queue.decide(row.copy(minor = amount.minor, merchant = merchant, category = category), if (compared.isEmpty()) "已确认" else "分别保留", id)
    if (bill != null) recurring().update(bill.next())
    if (paired != null) queue.decide(paired, "已合并", id)
    if (!row.refund && !row.income && rememberShop && merchant != null && category != null)
        queue.put(MerchantRule(merchant, category))
    true
}

suspend fun BookDatabase.undo(row: Candidate) = withTransaction {
    val queue = inbox()
    if (!row.visible || row.state == "待确认" || queue.find(row.id) != row) return@withTransaction false
    val ownsEntry = row.entryId != null && row.state != "已合并"
    if (ownsEntry) {
        val id = requireNotNull(row.entryId)
        if (queue.linked(id) != 1 || !LedgerWriter(this).void(listOf(id))) return@withTransaction false
    }
    if (row.previousNote != null && !LedgerWriter(this).replaceNote(requireNotNull(row.entryId),
            row.completedNote(row.previousNote), row.previousNote)) return@withTransaction false
    queue.decide(row.copy(previousNote = null), "待确认", action = if (ownsEntry) "撤回入账" else "撤回" + row.state)
    true
}
