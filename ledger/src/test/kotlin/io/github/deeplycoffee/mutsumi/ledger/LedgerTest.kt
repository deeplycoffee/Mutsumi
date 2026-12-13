package io.github.deeplycoffee.mutsumi.ledger

import org.junit.Assert.*
import org.junit.Test

class LedgerTest {
    private val coffee = Request("wx-1", Kind.EXPENSE, Money.parse("28"))
    private val refund = Request("return-1", Kind.REFUND, Money.parse("8"), originalId = "wx-1")

    @Test fun exchangeUsesActualMinorUnits() {
        val transfer = Request("fx",Kind.TRANSFER,Money.parse("7"),destination = "bank",
            received = Money.parse("1.01","USD"))
        assertEquals(listOf(Posting(Role.ACCOUNT,-700,"cash"), Posting(Role.ACCOUNT,101,"bank","USD")),
            Ledger.plan(transfer))
        assertThrows(IllegalArgumentException::class.java) { Ledger.plan(transfer.copy(received = transfer.amount)) }
        assertThrows(IllegalArgumentException::class.java) { Ledger.plan(coffee.copy(received = transfer.received)) }
    }

    @Test fun exactMinorUnits() {
        assertEquals(2800L, coffee.amount.minor)
        assertEquals("28.00", coffee.amount.decimal())
        assertEquals(28L, Money.parse("28", "JPY").minor)
        assertEquals(1234L, Money.parse("1.234", "KWD").minor)
        for (value in listOf("-1", "0", "1.001", "1E8", "", "92233720368547758.08")) {
            assertThrows(IllegalArgumentException::class.java) { Money.parse(value) }
        }
    }

    @Test fun replayRequiresIdenticalContent() {
        assertTrue(Ledger.plan(coffee, existing = coffee).isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            Ledger.plan(coffee.copy(kind = Kind.INCOME), existing = coffee)
        }
    }

    @Test fun refundIsAnExpenseReduction() {
        val rows = Ledger.plan(coffee) + Ledger.plan(refund, original = coffee)
        assertEquals(2000L, rows.filter { it.role == Role.EXPENSE }.sumOf { it.minor })
        assertEquals(-2000L, rows.filter { it.role == Role.ACCOUNT }.sumOf { it.minor })
        assertTrue(Ledger.plan(refund, existing = refund, original = coffee, refunded = 2800).isEmpty())
    }

    @Test fun rejectMismatchedOrExcessRefund() {
        assertThrows(IllegalArgumentException::class.java) { Ledger.plan(refund) }
        assertThrows(IllegalArgumentException::class.java) { Ledger.plan(refund, original = coffee, refunded = 2001) }
        assertThrows(IllegalArgumentException::class.java) {
            Ledger.plan(refund.copy(amount = Money.parse("8", "HKD")), original = coffee)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Ledger.plan(refund.copy(account = "other"), original = coffee)
        }
    }

    @Test fun transferHasTwoBalancedAccountLines() {
        val transfer = coffee.copy(kind = Kind.TRANSFER, destination = "bank")
        val rows = Ledger.plan(transfer)
        assertEquals(listOf("cash", "bank"), rows.map { it.account })
        assertTrue(rows.all { it.role == Role.ACCOUNT })
        assertEquals(0L, rows.sumOf { it.minor })
        assertThrows(IllegalArgumentException::class.java) { Ledger.plan(transfer.copy(destination = "cash")) }
    }

    @Test fun incomeIsPositive() {
        assertEquals(2800L, Ledger.plan(coffee.copy(kind = Kind.INCOME)).single { it.role == Role.INCOME }.minor)
    }
}
