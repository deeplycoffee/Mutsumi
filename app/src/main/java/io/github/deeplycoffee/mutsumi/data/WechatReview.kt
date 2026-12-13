package io.github.deeplycoffee.mutsumi.data

import androidx.room.withTransaction
import io.github.deeplycoffee.mutsumi.capture.Payment
import io.github.deeplycoffee.mutsumi.capture.SheetPreview
import java.time.Instant
import java.time.ZoneId

enum class ImportStatus { NEW, POSSIBLE, KNOWN }
data class ImportLine(val payment: Payment, val status: ImportStatus, val category: String?)

data class WechatReview(val sheet: SheetPreview, val lines: List<ImportLine>) {
    // Positive amounts only. Reject an overflowing file before any subset reaches the UI.
    init { lines.fold(0L) { sum, line -> Math.addExact(sum, requireNotNull(line.payment.minor)) } }

    val dates = lines.map { it.payment.localDate() }.let {
        if (it.isEmpty()) "无匹配支出" else "${it.minOrNull()} 至 ${it.maxOrNull()}"
    }
    val fresh = lines.filter { it.status == ImportStatus.NEW }
    val possible = lines.count { it.status == ImportStatus.POSSIBLE }
    val known = lines.count { it.status == ImportStatus.KNOWN } + sheet.duplicates

    fun summary(selected: Set<String>, overrides: Map<String, String?>): ImportSummary {
        val included = selected.ifEmpty { fresh.map { it.payment.id }.toSet() }
        val amounts = distribution(included, overrides)
        return ImportSummary(amounts, amounts.values.sum())
    }

    fun distribution(selected: Set<String>, overrides: Map<String, String?>): Map<String?, Long> {
        val sums = mutableMapOf<String?, Long>()
        for (line in lines) {
            val id = line.payment.id
            if (id !in selected || line.status == ImportStatus.KNOWN) continue
            val key = overrides.getOrDefault(id, line.category)
            sums[key] = Math.addExact(sums[key] ?: 0L, requireNotNull(line.payment.minor))
        }
        return sums
    }
}

data class ImportSummary(val amounts: Map<String?, Long>, val total: Long)

private fun Payment.localDate() = Instant.ofEpochMilli(time).atZone(ZoneId.of(zone)).toLocalDate()

suspend fun BookDatabase.previewWechat(sheet: SheetPreview) = withTransaction {
    val rows = sheet.payments.map { payment ->
        val status = when {
            inbox().byOrder(payment.id) != null -> ImportStatus.KNOWN
            inbox().possibleExpense(requireNotNull(payment.minor), payment.time, payment.localDate().toString()) ->
                ImportStatus.POSSIBLE
            else -> ImportStatus.NEW
        }
        ImportLine(payment, status, suggestedCategory(payment.merchant))
    }
    WechatReview(sheet, rows)
}

suspend fun BookDatabase.queueWechat(lines: List<ImportLine>, overrides: Map<String, String?>) = withTransaction {
    var added = 0
    for (line in lines) {
        val payment = line.payment
        if (line.status == ImportStatus.KNOWN || inbox().byOrder(payment.id) != null) continue
        val row = receive(payment) ?: continue
        if (payment.id in overrides) {
            val category = overrides[payment.id]
            if (category != null) require(choices().find(category)?.let { !it.archived && it.type == Group.EXPENSE } == true)
            inbox().update(row.copy(category = category))
        }
        added++
    }
    added
}
