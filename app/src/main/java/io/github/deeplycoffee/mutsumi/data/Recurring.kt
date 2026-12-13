package io.github.deeplycoffee.mutsumi.data

import androidx.room.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow

enum class BillMode { REMIND, AUTO, MATCH }

@Entity(tableName = "recurring")
data class Recurring(
    @PrimaryKey val id: String, val book: String, val currency: String,
    val title: String, val minor: Long, val account: String, val category: String?,
    val income: Boolean, val mode: BillMode, val anchor: Int, val due: String
) {
    val date get() = LocalDate.parse(due)
    fun next(): Recurring {
        val month = YearMonth.from(date).plusMonths(1)
        val day = if (anchor == 0) date.plusDays(30) else month.atDay(minOf(anchor,month.lengthOfMonth()))
        return copy(due = day.toString())
    }

    fun request(amount: Long = minor) = Request("cycle-$id-$due", if (income) Kind.INCOME else Kind.EXPENSE,
        Money(amount,currency), account, category = category, note = title, date = date)
}

@Dao
interface RecurringDao {
    @Query("SELECT * FROM recurring WHERE book=:book AND currency=:currency ORDER BY due,title")
    fun observe(book: String, currency: String): Flow<List<Recurring>>

    @Query("SELECT r.* FROM recurring r JOIN ledger_book b ON b.id=r.book WHERE b.archived=0 AND due<=:day ORDER BY due")
    suspend fun due(day: String): List<Recurring>

    @Query("SELECT * FROM recurring WHERE book=:book AND currency=:currency")
    suspend fun list(book: String, currency: String): List<Recurring>

    @Query("SELECT EXISTS(SELECT 1 FROM recurring)")
    suspend fun any(): Boolean

    @Query("SELECT * FROM recurring WHERE id=:id")
    suspend fun find(id: String): Recurring?

    @Query("""SELECT EXISTS(SELECT 1 FROM entry WHERE book=:book AND currency=:currency AND bookDate=:day
        AND minor=:minor AND kind=:kind AND voided=0)""")
    suspend fun recorded(book: String, currency: String, day: String, minor: Long, kind: Kind): Boolean

    @Insert suspend fun add(item: Recurring)
    @Update suspend fun update(item: Recurring)
    @Delete suspend fun remove(item: Recurring)
}

suspend fun BookDatabase.addBill(item: Recurring, today: LocalDate) = withTransaction {
    val scope = BookScope(item.book,item.currency)
    checkActive(scope)
    require(item.date >= today && item.title.isNotBlank() && item.title.length <= 60)
    require(item.anchor == 0 || item.anchor == item.date.dayOfMonth)
    if (item.mode == BillMode.MATCH) require(scope.personalCny && !item.income && item.account in setOf("bank","wechat","alipay"))
    choices().validate(item.request())
    recurring().add(item)
}

enum class BillAction { POST, SKIP, STOP }

suspend fun BookDatabase.processBill(item: Recurring, action: BillAction, today: LocalDate, amount: Long = item.minor) = withTransaction {
    val dao = recurring()
    check(dao.find(item.id) == item)
    checkActive(BookScope(item.book,item.currency))
    if (action == BillAction.STOP) {
        dao.remove(item)
        return@withTransaction
    }
    require(item.date <= today)
    if (action == BillAction.POST) {
        val request = item.request(amount)
        check(!dao.recorded(item.book,item.currency,item.due,amount,request.kind)) { "same-day" }
        check(LedgerWriter(this,BookScope(item.book,item.currency)).save(request))
    }
    dao.update(item.next())
}

// One transaction per occurrence. A blocked item stays visible for review.
suspend fun BookDatabase.runBills(today: LocalDate) {
    for (bill in recurring().due(today.toString())) {
        if (bill.mode != BillMode.AUTO) continue
        var item = bill
        while (item.date <= today) {
            try {
                processBill(item,BillAction.POST,today)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: IllegalArgumentException) {
                break
            } catch (_: IllegalStateException) {
                break
            }
            item = item.next()
        }
    }
}

internal suspend fun BookDatabase.dueExpense(day: String, amount: Long, account: String, merchant: String?): Recurring? {
    if (merchant.isNullOrBlank()) return null
    return recurring().due(day).singleOrNull {
        it.book == "personal" && it.currency == "CNY" && !it.income && it.due == day &&
            it.minor == amount && it.title == merchant && it.account == account
    }
}

internal suspend fun BookDatabase.matchBill(row: Candidate): Boolean {
    if (row.refund || row.income || row.merchant.isNullOrBlank() || row.minor == null || row.batch != null) return false
    if (inbox().hasConflict(row.id)) return false
    val day = row.localTime.toLocalDate().toString()
    val bill = dueExpense(day,row.minor,row.source.account,row.merchant) ?: return false
    if (bill.mode != BillMode.MATCH) return false
    if (recurring().recorded(bill.book,bill.currency,day,bill.minor,Kind.EXPENSE)) return false
    if (choices().find(bill.account)?.archived != false ||
        bill.category?.let { choices().find(it)?.archived != false } == true) return false
    return resolve(row,Money(bill.minor,bill.currency),bill.account,bill.category,false)
}
