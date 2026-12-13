package io.github.deeplycoffee.mutsumi.data

import androidx.room.withTransaction
import io.github.deeplycoffee.mutsumi.capture.Payment
import io.github.deeplycoffee.mutsumi.capture.SheetPreview
import io.github.deeplycoffee.mutsumi.capture.Source
import io.github.deeplycoffee.mutsumi.capture.suggest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import java.util.UUID
import java.time.Instant
import java.time.LocalDate
import io.github.deeplycoffee.mutsumi.ledger.Money
import java.time.ZoneId

enum class ImportStatus { NEW, POSSIBLE, KNOWN }
data class ImportLine(val payment: Payment, val status: ImportStatus, val category: String?)

fun SheetPreview.correct(payment: Payment, day: LocalDate, value: String): SheetPreview {
    val instant = Instant.ofEpochMilli(payment.time).atZone(ZoneId.of(payment.zone))
    val edited = payment.copy(time = day.atTime(instant.toLocalTime()).atZone(instant.zone).toInstant().toEpochMilli(),
        minor = Money.parse(value).minor)
    return copy(payments = payments.map { if (it.id == edited.id) edited else it })
}

data class WechatReview(val sheet: SheetPreview, val lines: List<ImportLine>) {
    // Positive amounts only. Reject an overflowing file before any subset reaches the UI.
    init { lines.fold(0L) { sum, line -> Math.addExact(sum, requireNotNull(line.payment.minor)) } }

    val dates = lines.map { it.payment.localDate() }.let {
        if (it.isEmpty()) "无匹配记录" else "${it.minOrNull()} 至 ${it.maxOrNull()}"
    }
    val fresh = lines.filter { it.status == ImportStatus.NEW }
    val possible = lines.count { it.status == ImportStatus.POSSIBLE }
    val known = lines.count { it.status == ImportStatus.KNOWN } + sheet.duplicates

    fun summary(selected: Set<String>, overrides: Map<String, String?>): ImportSummary {
        val included = selected.ifEmpty { fresh.map { it.payment.id }.toSet() }
        val amounts = distribution(included, overrides)
        val income = lines.filter { it.payment.income && it.payment.id in included && it.status != ImportStatus.KNOWN }
            .sumOf { requireNotNull(it.payment.minor) }
        val refunds = lines.filter { it.payment.refund && it.payment.id in included && it.status != ImportStatus.KNOWN }
            .sumOf { requireNotNull(it.payment.minor) }
        return ImportSummary(amounts, amounts.values.sum(), income, refunds)
    }

    fun distribution(selected: Set<String>, overrides: Map<String, String?>): Map<String?, Long> {
        val sums = mutableMapOf<String?, Long>()
        for (line in lines) {
            val id = line.payment.id
            if (line.payment.income || line.payment.refund || id !in selected || line.status == ImportStatus.KNOWN) continue
            val key = overrides.getOrDefault(id, line.category)
            sums[key] = Math.addExact(sums[key] ?: 0L, requireNotNull(line.payment.minor))
        }
        return sums
    }
}

data class ImportSummary(val amounts: Map<String?, Long>, val total: Long, val income: Long, val refunds: Long) {
    val net = income + refunds - total
}

private fun Payment.localDate() = Instant.ofEpochMilli(time).atZone(ZoneId.of(zone)).toLocalDate()

data class Nearby(val minor: Long, val time: Long, val day: String?, val source: Source?,
    val orderId: String?, val income: Boolean, val refund: Boolean)

private suspend fun Inbox.knownOrders(ids: List<String>) = ids.chunked(400).flatMap { existing(it) }.toSet()

suspend fun BookDatabase.previewWechat(sheet: SheetPreview) = withTransaction {
    val payments = sheet.payments
    if (payments.isEmpty()) return@withTransaction WechatReview(sheet, emptyList())
    val known = inbox().knownOrders(payments.map { it.id })
    val first = payments.minBy { it.time }
    val last = payments.maxBy { it.time }
    val nearby = inbox().nearby(first.time - 120000, last.time + 120000,
        first.localDate().toString(), last.localDate().toString()).groupBy { it.minor }
    val rules = inbox().rules().first().associate { it.merchant to it.category }
    val active = choices().observe().first().filter { !it.archived && it.type == Group.EXPENSE }.map { it.id }.toSet()
    val seen = mutableSetOf<Triple<Long, Long?, String?>>()
    val rows = payments.map { payment ->
        coroutineContext.ensureActive()
        val duplicate = !seen.add(Triple(payment.time, payment.minor, payment.merchant))
        val status = when {
            payment.id in known -> ImportStatus.KNOWN
            (duplicate && payment.source == Source.File) || nearby[payment.minor].orEmpty().any {
                it.income == payment.income && it.refund == payment.refund &&
                    (it.source != payment.source || it.orderId == null || payment.source == Source.File) &&
                    (it.time in payment.time - 120000..payment.time + 120000 || it.day == payment.localDate().toString())
            } -> ImportStatus.POSSIBLE
            else -> ImportStatus.NEW
        }
        val category = rules[payment.merchant] ?: suggest(payment.merchant)
        ImportLine(payment, status, category?.takeIf { !payment.income && !payment.refund && it in active })
    }
    WechatReview(sheet, rows)
}

suspend fun BookDatabase.queueWechat(lines: List<ImportLine>, overrides: Map<String, String?>,
    account: String? = null, progress: (Int) -> Unit = {}) = withTransaction {
    val batch = UUID.randomUUID().toString()
    val now = System.currentTimeMillis()
    val active = choices().observe().first().filterNot { it.archived }.associateBy { it.id }
    if (account != null) require(active[account]?.type?.account == true)
    var added = 0
    lines.distinctBy { it.payment.id }.chunked(400).forEach { part ->
        coroutineContext.ensureActive()
        val ids = part.map { it.payment.id }
        val known = inbox().knownOrders(ids)
        val retired = inbox().retired(ids).toSet()
        val rows = part.mapNotNull { line ->
            val p = line.payment
            if (line.status == ImportStatus.KNOWN || p.id in known) return@mapNotNull null
            val category = overrides.getOrDefault(p.id, line.category)
            if (category != null) require(active[category]?.type == if (p.income) Group.INCOME else Group.EXPENSE)
            Candidate(if (p.id in retired) UUID.randomUUID().toString().replace("-", "") else p.id, p.source, p.time, p.zone, now,
                p.minor, p.merchant, p.version, category, refund = p.refund, orderId = requireNotNull(p.orderId),
                proposedAccount = account, batch = batch, income = p.income)
        }
        inbox().insertAll(rows)
        added += rows.size
        progress(added)
    }
    added
}
