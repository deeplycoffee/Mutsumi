package io.github.deeplycoffee.mutsumi.data

import androidx.room.withTransaction
import io.github.deeplycoffee.mutsumi.ledger.Ledger
import io.github.deeplycoffee.mutsumi.ledger.Request
import java.time.ZonedDateTime

class LedgerWriter(private val db: BookDatabase) {
    suspend fun save(request: Request): Boolean = db.withTransaction {
        val entries = db.entries()
        val original = request.originalId?.let { entries.find(it)?.request() }
        val lines = Ledger.plan(
            request,
            existing = entries.find(request.id)?.request(),
            original = original,
            refunded = original?.let { entries.refunded(it.id) } ?: 0
        )
        if (lines.isEmpty()) return@withTransaction false
        val now = ZonedDateTime.now()
        entries.insert(EntryRow(
            request.id, request.kind, request.amount.minor, request.amount.currency,
            request.account, request.destination, request.originalId,
            now.toInstant().toEpochMilli(), now.zone.id, now.toLocalDate().toString()
        ))
        entries.insert(lines.mapIndexed { index, line ->
            PostingRow(request.id, index, line.role, line.account, line.minor)
        })
        true
    }
}
