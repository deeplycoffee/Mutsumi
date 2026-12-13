package io.github.deeplycoffee.mutsumi

import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.capture.*
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.time.*
import java.util.UUID

class ReconcileTest {
    private fun scenario(block: suspend BookDatabase.() -> Unit) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "case-" + UUID.randomUUID()
        val db = BookDatabase.open(context, name)
        try {
            db.block()
        } finally {
            db.close()
            context.deleteDatabase(name)
            DatabaseKey(context, name).file.delete()
        }
    }

    private val start = Instant.parse("2026-01-31T10:32:00Z").toEpochMilli()
    private val coffee = "支付成功28元，商户：雨窗咖啡"
    private val amount = Money.parse("28")
    private fun event(body: String, source: Source = Source.WeChat, offset: Long = 0) =
        PaymentParser.parse(source, "key", start + offset, source.title, body)!!.copy(zone = "UTC")

    @Test fun updateAndSeparateOrders() = scenario {
        val hidden = event("支付成功***元")
        receive(hidden)
        receive(event("$coffee，交易号：1234"))
        receive(event("$coffee，交易号：1234", offset = 1000))
        receive(event("$coffee，交易号：2345"))
        assertEquals(2, inbox().count().first())
        val row = inbox().find(hidden.id)!!
        assertEquals(2800L, row.minor)
        assertTrue(resolve(row, null, "", null, false))
        receive(event("$coffee，交易号：1234", offset = 2000))
        assertEquals(1, inbox().count().first())
        assertTrue(undo(inbox().find(hidden.id)!!))
        assertFalse(undo(row))
        assertTrue(resolve(inbox().find(hidden.id)!!, amount, "wechat", null, false))
        val second = inbox().find(event("$coffee，交易号：2345").id)!!
        assertTrue(inbox().matches(second.id, 2800).first().isEmpty())
        assertTrue(resolve(second, amount, "wechat", null, false))
        assertEquals(5600L, entries().netExpense("CNY"))
    }

    @Test fun manualPaymentAndMaskedAlert() = scenario {
        val whenPaid = Instant.ofEpochMilli(start).atZone(ZoneId.of("UTC"))
        val writer = LedgerWriter(this) { whenPaid }
        val alert = requireNotNull(receive(event("支付成功***元", Source.Bank, 120000)))
        assertTrue(writer.save(Request("manual", Kind.EXPENSE, amount)))
        assertFalse(resolve(alert, amount, "bank", null, false))
        assertTrue(merge(alert, "manual", 2800))
        assertTrue(undo(inbox().find(alert.id)!!))
        assertEquals(1, inbox().records(0, 10, true, 1).first().size)
        val late = requireNotNull(receive(event(coffee, Source.Alipay, 120001)))
        val refund = requireNotNull(receive(event("退款到账28元")))
        assertTrue(inbox().matches(late.id, 2800).first().isEmpty())
        assertTrue(inbox().matches(refund.id, 2800).first().isEmpty())
        assertEquals(2800L, entries().netExpense("CNY"))
    }

    @Test fun noticeAndReceiptBecomeOneOnExplicitPairing() = scenario {
        val notice = requireNotNull(receive(event("已支付¥28.00")))
        val page = requireNotNull(receive(ReceiptText.parse(
            listOf("支付成功", "雨窗咖啡", "¥28.00", "返回商家"), start + 400)!!))
        assertEquals("food", page.category)
        assertEquals(page, inbox().related(notice.id).first().single())
        assertFalse(resolve(notice, Money.parse("30"), "wechat", "food", false, paired = page))
        assertTrue(resolve(notice, amount, "wechat", "food", false, paired = page))
        assertEquals(0, inbox().count().first())
        assertEquals(2800L, entries().netExpense("CNY"))
        val id = inbox().find(page.id)!!.entryId!!
        assertTrue(entries().find(id)!!.note.contains("雨窗咖啡"))
        assertEquals(2, inbox().linked(id))
        assertFalse(resolve(page, amount, "wechat", "food", false))
    }

    @Test fun delayedBankTextCanBeLinkedToAlipayPage() = scenario {
        val page = requireNotNull(receive(ReceiptText.parse(
            listOf("完成", "支付成功", "￥28.00", "测试商户", "¥28.00", "付款方式", "测试银行(0000)", "完成"),
            start, Source.AlipayReceipt)!!))
        val bank = requireNotNull(receive(BankText.parse("95566",
            "您的借记卡账户0000，于1月31日网上支付支取人民币28.00元,交易后余额999.00【中国银行】",
            start + 90000)!!))
        assertEquals(page, inbox().related(bank.id).first().single())
        assertTrue(resolve(bank, amount, "bank", null, false, paired = page))
        val id = inbox().find(page.id)!!.entryId!!
        assertEquals(2, inbox().linked(id))
        assertEquals(-2800L, entries().balance("bank", "CNY"))
        assertEquals(0L, entries().balance("alipay", "CNY"))
        assertFalse(entries().find(id)!!.note.contains("0000"))
    }

    @Test fun separateUndoMergeAndRefund() = scenario {
        val first = event(coffee)
        val bank = event(coffee, Source.Bank, 60000)
        receive(first)
        receive(bank)
        assertTrue(resolve(inbox().find(first.id)!!, amount, "wechat", "food", false))
        val second = inbox().find(bank.id)!!
        val target = inbox().matches(second.id, 2800).first().single()
        assertEquals(2800L, entries().netExpense("CNY"))
        assertTrue(resolve(second, amount, "bank", null, false, compared = listOf(target.id)))
        assertEquals(5600L, entries().netExpense("CNY"))
        val separate = inbox().find(bank.id)!!
        assertTrue(undo(separate))
        assertFalse(LedgerWriter(this).restore(listOf(separate.entryId!!)))
        assertEquals(2800L, entries().netExpense("CNY"))
        assertFalse(merge(second, target.id))
        val fresh = inbox().find(bank.id)!!
        val attempts = coroutineScope { List(4) { async { merge(fresh, target.id) } }.awaitAll() }
        assertEquals(1, attempts.count { it })
        assertFalse(undo(inbox().find(first.id)!!))
        assertTrue(undo(inbox().find(bank.id)!!))
        assertTrue(merge(inbox().find(bank.id)!!, target.id))
        assertEquals(2800L, entries().netExpense("CNY"))
        val refund = event("退款到账8元，退款号：1234", offset = 86400000)
        receive(refund)
        val row = inbox().find(refund.id)!!
        assertTrue(runCatching { resolve(row, Money.parse("29"), "", null, false, target.id) }.isFailure)
        assertTrue(resolve(row, Money.parse("8"), "", null, false, target.id))
        assertEquals(2000L, entries().netExpense("CNY"))
        assertEquals(2800L, overview(YearMonth.of(2026, 1)).first().totals.expense)
        assertEquals(-800L, overview(YearMonth.of(2026, 2)).first().totals.expense)
        assertTrue(undo(inbox().find(row.id)!!))
        assertEquals(2800L, entries().netExpense("CNY"))
    }

    @Test fun completeAmountOnlyAndRememberExactShop() = scenario {
        val payment = PaymentParser.create(Source.WeChat, "notice", start, 2800, null)
        val row = receive(payment)!!
        assertEquals(row, inbox().records(0, 10, true, 2).first().single())
        choices().put(Choice("pet", Group.EXPENSE, "猫咪"))
        assertTrue(resolve(row, amount, "wechat", "pet", true, enteredShop = "  雨窗小店 "))
        assertFalse(resolve(row, amount, "wechat", "pet", true))
        assertNull(receive(payment))
        assertEquals("雨窗小店", inbox().recentShops(0).first().single())
        assertEquals("pet", suggestedCategory("雨窗小店"))
        assertNull(suggestedCategory("月光小店"))
        assertEquals(2800L, entries().netExpense("CNY"))
        assertTrue(undo(inbox().find(row.id)!!))
        assertEquals(0L, entries().netExpense("CNY"))
        assertEquals("雨窗小店", inbox().find(row.id)!!.merchant)
    }

    @Test fun filePreviewSeparatesKnownFromPossibleAndRollsBack() = scenario {
        receive(PaymentParser.create(Source.Sms, "sms", start, 2800, null))
        val one = event("$coffee，交易号：1234")
        val two = event("支付成功28元，商户：月光小店，交易号：2345", offset = 121000)
        val file = SheetPreview(listOf(one, two), 0, emptyList(), duplicates = 1)
        val preview = previewWechat(file)
        assertEquals(1, preview.possible)
        assertEquals(1, preview.known)
        assertEquals(two, preview.fresh.single().payment)
        assertEquals(2800L, preview.distribution(setOf(two.id), emptyMap())[null])
        assertEquals(1, inbox().count().first())
        assertTrue(runCatching { queueWechat(preview.lines, mapOf(two.id to "missing")) }.isFailure)
        assertEquals(1, inbox().count().first())
        choices().put(Choice("home", Group.EXPENSE, "居住"))
        assertEquals(2, queueWechat(preview.lines, mapOf(two.id to "home")))
        assertEquals("home", inbox().find(two.id)!!.category)
        assertEquals(0, queueWechat(preview.lines, emptyMap()))
        assertEquals(3, previewWechat(file).known)
        assertEquals(0L, entries().netExpense("CNY"))
    }
}
