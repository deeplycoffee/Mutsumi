package io.github.deeplycoffee.mutsumi.ledger

import org.junit.Assert.*
import org.junit.Test

class MovementTest {
    @Test fun feeIsSeparateAndReplayIsEmpty() {
        for (kind in listOf(Kind.TRANSFER, Kind.REPAYMENT)) {
            val payment = Request("p", kind, Money.parse("500"), "bank", "credit", fee = 200)
            val lines = Ledger.plan(payment)
            assertEquals(listOf(-50000L, 50000L, -200L, 200L), lines.map { it.minor })
            assertEquals(200L, lines.single { it.role == Role.EXPENSE }.minor)
            assertTrue(Ledger.plan(payment, existing = payment).isEmpty())
            assertThrows(IllegalArgumentException::class.java) {
                Ledger.plan(payment.copy(fee = 0), existing = payment)
            }
        }
    }

    @Test fun rejectUnsafeRequests() {
        val pay = Request("p", Kind.REPAYMENT, Money.parse("5"), "bank", "credit")
        for (invalid in listOf(pay.copy(destination = "bank"), pay.copy(fee = -1),
            pay.copy(fee = Long.MAX_VALUE), pay.copy(category = "ride"),
            pay.copy(kind = Kind.EXPENSE, destination = null, fee = 1))) {
            assertThrows(IllegalArgumentException::class.java) { Ledger.plan(invalid) }
        }
    }
}
