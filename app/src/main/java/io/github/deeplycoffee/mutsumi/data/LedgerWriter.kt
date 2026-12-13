package io.github.deeplycoffee.mutsumi.data

import androidx.room.withTransaction
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ledger.Ledger
import io.github.deeplycoffee.mutsumi.ledger.Request
import java.time.ZonedDateTime

class LedgerWriter(
    private val db: BookDatabase,
    private val scope: BookScope? = null,
    private val clock: () -> ZonedDateTime = { ZonedDateTime.now() }
) {
    private val book get() = scope?.book ?: "personal"
    private fun owns(row: EntryRow) = row.book == book && (scope == null || row.currency == scope.currency)

    suspend fun save(request: Request): Boolean = db.withTransaction {
        scope?.let {
            db.checkActive(it)
            require(request.amount.currency == it.currency)
        }
        val entries = db.entries()
        val existing = entries.find(request.id)
        val original = request.originalId?.let { entries.find(it) }
        require(existing == null || owns(existing) && !existing.incoming)
        val received = request.received
        if (received != null) require(received.currency in currencies && request.amount.currency in currencies)
        require(original == null || owns(original))
        val lines = Ledger.plan(
            request,
            existing = existing?.request(),
            original = original?.request(),
            refunded = original?.let { entries.refunded(it.id) } ?: 0
        )
        if (lines.isEmpty()) return@withTransaction false
        require(original?.voided != true)
        if (request.kind != Kind.REFUND) {
            db.choices().validate(request)
        }
        val now = clock()
        val row = EntryRow(
            request.id, request.kind, request.amount.minor, request.amount.currency,
            request.account, request.destination, request.originalId,
            now.toInstant().toEpochMilli(), now.zone.id, (request.date ?: now.toLocalDate()).toString(),
            book = book, category = request.category, note = request.note, fee = request.fee, dated = request.date != null,
            peerId = received?.let { "fx-${request.id}" }, peerCurrency = received?.currency, peerMinor = received?.minor
        )
        entries.insert(row)
        if (received != null) {
            entries.insert(row.copy(id = requireNotNull(row.peerId), currency = received.currency, minor = received.minor,
                peerId = row.id, peerCurrency = row.currency, peerMinor = row.minor, fee = 0, incoming = true))
        }
        entries.insert(lines.mapIndexed { index, line ->
            val id = if (line.currency == null) row.id else requireNotNull(row.peerId)
            PostingRow(id, index, line.role, line.account, line.minor)
        })
        true
    }

    internal suspend fun replaceNote(id: String, expected: String, note: String): Boolean = db.withTransaction {
        val entry = db.entries().find(id) ?: return@withTransaction false
        if (entry.note != expected || entry.voided || !owns(entry) || note.length > 160)
            return@withTransaction false
        db.entries().update(listOf(entry.copy(note = note)))
        true
    }

    suspend fun recategorize(before: List<EntryRow>, category: String?): List<EntryRow> = db.withTransaction {
        require(before.isNotEmpty())
        val kind = before.first().kind
        require(kind == Kind.INCOME || kind == Kind.EXPENSE)
        require(before.all { it.kind == kind && !it.voided && owns(it) })
        if (category != null) {
            val choice = requireNotNull(db.choices().find(category))
            require(!choice.archived && choice.type == if (kind == Kind.INCOME) Group.INCOME else Group.EXPENSE)
        }
        val after = before.map { it.copy(category = category) }
        replaceCategories(before, after)
        after
    }

    suspend fun replaceCategories(expected: List<EntryRow>, target: List<EntryRow>) = db.withTransaction {
        require(expected.size == target.size && expected.isNotEmpty())
        val current = selectedRows(expected.map { it.id }).associateBy { it.id }
        require(current.size == expected.size)
        expected.forEachIndexed { index, row ->
            require(current[row.id] == row && !row.voided && owns(row))
            require(row.kind == Kind.EXPENSE || row.kind == Kind.INCOME)
            require(target[index].copy(category = row.category) == row)
        }
        db.entries().update(target)
    }

    suspend fun selectedRows(ids: List<String>): List<EntryRow> {
        scope?.let { db.checkActive(it) }
        return ids.distinct().chunked(400).flatMap { db.entries().findAll(it) }.filter(::owns)
    }

    suspend fun void(ids: List<String>): Boolean = setVoided(ids, expected = false, voided = true)

    suspend fun restore(ids: List<String>): Boolean = setVoided(ids, expected = true, voided = false)

    private suspend fun setVoided(ids: List<String>, expected: Boolean, voided: Boolean): Boolean =
        db.withTransaction {
            val selected = ids.distinct()
            if (selected.isEmpty()) return@withTransaction false
            val entries = db.entries()
            val rows = selectedRows(selected)
            if (rows.size != selected.size || rows.any { !owns(it) || it.voided != expected }) {
                return@withTransaction false
            }

            val selectedIds = selected.toSet()
            if (voided) {
                for (row in rows.filter { it.kind != Kind.REFUND }) {
                    if (entries.activeRefundIds(row.id).any { it !in selectedIds }) return@withTransaction false
                }
            } else {
                for (id in selected) if (db.inbox().withdrawn(id)) return@withTransaction false
                val refunds = rows.filter { it.kind == Kind.REFUND }.groupBy { it.originalId }
                for ((id, group) in refunds) {
                    val original = id?.let { entries.find(it) } ?: return@withTransaction false
                    if (original.voided && original.id !in selectedIds) return@withTransaction false
                    var remaining = original.minor - entries.refunded(original.id)
                    for (refund in group) {
                        if (refund.minor > remaining) return@withTransaction false
                        remaining -= refund.minor
                    }
                }
            }

            val linked = rows.mapNotNull { it.peerId }.chunked(400).flatMap { entries.findAll(it) }.associateBy { it.id }
            for (row in rows) {
                val peer = linked[row.peerId ?: continue] ?: return@withTransaction false
                if (peer.peerId != row.id || peer.book != row.book || peer.currency != row.peerCurrency ||
                    peer.voided != expected || peer.incoming == row.incoming) return@withTransaction false
            }
            entries.update((rows + linked.values).distinctBy { it.id }.map { it.copy(voided = voided) })
            true
        }
}
