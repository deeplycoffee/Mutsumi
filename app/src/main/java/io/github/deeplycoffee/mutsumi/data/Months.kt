package io.github.deeplycoffee.mutsumi.data

import androidx.room.*
import io.github.deeplycoffee.mutsumi.ledger.MonthlyTotals
import io.github.deeplycoffee.mutsumi.ledger.BillingCalendar
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "budget", primaryKeys = ["book", "currency", "month"])
data class Budget(val book: String, val currency: String, val month: String, val minor: Long) {
    init { require(minor >= 0) }
}

data class Overview(val totals: MonthlyTotals, val latest: List<EntryRow>)

private const val SCOPE = """
    WHERE e.book=:book AND e.currency=:currency AND e.bookDate>=:start AND e.bookDate<:end AND e.voided=0
"""

@Dao
interface Months {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(budget: Budget)

    @Query("DELETE FROM budget WHERE book=:book AND currency=:currency AND month=:month")
    suspend fun remove(book: String, currency: String, month: String)

    @Query("""
        SELECT COALESCE(SUM(CASE WHEN p.role='EXPENSE' THEN p.minor END),0) AS expense,
               COALESCE(SUM(CASE WHEN p.role='INCOME' THEN p.minor END),0) AS income,
               (SELECT minor FROM budget WHERE book=:book AND currency=:currency AND month=:month) AS [limit], 1 AS explicitZero
        FROM entry e JOIN posting p ON p.entryId=e.id
    """ + SCOPE)
    suspend fun totals(book: String, currency: String, month: String, start: String, end: String): MonthlyTotals

    @Query("SELECT COUNT(*) FROM entry e " + SCOPE)
    suspend fun countValid(book: String, currency: String, start: String, end: String): Long

    @Query("SELECT e.* FROM entry e " + SCOPE + """
        AND (:role IS NULL OR EXISTS (
            SELECT 1 FROM posting p WHERE p.entryId=e.id AND p.role=:role
        ))
        ORDER BY e.bookDate DESC, e.createdAt DESC, e.id DESC LIMIT :count
    """)
    suspend fun rows(book: String, currency: String, start: String, end: String,
                     role: String?, count: Int): List<EntryRow>
}

// Read the numbers and rows from one SQLite snapshot even during concurrent inserts.
fun BookDatabase.overview(
    month: YearMonth, book: String = "personal", currency: String = "CNY",
    role: String? = null, count: Int = 3, calendar: BillingCalendar = BillingCalendar()
): Flow<Overview> {
    val start = calendar.start(month).toString()
    val end = calendar.start(month.plusMonths(1)).toString()
    return invalidationTracker.createFlow("entry", "posting", "budget").map {
        withTransaction {
            val totals = months().totals(book, currency, month.toString(), start, end)
            Overview(totals, months().rows(book, currency, start, end, role, count))
        }
    }
}

internal data class AlbumMonth(val month: YearMonth, val totals: MonthlyTotals, val count: Long)

internal class Album(val months: List<AlbumMonth>) {
    val expense = months.fold(0L) { sum, page -> Math.addExact(sum, page.totals.expense) }
    val income = months.fold(0L) { sum, page -> Math.addExact(sum, page.totals.income) }
    val count = months.sumOf { it.count }
}

// A year consists of the twelve periods starting in that year, including December's tail.
internal fun BookDatabase.album(year: Int, scope: BookScope, calendar: BillingCalendar) =
    invalidationTracker.createFlow("entry", "posting", "budget").map {
        withTransaction {
            Album((1..12).map { index ->
                val month = YearMonth.of(year, index)
                val start = calendar.start(month).toString()
                val end = calendar.start(month.plusMonths(1)).toString()
                val dao = months()
                AlbumMonth(month, dao.totals(scope.book, scope.currency, month.toString(), start, end),
                    dao.countValid(scope.book, scope.currency, start, end))
            })
        }
    }
