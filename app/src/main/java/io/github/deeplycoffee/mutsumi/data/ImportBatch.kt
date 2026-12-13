package io.github.deeplycoffee.mutsumi.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.withTransaction

@Entity(tableName = "quick_template")
data class QuickTemplate(@PrimaryKey val name: String, val income: Boolean, val account: String,
    val category: String?, val amount: String) {
    init {
        require(name.isNotBlank() && name.length <= 16)
        if (amount.isNotEmpty()) io.github.deeplycoffee.mutsumi.ledger.Money.parse(amount)
    }
}

data class ImportBatch(val batch: String, val time: Long, val size: Int)

// Only withdraw entries owned by this import. Preserve edited, merged and refunded rows.
suspend fun BookDatabase.undoBatch(batch: String) = withTransaction {
    val queue = inbox()
    val rows = queue.batchRows(batch)
    val pending = rows.filter { it.state == "待确认" && it.revision == 0 }
    pending.chunked(400).forEach { part ->
        val ids = part.map { it.id }
        queue.dropLinks(ids)
        queue.dropPending(ids)
    }
    var removed = pending.size
    for (row in rows) {
        if (row.revision != 1) continue
        if (row.state != "已合并") {
            if (row.state !in listOf("已确认", "分别保留")) continue
            val entry = row.entryId?.let { entries().find(it) } ?: continue
            if (entry.category != row.category || entry.voided) continue
        }
        if (!undo(row)) continue
        queue.dropLinks(listOf(row.id))
        // Keep the decision trail and free the order for a later re-import.
        queue.update(requireNotNull(queue.find(row.id)).copy(batch = null, state = "已撤销导入",
            visible = false, merchant = null, orderId = null))
        removed++
    }
    removed
}
