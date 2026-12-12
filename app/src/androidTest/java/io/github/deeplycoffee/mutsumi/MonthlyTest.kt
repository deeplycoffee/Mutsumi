package io.github.deeplycoffee.mutsumi

import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.YearMonth
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class MonthlyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dec = YearMonth.of(2026, 12)

    private fun fixture(test: suspend (BookDatabase) -> Unit) = runBlocking {
        val name = "month-" + UUID.randomUUID()
        val db = BookDatabase.open(context, name)
        try {
            test(db)
        } finally {
            db.close()
            context.deleteDatabase(name)
            DatabaseKey(context, name).file.delete()
        }
    }

    private fun writer(db: BookDatabase, date: String) = LedgerWriter(db) {
        ZonedDateTime.parse("${date}T12:00:00+08:00[Asia/Hong_Kong]")
    }

    @Test fun s1AndBudgetIsolation() = fixture { db ->
        val dao = db.months()
        val pay = Request("salary", Kind.INCOME, Money.parse("12400"))
        writer(db, "2026-12-10").save(pay)
        listOf("6", "42", "28", "36").forEachIndexed { i, value ->
            writer(db, "2026-12-${11 + i / 2}").save(Request("e$i", Kind.EXPENSE, Money.parse(value)))
        }
        dao.put(Budget("personal", "CNY", "2026-12", 600000))
        val report = db.overview(dec).first()
        assertEquals(11200L, report.totals.expense)
        assertEquals(1240000L, report.totals.income)
        assertEquals(1228800L, report.totals.surplus)
        assertEquals(588800L, report.totals.remaining)
        assertEquals(3, report.latest.size)
        assertEquals(4, db.overview(dec, role = "EXPENSE", count = 50).first().latest.size)
        assertEquals("salary", db.overview(dec, role = "INCOME").first().latest.single().id)
        assertEquals(6400L, report.latest.filter { it.bookDate == "2026-12-12" }.sumOf { it.minor })
        assertEquals(4800L, db.overview(dec, count = 50).first().latest
            .filter { it.bookDate == "2026-12-11" }.sumOf { it.minor })
        dao.put(Budget("personal", "CNY", "2026-12", 10000))
        val over = db.overview(dec).first().totals
        assertEquals(-1200L, over.remaining)
        assertEquals("112", over.usedPercent)
        assertEquals(1f, over.fraction)
        assertNull(db.overview(dec.plusMonths(1)).first().totals.limit)
        assertNull(db.overview(dec, book = "other").first().totals.limit)
        dao.remove("personal", "CNY", dec.toString())
        assertNull(db.overview(dec).first().totals.remaining)
    }

    @Test fun completeMonthAndRefundDate() = fixture { db ->
        val old = writer(db, "2026-12-31")
        repeat(23) { old.save(Request("x$it", Kind.EXPENSE, Money.parse("10"))) }
        old.save(Request("t", Kind.TRANSFER, Money.parse("500"), destination = "bank"))
        old.save(Request("hk", Kind.EXPENSE, Money.parse("3", "HKD")))
        writer(db, "2027-01-01").save(Request("r", Kind.REFUND, Money.parse("8"), originalId = "x0"))
        assertEquals(23000L, db.overview(dec).first().totals.expense)
        assertEquals(300L, db.overview(dec, currency = "HKD").first().totals.expense)
        assertEquals(0L, db.overview(dec, book = "other").first().totals.expense)
        assertEquals(-800L, db.overview(dec.plusMonths(1)).first().totals.expense)
    }
}
