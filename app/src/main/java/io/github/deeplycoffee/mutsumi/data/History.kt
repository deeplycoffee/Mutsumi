package io.github.deeplycoffee.mutsumi.data

import androidx.room.Dao
import androidx.room.Query
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ledger.BillingCalendar
import java.time.YearMonth

data class HistoryFilter(
    val month: String = YearMonth.now().toString(),
    val selectedDate: String? = null,
    val rangeStart: String? = null,
    val rangeEnd: String? = null,
    val kind: Kind? = null,
    val account: String? = null,
    val category: String? = null,
    val text: String = "",
    val showVoided: Boolean = false,
    val calendar: BillingCalendar = BillingCalendar(),
    val scope: BookScope = BookScope()
) {
    val start get() = rangeStart ?: selectedDate ?: calendar.start(YearMonth.parse(month)).toString()
    val end get() = rangeEnd ?: selectedDate?.let { java.time.LocalDate.parse(it).plusDays(1).toString() }
        ?: calendar.start(YearMonth.parse(month).plusMonths(1)).toString()
    val active get() = kind != null || account != null || category != null || text.isNotBlank() || showVoided

    fun clearFilters() = copy(kind = null, account = null, category = null, text = "", showVoided = false)
}

data class DayTotal(val date: String, val expense: Long, val income: Long, val count: Int)

@Dao
interface HistoryDao {
    @Query("""
        SELECT * FROM entry e
        WHERE e.book=:book AND e.currency=:currency AND e.bookDate>=:start AND e.bookDate<:end
        AND (:kind IS NULL OR e.kind=:kind)
        AND (:account IS NULL OR e.account=:account OR e.destination=:account)
        AND (:category IS NULL OR COALESCE(e.category, (SELECT category FROM entry WHERE id=e.originalId))=:category)
        AND (:text='' OR e.note LIKE '%' || :text || '%' ESCAPE '\')
        AND (e.voided=0 OR (:showVoided=1 AND NOT EXISTS (SELECT 1 FROM decision WHERE entryId=e.id AND action='撤回入账')))
        ORDER BY e.bookDate DESC, e.createdAt DESC, e.id DESC LIMIT :limit OFFSET :offset
    """)
    suspend fun page(
        book: String, currency: String, start: String, end: String, kind: Kind?, account: String?, category: String?,
        text: String, showVoided: Boolean, limit: Int, offset: Int
    ): List<EntryRow>

    @Query("""
        SELECT e.bookDate AS date,
            COALESCE(SUM(CASE WHEN e.voided=0 AND p.role='EXPENSE' THEN p.minor ELSE 0 END),0) AS expense,
            COALESCE(SUM(CASE WHEN e.voided=0 AND p.role='INCOME' THEN p.minor ELSE 0 END),0) AS income,
            COUNT(DISTINCT e.id) AS count
        FROM entry e LEFT JOIN posting p ON p.entryId=e.id
        WHERE e.book=:book AND e.currency=:currency AND e.bookDate>=:start AND e.bookDate<:end
        AND (:kind IS NULL OR e.kind=:kind)
        AND (:account IS NULL OR e.account=:account OR e.destination=:account)
        AND (:category IS NULL OR COALESCE(e.category, (SELECT category FROM entry WHERE id=e.originalId))=:category)
        AND (:text='' OR e.note LIKE '%' || :text || '%' ESCAPE '\')
        AND (e.voided=0 OR (:showVoided=1 AND NOT EXISTS (SELECT 1 FROM decision WHERE entryId=e.id AND action='撤回入账')))
        GROUP BY e.bookDate ORDER BY e.bookDate DESC
    """)
    suspend fun days(
        book: String, currency: String, start: String, end: String, kind: Kind?, account: String?, category: String?,
        text: String, showVoided: Boolean
    ): List<DayTotal>
}

internal suspend fun HistoryDao.page(filter: HistoryFilter, limit: Int = 40, offset: Int = 0) =
    page(filter.scope.book, filter.scope.currency, filter.start, filter.end, filter.kind, filter.account, filter.category,
        escapeHistorySearch(filter.text.trim()), filter.showVoided, limit, offset)

internal suspend fun HistoryDao.days(filter: HistoryFilter) =
    days(filter.scope.book, filter.scope.currency, filter.start, filter.end, filter.kind, filter.account, filter.category,
        escapeHistorySearch(filter.text.trim()), filter.showVoided)

internal fun escapeHistorySearch(value: String) = value.replace("\\", "\\\\")
    .replace("%", "\\%").replace("_", "\\_")
