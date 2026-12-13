package io.github.deeplycoffee.mutsumi

import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun fixture(test: suspend (BookDatabase) -> Unit) = runBlocking {
        val name = "history-" + UUID.randomUUID()
        val db = BookDatabase.open(context, name)
        try { test(db) } finally {
            db.close()
            context.deleteDatabase(name)
            DatabaseKey(context, name).file.delete()
        }
    }

    private fun writer(db: BookDatabase, date: String) = LedgerWriter(db) {
        ZonedDateTime.parse("${date}T12:00:00+08:00[Asia/Hong_Kong]")
    }

    @Test fun fullHistoryPagesAreStableAndRefundsFollowTheirBookingMonth() = fixture { db ->
        val december = writer(db, "2026-12-31")
        repeat(25) { index ->
            val note = when (index) { 0 -> "100%_coupon"; 1 -> "100X_coupon"; else -> "" }
            assertTrue(december.save(Request("expense-$index", Kind.EXPENSE, Money.parse("10"), note = note)))
        }
        assertTrue(december.save(Request("fee-transfer", Kind.TRANSFER, Money.parse("500"),
            "cash", "bank", fee = 200)))
        assertTrue(writer(db, "2027-01-01").save(Request("jan-refund", Kind.REFUND,
            Money.parse("8"), originalId = "expense-0")))

        val dec = HistoryFilter(month = "2026-12")
        val first = db.history().page(dec, 10, 0)
        val second = db.history().page(dec, 10, 10)
        val third = db.history().page(dec, 10, 20)
        assertEquals(second, db.history().page(dec, 10, after = first.last()))
        assertEquals(third, db.history().page(dec, 10, after = second.last()))
        assertTrue(db.history().page(dec, 10, after = third.last()).isEmpty())
        assertEquals(26, first.size + second.size + third.size)
        assertEquals("fee-transfer", first.first().id)
        val all = first + second + third
        assertEquals(26, all.map { it.id }.distinct().size)
        assertEquals(all.map { it.id }.sortedByDescending { it }, all.map { it.id })
        assertEquals(25_200L, db.history().days(dec).sumOf { it.expense })
        assertEquals("expense-0", db.history().page(dec.copy(text = "100%_"), 10, 0).single().id)
        assertEquals(-800L, db.history().days(HistoryFilter(month = "2027-01")).sumOf { it.expense })
    }

    @Test fun searchCalendarAndArchivedAccountUseTheSameFilteredRows() = fixture { db ->
        val w = writer(db, "2026-12-10")
        w.save(Request("salary", Kind.INCOME, Money.parse("12400"), category = "salary"))
        writer(db, "2026-12-11").save(Request("train", Kind.EXPENSE, Money.parse("6"), category = "ride"))
        writer(db, "2026-12-11").save(Request("lunch", Kind.EXPENSE, Money.parse("42"), category = "food", note = "午餐"))
        writer(db, "2026-12-12").save(Request("coffee", Kind.EXPENSE, Money.parse("28"), category = "food", note = "咖啡"))
        writer(db, "2026-12-12").save(Request("store", Kind.EXPENSE, Money.parse("36"), category = "daily"))
        db.choices().put(Choice("archive-card", Group.ACCOUNT, "旧卡"))
        writer(db, "2026-12-12").save(Request("old-card", Kind.EXPENSE, Money.parse("15"), "archive-card", category = "food"))
        db.choices().put(Choice("archive-card", Group.ACCOUNT, "旧卡", archived = true))

        val month = HistoryFilter(month = "2026-12")
        assertEquals(12_700L, db.history().days(month).sumOf { it.expense })
        assertEquals(1_240_000L, db.history().days(month).sumOf { it.income })
        val cashDays = db.history().days(month.copy(account = "cash")).associateBy { it.date }
        assertEquals(11_200L, cashDays.values.sumOf { it.expense })
        assertEquals(1_240_000L, cashDays.values.sumOf { it.income })
        assertEquals(4_800L, cashDays.getValue("2026-12-11").expense)
        assertEquals(6_400L, cashDays.getValue("2026-12-12").expense)
        assertEquals(1, db.history().page(month.copy(text = "午餐")).size)
        assertEquals("lunch", db.history().page(month.copy(text = "午餐")).single().id)
        assertEquals(3, db.history().page(month.copy(category = "food")).size)
        assertEquals("old-card", db.history().page(month.copy(account = "archive-card")).single().id)
        assertEquals("lunch", db.history().page(month.copy(selectedDate = "2026-12-11")).first { it.id == "lunch" }.id)
        val daily = db.history().days(month).associateBy { it.date }
        assertEquals(4_800L, daily.getValue("2026-12-11").expense)
        assertEquals(7_900L, daily.getValue("2026-12-12").expense)
        assertEquals(db.overview(java.time.YearMonth.of(2026, 12)).first().totals.expense,
            db.history().days(month).sumOf { it.expense })
    }

    @Test fun voidAndUndoPreserveRefundLinksDedupAndDerivedBalances() = fixture { db ->
        val purchase = Request("purchase", Kind.EXPENSE, Money.parse("100"), category = "food")
        writer(db, "2026-12-31").save(purchase)
        val refund = Request("refund", Kind.REFUND, Money.parse("20"), originalId = purchase.id)
        writer(db, "2027-01-01").save(refund)
        db.months().put(Budget("personal", "CNY", "2026-12", 15_000))
        val ledger = LedgerWriter(db)

        assertEquals(-2000L, db.history().days(HistoryFilter(month = "2027-01", category = "food")).single().expense)
        assertFalse(ledger.void(listOf("purchase")))
        assertTrue(ledger.void(listOf("purchase", "refund")))
        assertFalse(ledger.void(listOf("purchase", "refund")))
        assertEquals(0L, db.entries().balance("cash", "CNY"))
        assertEquals(0L, db.overview(java.time.YearMonth.of(2026, 12)).first().totals.expense)
        assertEquals(15_000L, db.overview(java.time.YearMonth.of(2026, 12)).first().totals.remaining)
        assertEquals(1, db.history().page(HistoryFilter(month = "2026-12", showVoided = true)).size)
        assertEquals(0L, db.history().days(HistoryFilter(month = "2026-12", showVoided = true)).sumOf { it.expense })
        assertFalse(ledger.save(purchase))

        assertTrue(ledger.restore(listOf("purchase", "refund")))
        assertFalse(ledger.restore(listOf("purchase", "refund")))
        assertEquals(-8_000L, db.entries().balance("cash", "CNY"))
        assertEquals(10_000L, db.overview(java.time.YearMonth.of(2026, 12)).first().totals.expense)
        assertEquals(5_000L, db.overview(java.time.YearMonth.of(2026, 12)).first().totals.remaining)
        assertEquals("refund", db.entries().find("refund")!!.id)
    }

    @Test fun restoringOldRefundCannotExceedPurchase() = fixture { db ->
        val w = writer(db, "2026-12-12")
        w.save(Request("p", Kind.EXPENSE, Money.parse("100")))
        val refund = Request("r", Kind.REFUND, Money.parse("60"), originalId = "p")
        assertTrue(w.void(listOf("p")))
        assertTrue(runCatching { w.save(refund) }.isFailure)
        assertTrue(w.restore(listOf("p")))
        w.save(refund)
        assertTrue(w.void(listOf("r")))
        w.save(refund.copy(id = "r2"))
        assertFalse(w.restore(listOf("r")))
        assertEquals(-4000L, db.entries().balance("cash", "CNY"))
    }
}
