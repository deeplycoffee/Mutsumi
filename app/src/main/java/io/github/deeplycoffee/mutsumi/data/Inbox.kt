package io.github.deeplycoffee.mutsumi.data

import androidx.room.*
import io.github.deeplycoffee.mutsumi.capture.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "event_link")
data class EventLink(@PrimaryKey val eventId: String, val candidateId: String)

@Entity(tableName = "decision", indices = [Index("entryId")], primaryKeys = ["candidateId", "revision"])
data class Decision(val candidateId: String, val revision: Int, val action: String,
    val entryId: String?, val decidedAt: Long = System.currentTimeMillis())

@Entity(tableName = "candidate", indices = [Index("orderId", unique = true), Index("entryId")])
data class Candidate(
    @PrimaryKey val id: String, val source: Source, val time: Long, val zone: String,
    val received: Long, val minor: Long?, val merchant: String?, val version: Int,
    val category: String?, val state: String = "待确认", val entryId: String? = null,
    val visible: Boolean = true,
    @ColumnInfo(defaultValue = "0") val refund: Boolean = false,
    @ColumnInfo(defaultValue = "0") val revision: Int = 0,
    val orderId: String? = null
)

@Entity(tableName = "merchant_rule")
data class MerchantRule(@PrimaryKey val merchant: String, val category: String)

private const val RELATED = """e.book='personal' AND e.currency='CNY' AND e.voided=0
    AND e.kind=CASE WHEN c.refund THEN 'REFUND' ELSE 'EXPENSE' END
    AND e.createdAt BETWEEN c.time-120000 AND c.time+120000
    AND (e.dated=0 OR e.bookDate=date(e.createdAt/1000,'unixepoch','localtime'))
    AND NOT EXISTS (SELECT 1 FROM candidate x WHERE x.entryId=e.id
        AND x.source=c.source AND x.orderId<>c.orderId)"""

private const val MATCH = """ FROM entry e JOIN candidate c ON c.id=:id
    WHERE e.minor=:minor AND """ + RELATED + """
    ORDER BY (c.merchant IS NOT NULL AND instr(e.note,c.merchant)>0) DESC,
        (e.account=CASE c.source WHEN 'Bank' THEN 'bank' ELSE lower(c.source) END) DESC,
        ABS(e.createdAt-c.time),e.id"""

data class Refundable(@Embedded val entry: EntryRow, val remaining: Long)

@Dao
interface Inbox {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(row: Candidate): Long
    @Insert suspend fun log(decision: Decision)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun link(event: EventLink)
    @Query("SELECT * FROM candidate WHERE id=:id OR orderId=:id LIMIT 1")
    suspend fun byOrder(id: String): Candidate?
    @Query("SELECT * FROM candidate WHERE id=COALESCE((SELECT candidateId FROM event_link WHERE eventId=:id),:id)")
    suspend fun byEvent(id: String): Candidate?
    @Query("""SELECT p.* FROM candidate p JOIN candidate c ON c.id=:id
        WHERE p.id<>c.id AND c.state='待确认' AND p.state='待确认' AND c.refund=0 AND p.refund=0
        AND p.minor=c.minor AND p.time BETWEEN c.time-120000 AND c.time+120000
        AND ((c.merchant IS NULL AND p.merchant IS NOT NULL) OR (p.merchant IS NULL AND c.merchant IS NOT NULL))
        AND (c.source<>p.source OR c.orderId IS NULL OR p.orderId IS NULL)
        ORDER BY ABS(p.time-c.time),p.id LIMIT 10""")
    fun related(id: String): Flow<List<Candidate>>
    @Query("SELECT COUNT(*) FROM candidate WHERE entryId=:id")
    suspend fun linked(id: String): Int
    @Query("SELECT EXISTS(SELECT 1 FROM decision WHERE entryId=:id AND action='撤回入账')")
    suspend fun withdrawn(id: String): Boolean
    @Query("SELECT e.*" + MATCH)
    fun matches(id: String, minor: Long): Flow<List<EntryRow>>
    @Query("SELECT e.id" + MATCH)
    suspend fun matchIds(id: String, minor: Long): List<String>
    @Query("""SELECT e.*,e.minor-COALESCE((SELECT SUM(r.minor) FROM entry r WHERE
        r.originalId=e.id AND r.voided=0 AND r.kind='REFUND'),0) AS remaining FROM entry e
        WHERE e.book='personal' AND e.currency='CNY' AND e.kind='EXPENSE' AND e.voided=0
        AND e.bookDate<=:date AND remaining>0 AND (e.note LIKE '%' || :search || '%' OR e.bookDate LIKE '%' || :search || '%')
        ORDER BY e.bookDate DESC,e.createdAt DESC,e.id LIMIT :limit""")
    fun originals(date: String, search: String, limit: Int): Flow<List<Refundable>>
    @Update suspend fun update(row: Candidate)
    @Query("SELECT * FROM candidate WHERE id=:id")
    suspend fun find(id: String): Candidate?
    @Query("SELECT count(*) FROM candidate WHERE state='待确认'")
    fun count(): Flow<Int>
    @Query("""SELECT c.* FROM candidate c WHERE (:pendingOnly=0 OR c.state='待确认')
        AND (c.state='待确认' OR (c.visible=1 AND c.received>=:since))
        AND (:filter=0 OR (:filter=2 AND (c.minor IS NULL OR (c.merchant IS NULL AND c.refund=0))) OR (:filter=3 AND c.refund=1)
          OR (:filter=1 AND EXISTS (SELECT 1 FROM entry e WHERE e.minor=c.minor AND """ + RELATED + """)))
        ORDER BY (c.id=:focus) DESC,c.received DESC,c.id LIMIT :limit""")
    fun records(since: Long, limit: Int, pendingOnly: Boolean, filter: Int = 0, focus: String? = null): Flow<List<Candidate>>
    @Query("UPDATE candidate SET visible=0, merchant=NULL WHERE state!='待确认' AND received<:before AND visible=1")
    suspend fun clear(before: Long)
    @Query("""SELECT merchant FROM candidate WHERE visible=1 AND state IN ('已确认','分别保留')
        AND merchant IS NOT NULL AND refund=0 AND received>=:since
        GROUP BY merchant ORDER BY MAX(received) DESC LIMIT 8""")
    fun recentShops(since: Long): Flow<List<String>>

    @Query("""SELECT EXISTS(SELECT 1 FROM candidate WHERE state='待确认' AND refund=0 AND minor=:minor
        AND time BETWEEN :time-120000 AND :time+120000 AND (source!='WeChat' OR orderId IS NULL))
        OR EXISTS(SELECT 1 FROM entry e WHERE book='personal' AND currency='CNY' AND kind='EXPENSE'
        AND voided=0 AND minor=:minor AND ((createdAt BETWEEN :time-120000 AND :time+120000 AND bookDate=:date)
        OR (dated=1 AND bookDate=:date))
        AND NOT EXISTS (SELECT 1 FROM candidate x WHERE x.entryId=e.id AND x.source='WeChat' AND x.orderId IS NOT NULL))""")
    suspend fun possibleExpense(minor: Long, time: Long, date: String): Boolean

    @Query("SELECT * FROM merchant_rule ORDER BY merchant")
    fun rules(): Flow<List<MerchantRule>>
    @Query("SELECT category FROM merchant_rule WHERE merchant=:name")
    suspend fun category(name: String): String?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(rule: MerchantRule)
    @Delete suspend fun remove(rule: MerchantRule)
}

const val RETENTION = 30L * 86400000
