package io.github.deeplycoffee.mutsumi.data

import androidx.room.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

// A null weekly cap suspends that week or stops a series without erasing its past.
@Entity(tableName = "plan", primaryKeys = ["book", "currency", "category", "cycle", "anchor"])
data class Plan(val category: String, val cycle: Cycle, val anchor: String, val cap: Long?,
                val book: String = "personal", val currency: String = "CNY") {
    init { require(cap == null || cap >= 0) }
}

data class Line(@Embedded val entry: EntryRow, val role: Role, val amount: Long, val groupId: String, val shop: String?) {
    @Ignore val date = LocalDate.parse(entry.bookDate)
}

data class DaySpend(val day: String, val category: String, val minor: Long)

data class MonthPoint(val month: String, val expense: Long?, val income: Long?)

private const val POSTINGS = """
    FROM entry e JOIN posting p ON e.id=p.entryId AND p.role IN ('EXPENSE','INCOME')
"""
private const val SCOPE = """
    WHERE e.book=:book AND e.currency=:currency AND e.voided=0 AND e.bookDate BETWEEN :start AND :end
"""

@Dao
interface Insights {
    @Query("""SELECT e.*, p.role, p.minor AS amount,
        COALESCE(o.category,e.category,CASE WHEN e.kind IN ('TRANSFER','REPAYMENT') THEN '#fee' ELSE '#other' END) AS groupId,
        (SELECT c.merchant FROM candidate c WHERE c.entryId=COALESCE(e.originalId,e.id)
            AND c.merchant IS NOT NULL ORDER BY c.received DESC,c.id LIMIT 1) AS shop
        """ + POSTINGS + " LEFT JOIN entry o ON e.originalId=o.id " + SCOPE +
        " ORDER BY e.bookDate DESC,e.createdAt DESC,e.id DESC")
    suspend fun lines(book: String, currency: String, start: String, end: String): List<Line>

    @Query("""SELECT e.bookDate AS month,
        SUM(CASE WHEN p.role='EXPENSE' THEN p.minor END) AS expense,
        SUM(CASE WHEN p.role='INCOME' THEN p.minor END) AS income
        """ + POSTINGS + SCOPE + " GROUP BY e.bookDate")
    suspend fun trend(book: String, currency: String, start: String, end: String): List<MonthPoint>

    @Query("""SELECT e.bookDate AS day, COALESCE(o.category,e.category,'') AS category, SUM(p.minor) AS minor
        """ + POSTINGS + " LEFT JOIN entry o ON e.originalId=o.id " + SCOPE +
        " AND p.role='EXPENSE' GROUP BY e.bookDate,COALESCE(o.category,e.category,'')")
    suspend fun daily(book: String, currency: String, start: String, end: String): List<DaySpend>

    @Query("SELECT * FROM plan WHERE book=:book AND currency=:currency ORDER BY anchor,cycle,category")
    suspend fun plans(book: String = "personal", currency: String = "CNY"): List<Plan>

    @Query("SELECT * FROM budget WHERE book=:book AND currency=:currency AND month=:month")
    suspend fun total(book: String, currency: String, month: String): Budget?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(plan: Plan)

    @Delete suspend fun delete(plan: Plan)

    @Query("DELETE FROM plan WHERE book=:book AND currency=:currency AND category=:category AND cycle IN ('WEEK','REPEAT') AND anchor>=:start")
    suspend fun replaceFuture(book: String, currency: String, category: String, start: String)
}

fun planKey(cycle: Cycle, day: LocalDate): String = when (cycle) {
    Cycle.WEEK, Cycle.REPEAT -> Span.week(day).start
    Cycle.CALENDAR -> day
    else -> day.withDayOfMonth(1)
}.toString()

fun BillingCalendar.anchor(cycle: Cycle, day: LocalDate): String =
    if (cycle in monthlyCycles) monthOf(day).atDay(1).toString() else planKey(cycle, day)

fun List<Plan>.isWorkday(day: LocalDate): Boolean =
    find { it.cycle == Cycle.CALENDAR && it.anchor == day.toString() }?.let { it.cap == 1L }
        ?: (day.dayOfWeek.value <= 5)

fun List<Plan>.forDay(day: LocalDate, calendar: BillingCalendar = BillingCalendar()): List<Plan> {
    val monday = planKey(Cycle.WEEK, day)
    val month = calendar.monthOf(day).atDay(1).toString()
    val weekly = filter { it.cycle == Cycle.REPEAT && it.anchor <= monday }
        .sortedBy { it.anchor }.associateBy { it.category }.toMutableMap()
    filter { it.cycle == Cycle.WEEK && it.anchor == monday }.forEach { weekly[it.category] = it }
    return (filter { it.cycle in monthlyCycles && it.anchor == month } +
        weekly.values).filter { it.cap != null }
}

private val monthlyCycles = setOf(Cycle.MONTH, Cycle.WORKDAY, Cycle.WEEKEND)

data class Snapshot(val rows: List<Line>, val plans: List<Plan>, val trend: List<MonthPoint>,
    val calendar: BillingCalendar = BillingCalendar(),
    val spend: List<Spend> = rows.filter { it.role == Role.EXPENSE }.map { Spend(it.date, it.groupId, it.amount) },
    val bills: List<Recurring> = emptyList()
) {

    fun budgets(day: LocalDate): List<Allowance> {
        val active = if (plans.isWorkday(day)) Cycle.WORKDAY else Cycle.WEEKEND
        return plans.forDay(day, calendar).mapNotNull {
            val span = when (it.cycle) {
                Cycle.MONTH -> calendar.periodOf(day)
                Cycle.WEEK, Cycle.REPEAT -> Span.week(day)
                active -> Span(day)
                else -> return@mapNotNull null
            }
            Allowance(it.cycle, it.category, span, requireNotNull(it.cap), spend.usage(span, it.category))
        }
    }

    fun dailyLeft(day: LocalDate): Long? {
        val all = budgets(day).filter { it.category.isEmpty() }
        return all.firstOrNull { it.span.days == 1 }?.left ?: all.find { it.cycle == Cycle.MONTH }?.let {
            it.left.coerceAtLeast(0) / Span(day,it.span.end).days
        }
    }
}

fun BookDatabase.insights(span: Span, previous: Span? = null, summaryOnly: Boolean = false,
                          calendar: BillingCalendar = BillingCalendar(), scope: BookScope = BookScope()): Flow<Snapshot> {
    val (book,currency) = scope
    val start = minOf(Span.week(span.start).start, previous?.start ?: span.start)
    val end = Span.week(span.end).end
    val last = calendar.monthOf(span.end)
    return invalidationTracker.createFlow("entry","posting","budget","plan","candidate","recurring").map {
        withTransaction {
            val dao = insights()
            val totals = listOf(last.minusMonths(1), last).mapNotNull { month ->
                dao.total(book,currency,month.toString())?.let { Plan("", Cycle.MONTH, month.atDay(1).toString(), it.minor,book,currency) }
            }
            val series = if (previous == null) emptyList() else {
                val daily = dao.trend(book,currency,calendar.start(last.minusMonths(5)).toString(), calendar.span(last).end.toString())
                val buckets = daily.groupBy { calendar.monthOf(LocalDate.parse(it.month)) }
                (5L downTo 0L).map { n ->
                    val month = last.minusMonths(n)
                    val bucket = buckets[month].orEmpty()
                    MonthPoint(month.toString(), bucket.mapNotNull { it.expense }.reduceOrNull(Math::addExact),
                        bucket.mapNotNull { it.income }.reduceOrNull(Math::addExact))
                }
            }
            val limits = totals + dao.plans(book,currency)
            if (summaryOnly) {
                // Include completed periods for the home averages, without loading individual entries.
                val history = minOf(start, calendar.start(calendar.monthOf(span.start).minusMonths(3)))
                val days = dao.daily(book,currency,history.toString(), end.toString())
                Snapshot(emptyList(),limits,series,calendar,days.map { Spend(LocalDate.parse(it.day),it.category,it.minor) },
                    recurring().list(book,currency))
            } else Snapshot(dao.lines(book,currency,start.toString(), end.toString()), limits, series, calendar)
        }
    }.flowOn(Dispatchers.IO)
}

suspend fun BookDatabase.applyPlans(changes: List<Plan>, scope: BookScope = BookScope()) = withTransaction {
    checkActive(scope)
    val (book,currency) = scope
    for (change in changes) {
        val plan = change.copy(book = book, currency = currency)
        val (category, cycle, anchor, cap) = plan
        val day = LocalDate.parse(anchor)
        require(anchor == planKey(cycle, day))
        if (category.isNotEmpty() && cap != null) {
            val choice = requireNotNull(choices().find(category))
            require(choice.type == Group.EXPENSE && !choice.archived)
        }
        if (cycle == Cycle.CALENDAR) require(category.isEmpty() && (cap == null || cap in 0L..1L))
        if (cycle == Cycle.MONTH && category.isEmpty()) {
            val month = YearMonth.from(day).toString()
            if (cap == null) months().remove(book,currency,month)
            else months().put(Budget(book,currency,month,cap))
        } else {
            if (cycle == Cycle.REPEAT) insights().replaceFuture(book,currency,category, anchor)
            if (cap == null && cycle != Cycle.REPEAT && cycle != Cycle.WEEK) insights().delete(plan)
            else insights().put(plan)
        }
    }
}
