package io.github.deeplycoffee.mutsumi

import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.capture.*
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.Money
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class CaptureTest {
    private fun sample(body: String, source: Source = Source.WeChat, time: Long = 1000) =
        PaymentParser.parse(source, "key", time, source.title, body)

    @Test fun onlyAnchoredDebitTemplatesAreCandidates() {
        for (source in Source.entries) {
            assertEquals(2800L, sample("支付成功28.00元", source)!!.minor)
            assertNull(sample("支付成功***元", source)!!.minor)
            for (noise in listOf("支付失败28元", "待支付28元", "余额28元", "验证码123456", "好友说支付成功28元",
                "支付成功28元，优惠2元", "支付成功0元", "支付成功28.009元"))
                assertNull(sample(noise, source))
            assertNull(PaymentParser.parse(source, "key", 1, "聊天", "支付成功28元"))
        }
    }

    @Test fun durableQueueReplayRuleAndAtomicConfirmation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "queue-" + UUID.randomUUID()
        var db = BookDatabase.open(context, name)
        try {
            val body = "支付成功28元，商户：雨窗咖啡，交易号：0001"
            val first = sample(body)!!
            val next = sample(body.replace("0001", "0002"))!!
            val bank = sample(body, Source.Bank)!!
            coroutineScope { repeat(8) { launch { db.receive(first) } } }
            db.close()
            db = BookDatabase.open(context, name)
            db.receive(sample(body, time = 2000)!!)
            assertEquals(1, db.inbox().count().first())
            assertEquals(0L, db.entries().netExpense("CNY"))
            val row = db.inbox().find(first.id)!!
            val money = Money.parse("28")
            assertTrue(runCatching { db.resolve(row, money, "missing", null, false) }.isFailure)
            assertEquals(row, db.inbox().find(first.id))
            val results = coroutineScope {
                List(4) { async { db.resolve(row, money, "wechat", "food", true) } }.awaitAll()
            }
            assertEquals(1, results.count { it })
            db.receive(next)
            db.receive(bank)
            assertEquals("food", db.inbox().find(next.id)!!.category)
            assertEquals(2, db.inbox().count().first())
            assertTrue(db.resolve(db.inbox().find(bank.id)!!, null, "", null, false))
            db.inbox().clear(Long.MAX_VALUE)
            db.receive(bank)
            db.receive(first)
            assertEquals(1, db.inbox().count().first())
            assertEquals(2800L, db.entries().netExpense("CNY"))
            assertEquals(-2800L, db.entries().balance("wechat", "CNY"))
        } finally {
            db.close()
            context.deleteDatabase(name)
            DatabaseKey(context, name).file.delete()
        }
        Unit
    }
}
