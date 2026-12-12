package io.github.deeplycoffee.mutsumi.data

import androidx.room.withTransaction
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ledger.Ledger
import io.github.deeplycoffee.mutsumi.ledger.Request
import java.time.ZonedDateTime

class LedgerWriter(
    private val db: BookDatabase,
    private val clock: () -> ZonedDateTime = { ZonedDateTime.now() }
) {
    suspend fun save(request: Request): Boolean = db.withTransaction {
        val entries = db.entries()
        val existing = entries.find(request.id)
        val original = request.originalId?.let { entries.find(it) }
        require(existing == null || existing.book == "personal")
        require(original == null || original.book == "personal")
        val lines = Ledger.plan(
            request,
            existing = existing?.request(),
            original = original?.request(),
            refunded = original?.let { entries.refunded(it.id) } ?: 0
        )
        if (lines.isEmpty()) return@withTransaction false
        if (request.kind != Kind.REFUND) {
            db.choices().validate(request)
        }
        val now = clock()
        entries.insert(EntryRow(
            request.id, request.kind, request.amount.minor, request.amount.currency,
            request.account, request.destination, request.originalId,
            now.toInstant().toEpochMilli(), now.zone.id, (request.date ?: now.toLocalDate()).toString(),
            category = request.category, note = request.note, fee = request.fee, dated = request.date != null
        ))
        entries.insert(lines.mapIndexed { index, line ->
            PostingRow(request.id, index, line.role, line.account, line.minor)
        })
        true
    }
}
