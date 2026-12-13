package io.github.deeplycoffee.mutsumi.data

import android.content.Context
import androidx.room.*
import io.github.deeplycoffee.mutsumi.ledger.*
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

internal const val BOOK_DATABASE_VERSION = 11

@Entity(tableName = "entry", indices = [Index("originalId"), Index("createdAt"), Index("book", "currency", "bookDate", "createdAt", "id")])
data class EntryRow(
    @PrimaryKey val id: String,
    val kind: Kind,
    val minor: Long,
    val currency: String,
    val account: String,
    val destination: String?,
    val originalId: String?,
    val createdAt: Long,
    val zoneId: String,
    val bookDate: String,
    @ColumnInfo(defaultValue = "'personal'") val book: String = "personal",
    val category: String? = null,
    @ColumnInfo(defaultValue = "''") val note: String = "",
    @ColumnInfo(defaultValue = "0") val fee: Long = 0,
    @ColumnInfo(defaultValue = "0") val dated: Boolean = false,
    @ColumnInfo(defaultValue = "0") val voided: Boolean = false,
    val peerId: String? = null,
    val peerCurrency: String? = null,
    val peerMinor: Long? = null,
    @ColumnInfo(defaultValue = "0") val incoming: Boolean = false
) {
    fun request() = Request(id, kind, Money(minor, currency), account, destination, originalId,
        category, note, if (dated) java.time.LocalDate.parse(bookDate) else null, fee,
        if (incoming) null else peerCurrency?.let { Money(requireNotNull(peerMinor), it) })
}

@Entity(
    tableName = "posting",
    primaryKeys = ["entryId", "line"],
    foreignKeys = [ForeignKey(
        entity = EntryRow::class, parentColumns = ["id"], childColumns = ["entryId"]
    )]
)
data class PostingRow(
    val entryId: String,
    val line: Int,
    val role: Role,
    val account: String?,
    val minor: Long
)

data class ExportRow(
    val id: String, val book: String, val bookDate: String, val createdAt: Long, val zoneId: String,
    val kind: Kind, val minor: Long, val currency: String, val account: String, val destination: String?,
    val category: String?, val note: String, val fee: Long, val originalId: String?,
    val peerId: String?, val voided: Boolean, val incoming: Boolean
)

@Dao
interface Entries {
    @Query("""SELECT id,book,bookDate,createdAt,zoneId,kind,minor,currency,account,destination,
        category,note,fee,originalId,peerId,voided,incoming FROM entry
        WHERE voided=0 ORDER BY book,bookDate,createdAt,id""")
    suspend fun exportRows(): List<ExportRow>
    @Query("SELECT * FROM entry WHERE id = :id")
    suspend fun find(id: String): EntryRow?

    @Query("SELECT COALESCE(SUM(minor),0) FROM entry WHERE originalId = :id AND kind = 'REFUND' AND voided=0")
    suspend fun refunded(id: String): Long

    @Query("SELECT * FROM entry WHERE book=:book AND currency=:currency AND voided=0 ORDER BY bookDate DESC, createdAt DESC, id DESC LIMIT 20")
    fun recent(book: String = "personal", currency: String = "CNY"): Flow<List<EntryRow>>

    @Query("SELECT COALESCE(SUM(p.minor),0) FROM posting p JOIN entry e ON e.id=p.entryId " +
        "WHERE p.role='EXPENSE' AND e.book=:book AND e.currency=:currency AND e.voided=0")
    suspend fun netExpense(currency: String, book: String = "personal"): Long

    @Query("SELECT * FROM entry WHERE id IN (:ids)")
    suspend fun findAll(ids: List<String>): List<EntryRow>

    @Query("SELECT COALESCE(SUM(p.minor),0) FROM posting p JOIN entry e ON e.id=p.entryId " +
        "WHERE p.role='ACCOUNT' AND p.account=:account AND e.book=:book AND e.currency=:currency AND e.voided=0")
    suspend fun balance(account: String, currency: String, book: String = "personal"): Long

    @Query("SELECT id FROM entry WHERE originalId=:id AND kind='REFUND' AND voided=0")
    suspend fun activeRefundIds(id: String): List<String>

    @Update
    suspend fun update(entries: List<EntryRow>)

    @Insert suspend fun insert(entry: EntryRow)
    @Insert suspend fun insert(lines: List<PostingRow>)
}

@Database(entities = [EntryRow::class, PostingRow::class, Budget::class, Choice::class, Candidate::class, MerchantRule::class,
    Decision::class, EventLink::class, QuickTemplate::class, Plan::class, Book::class, Recurring::class], version = BOOK_DATABASE_VERSION, exportSchema = true)
abstract class BookDatabase : RoomDatabase() {
    abstract fun recurring(): RecurringDao
    abstract fun books(): Books
    abstract fun insights(): Insights
    abstract fun entries(): Entries
    abstract fun choices(): Choices
    abstract fun months(): Months
    abstract fun inbox(): Inbox
    abstract fun history(): HistoryDao

    companion object {
        fun open(context: Context, name: String = "book.db"): BookDatabase {
            System.loadLibrary("sqlcipher")
            val secret = DatabaseKey(context, name).load()
            return Room.databaseBuilder(context.applicationContext, BookDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(secret))
                .addMigrations(upgradeToMonthly(context, name), upgradeToQuickEntry(context, name), upgradeToHistory(context, name), upgradeToInbox(context, name),
                    upgradeToDecisions(context, name), upgradeToImports(context, name), upgradeToPlans(context, name), upgradeToBooks(context, name), upgradeToExchange(context, name),
                    upgradeToRecurring(context, name))
                .addCallback(object : Callback() {
                    override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        // Reuse decrypted pages across the six-month trend and monthly detail queries.
                        // SQLite allocates on demand. Keep the low-RAM device limit smaller.
                        val lowRam = context.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice
                        db.execSQL(if (lowRam) "PRAGMA cache_size=-8192" else "PRAGMA cache_size=-28672")
                    }

                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        seedChoices(db)
                        seedBooks(db)
                    }
                })
                .build()
        }
    }
}
