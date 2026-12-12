package io.github.deeplycoffee.mutsumi

import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class DatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private suspend fun withDatabase(name: String, test: suspend (BookDatabase) -> Unit) {
        val db = BookDatabase.open(context, name)
        try {
            test(db)
        } finally {
            db.close()
        }
    }

    @Test fun openDesktopFixture() {
        // Generated with the desktop JDK provider and synthetic data.
        val sample = "HC8zHb99Q/VgnFslOtbhCIfJcmfeX/4520/cGEqq4CqK53uD5trn5uMXG7zxNnh6NAQ+OQ=="
        val data = java.util.Base64.getDecoder().decode(sample)
        assertArrayEquals("CNY,2800".toByteArray(), BackupProbe.open(data, "probe-only".toCharArray()))
    }

    @Test fun durableIdempotentAndAtomic() = runBlocking {
        val name = "probe-" + UUID.randomUUID()
        val key = DatabaseKey(context, name)
        val coffee = Request("coffee", Kind.EXPENSE, Money.parse("28"))
        try {
            withDatabase(name) { db ->
                val writer = LedgerWriter(db)
                coroutineScope {
                    val results = List(8) { async(Dispatchers.IO) { writer.save(coffee) } }.awaitAll()
                    assertEquals(1, results.count { it })
                }
                db.openHelper.writableDatabase.execSQL(
                    "CREATE TRIGGER rollback_probe BEFORE INSERT ON posting " +
                        "BEGIN SELECT RAISE(ABORT, 'rollback'); END"
                )
                assertTrue(runCatching { writer.save(coffee.copy(id = "failed")) }.isFailure)
                assertNull(db.entries().find("failed"))
                db.openHelper.writableDatabase.execSQL("DROP TRIGGER rollback_probe")
                val refund = Request("refund", Kind.REFUND, Money.parse("8"), originalId = coffee.id)
                writer.save(refund)
                assertTrue(runCatching { writer.save(refund.copy(id = "over", amount = Money.parse("21"))) }.isFailure)
            }
            val file = context.getDatabasePath(name)
            val header = ByteArray(16)
            file.inputStream().use { assertEquals(header.size, it.read(header)) }
            assertFalse(String(header).startsWith("SQLite format"))
            val wrapped = key.file.readBytes()
            key.file.delete()
            assertTrue(runCatching { key.load() }.isFailure)
            assertTrue(file.exists())
            key.file.writeBytes(wrapped)
            withDatabase(name) { db ->
                assertEquals(2000L, db.entries().netExpense("CNY"))
                assertEquals(-2000L, db.entries().balance("cash", "CNY"))
                assertFalse(LedgerWriter(db).save(coffee))
            }
        } finally {
            context.deleteDatabase(name)
            key.file.delete()
        }
        Unit
    }
}
