package io.github.deeplycoffee.mutsumi.data

import androidx.room.*
import io.github.deeplycoffee.mutsumi.capture.*
import io.github.deeplycoffee.mutsumi.ledger.*
import kotlinx.coroutines.flow.Flow
import java.time.*

@Entity(tableName = "candidate")
data class Candidate(
    @PrimaryKey val id: String, val source: Source, val time: Long, val zone: String,
    val received: Long, val minor: Long?, val merchant: String?, val version: Int,
    val category: String?, val state: String = "待确认", val entryId: String? = null,
    val visible: Boolean = true
)

@Entity(tableName = "merchant_rule")
data class MerchantRule(@PrimaryKey val merchant: String, val category: String)

@Dao
interface Inbox {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(row: Candidate): Long
    @Update suspend fun update(row: Candidate)
    @Query("SELECT * FROM candidate WHERE id=:id")
    suspend fun find(id: String): Candidate?
    @Query("SELECT count(*) FROM candidate WHERE state='待确认'")
    fun count(): Flow<Int>
    @Query("SELECT * FROM candidate WHERE (:pendingOnly=0 OR state='待确认') AND (state='待确认' OR (visible=1 AND received>=:since)) ORDER BY received DESC LIMIT :limit")
    fun records(since: Long, limit: Int, pendingOnly: Boolean): Flow<List<Candidate>>
    @Query("UPDATE candidate SET visible=0, merchant=NULL WHERE state!='待确认' AND received<:before AND visible=1")
    suspend fun clear(before: Long)
    @Query("SELECT * FROM merchant_rule ORDER BY merchant")
    fun rules(): Flow<List<MerchantRule>>
    @Query("SELECT category FROM merchant_rule WHERE merchant=:name")
    suspend fun category(name: String): String?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(rule: MerchantRule)
    @Delete suspend fun remove(rule: MerchantRule)
}

const val RETENTION = 30L * 86400000

suspend fun BookDatabase.receive(payment: Payment, now: Long = System.currentTimeMillis()) = withTransaction {
    val queue = inbox()
    queue.clear(now - RETENTION)
    val old = queue.find(payment.id)
    if (old != null) {
        if (old.state == "待确认" && old.minor == null && payment.minor != null) {
            queue.update(old.copy(minor = payment.minor))
        }
        return@withTransaction
    }
    val category = payment.merchant?.let { queue.category(it) }?.takeIf { choices().find(it)?.archived == false }
    queue.insert(Candidate(payment.id, payment.source, payment.time, payment.zone, now,
        payment.minor, payment.merchant, payment.version, category))
}

suspend fun BookDatabase.resolve(row: Candidate, amount: Money?, account: String,
    category: String?, rememberShop: Boolean) = withTransaction {
    val queue = inbox()
    if (row.state != "待确认" || queue.find(row.id) != row) return@withTransaction false
    if (amount == null) {
        queue.update(row.copy(state = "已忽略"))
    } else {
        require(amount.currency == "CNY")
        val id = "notice-" + row.id
        val time = Instant.ofEpochMilli(row.time).atZone(ZoneId.of(row.zone))
        val request = Request(id, Kind.EXPENSE, amount, account, category = category,
            note = listOfNotNull(row.merchant, row.source.title).joinToString(" · "))
        check(LedgerWriter(this) { time }.save(request))
        queue.update(row.copy(state = "已确认", entryId = id))
        if (rememberShop && row.merchant != null && category != null)
            queue.put(MerchantRule(row.merchant, category))
    }
    true
}
