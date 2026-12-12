package io.github.deeplycoffee.mutsumi.data

import android.content.Context
import androidx.room.*
import io.github.deeplycoffee.mutsumi.ledger.*
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Entity(tableName = "entry", indices = [Index("originalId"), Index("book", "currency", "bookDate", "createdAt", "id")])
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
    @ColumnInfo(defaultValue = "'personal'") val book: String = "personal"
) {
    fun request() = Request(id, kind, Money(minor, currency), account, destination, originalId)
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

@Dao
interface Entries {
    @Query("SELECT * FROM entry WHERE id = :id")
    suspend fun find(id: String): EntryRow?

    @Query("SELECT COALESCE(SUM(minor),0) FROM entry WHERE originalId = :id AND kind = 'REFUND'")
    suspend fun refunded(id: String): Long

    @Query("SELECT * FROM entry WHERE book='personal' ORDER BY createdAt DESC, id DESC LIMIT 20")
    fun recent(): Flow<List<EntryRow>>

    @Query("SELECT COALESCE(SUM(p.minor),0) FROM posting p JOIN entry e ON e.id=p.entryId " +
        "WHERE p.role='EXPENSE' AND e.currency=:currency")
    suspend fun netExpense(currency: String): Long

    @Query("SELECT COALESCE(SUM(p.minor),0) FROM posting p JOIN entry e ON e.id=p.entryId " +
        "WHERE p.role='ACCOUNT' AND p.account=:account AND e.currency=:currency")
    suspend fun balance(account: String, currency: String): Long

    @Insert suspend fun insert(entry: EntryRow)
    @Insert suspend fun insert(lines: List<PostingRow>)
}

@Database(entities = [EntryRow::class, PostingRow::class, Budget::class], version = 2, exportSchema = true)
abstract class BookDatabase : RoomDatabase() {
    abstract fun entries(): Entries
    abstract fun months(): Months

    companion object {
        fun open(context: Context, name: String = "book.db"): BookDatabase {
            System.loadLibrary("sqlcipher")
            val secret = DatabaseKey(context, name).load()
            return Room.databaseBuilder(context.applicationContext, BookDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(secret))
                .addMigrations(upgradeToMonthly(context, name))
                .build()
        }
    }
}
