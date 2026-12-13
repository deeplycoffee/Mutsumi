package io.github.deeplycoffee.mutsumi.data

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

val currencies = mapOf("CNY" to "¥", "HKD" to "HK$", "USD" to "US$")

data class BookScope(val book: String = "personal", val currency: String = "CNY") {
    init { require(currency in currencies) }
    val personalCny get() = book == "personal" && currency == "CNY"
    val symbol get() = currencies.getValue(currency)
}

@Entity(tableName = "ledger_book", indices = [Index(value = ["name"], unique = true)])
data class Book(@PrimaryKey val id: String, val name: String, val archived: Boolean = false)

val personal = Book("personal", "个人账本")

internal fun seedBooks(db: SupportSQLiteDatabase) {
    db.execSQL("INSERT INTO ledger_book VALUES('personal','个人账本',0)")
}

data class CurrencyCount(val currency: String, val count: Int)

@Dao
interface Books {
    @Query("SELECT currency, COUNT(*) AS count FROM entry WHERE book=:book AND voided=0 GROUP BY currency")
    fun counts(book: String): Flow<List<CurrencyCount>>

    @Query("SELECT * FROM ledger_book ORDER BY archived,rowid")
    fun observe(): Flow<List<Book>>

    @Query("SELECT EXISTS(SELECT 1 FROM ledger_book WHERE id=:id AND archived=0)")
    suspend fun active(id: String): Boolean

    @Insert suspend fun insert(item: Book)

    @Query("UPDATE ledger_book SET archived=:archive WHERE id=:id AND id!='personal'")
    suspend fun archive(id: String, archive: Boolean)
}

internal suspend fun BookDatabase.checkActive(scope: BookScope) {
    if (scope.book != "personal") require(books().active(scope.book))
}
