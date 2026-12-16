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

    @Test fun batchUndoProtectsExistingAndEditedRows() = scenario {
        val writer = LedgerWriter(this)
        writer.save(Request("manual", Kind.EXPENSE, amount))
        val file = BillFile.read(("日期,收支,金额,订单号\n2026-01-01,支出,28,A\n2026-01-02,支出,28,B\n" +
            "2026-01-03,收入,28,C").byteInputStream()).preview()
        val lines = previewWechat(file).lines
        assertEquals(3, queueWechat(lines, emptyMap(), "wechat"))
        val batch = inbox().batches().first().single()
        val rows = inbox().batchRows(batch.batch).sortedBy { it.time }
        assertTrue(resolve(rows.first(), amount, "wechat", null, false))
        assertTrue(resolve(rows.last(), amount, "wechat", null, false))
        val original = entries().find(inbox().find(rows.first().id)!!.entryId!!)!!
        val edited = writer.recategorize(listOf(original), "food")
        val span = Span.month(LocalDate.of(2026,1,1))
        val before = insights(span).first().breakdown(span)
        assertEquals(2800L, before.income)
        assertEquals(2, undoBatch(batch.batch))
        val after = insights(span).first().breakdown(span)
        assertEquals(0L, after.income)
        assertEquals(before.expense,after.expense)
        assertEquals(5600L, entries().netExpense("CNY"))
        assertEquals(-2800L, entries().balance("wechat", "CNY"))
        assertEquals(2, queueWechat(lines, emptyMap()))
        writer.replaceCategories(edited, listOf(original))
        assertEquals(original, entries().find(original.id))
        assertTrue(runCatching { writer.replaceCategories(edited, listOf(original)) }.isFailure)
        assertFalse(entries().find("manual")!!.voided)
    }

    @Test fun appDoesNotHandleImageShares() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setPackage(context.packageName)
        send.type = "image/png"
        assertNull(send.resolveActivity(context.packageManager))
        send.type = "text/plain"
        assertNotNull(send.resolveActivity(context.packageManager))
    }

    @Test fun tenThousandRowsCancelRetryAndUndo() = scenario {
        val bytes = buildString {
            appendLine("日期,收支,金额,商家,订单号")
            repeat(10000) { appendLine("2026-02-01,支出,${it+1}.00,咖啡,TEST$it") }
        }.toByteArray()
        val startMs = android.os.SystemClock.elapsedRealtime()
        val preview = previewWechat(BillFile.read(bytes.inputStream()).preview())
        val readMs = android.os.SystemClock.elapsedRealtime() - startMs
        assertEquals(10000, preview.fresh.size)
        assertTrue(runCatching {
            queueWechat(preview.lines, emptyMap()) { throw CancellationException() }
        }.isFailure)
        assertEquals(0, inbox().count().first())
        val writeStart = android.os.SystemClock.elapsedRealtime()
        assertEquals(10000, queueWechat(preview.lines, emptyMap()))
        val writeMs = android.os.SystemClock.elapsedRealtime() - writeStart
        android.util.Log.i("ImportTiming", "read=$readMs write=$writeMs")
        assertEquals(0, queueWechat(preview.lines, emptyMap()))
        assertEquals(10000, undoBatch(inbox().batches().first().single().batch))
        assertEquals(0, inbox().count().first())
    }

    @Test fun explicitMerchantCompletionRestoresManualNoteOnBatchUndo() = scenario {
        val writer = LedgerWriter(this)
        writer.save(Request("manual", Kind.EXPENSE, amount, date = LocalDate.of(2026,1,31)))
        val file = BillFile.read("日期,收支,金额,商家,订单号\n2026-01-31,支出,28,雨窗咖啡,A".byteInputStream()).preview()
        val preview = previewWechat(file)
        assertEquals(1, preview.possible)
        assertEquals(1, queueWechat(preview.lines, emptyMap()))
        val batch = inbox().batches().first().single()
        assertTrue(merge(inbox().batchRows(batch.batch).single(), "manual", complete = true))
        assertEquals("雨窗咖啡", entries().find("manual")!!.note)
        assertEquals(1, undoBatch(batch.batch))
        assertEquals("", entries().find("manual")!!.note)
        assertEquals(2800L, entries().netExpense("CNY"))
    }

    @Test fun templatesAndOverlappingImports() = scenario {
        val template = QuickTemplate("通勤", false, "alipay", "ride", "36")
        inbox().saveTemplate(template)
        assertEquals(template, inbox().templates().first().single())
        inbox().deleteTemplate(template)
        assertTrue(inbox().templates().first().isEmpty())
        val header = "日期,收支,金额,订单号\n"
        val a = "2026-01-01,支出,10,A\n"
        val b = "2026-01-02,支出,11,B\n"
        val c = "2026-01-03,支出,12,C\n"
        fun sheet(body: String) = BillFile.read((header + body).byteInputStream()).preview()
        assertEquals(2, queueWechat(previewWechat(sheet(a+b)).lines, emptyMap()))
        val second = previewWechat(sheet(b+c))
        assertEquals(1, second.known)
        assertEquals(1, queueWechat(second.lines, emptyMap()))
        assertEquals(3, inbox().count().first())
    }

    @Test fun batchReviewRollsBackStaleTailAndReversesAsOne() = scenario {
        val first = receive(event("已支付¥28.00"))!!
        val last = receive(event("已支付¥12.00", offset = -1000))!!
        val rows = listOf(first, last)
        assertTrue(runCatching { reviewBatch(listOf(first, last.copy(minor = 1234)), "food") }.isFailure)
        assertEquals(first, inbox().find(first.id))
        assertEquals(0L, entries().netExpense("CNY"))
        val posted = reviewBatch(rows, "food")
        assertEquals(4000L, entries().netExpense("CNY"))
        assertTrue(runCatching { reviewBatch(rows, "ride") }.isFailure)
        assertTrue(runCatching { undoReviews(listOf(first, posted.last())) }.isFailure)
        assertEquals(4000L, entries().netExpense("CNY"))
        undoReviews(posted)
        assertEquals(0L, entries().netExpense("CNY"))
        val ignored = reviewBatch(rows.map { inbox().find(it.id)!! }, null)
        assertEquals(0, inbox().count().first())
        undoReviews(ignored)
        assertEquals(2, inbox().count().first())
    }

    @Test fun instantExpenseCanBeReversedAndNeverPostsTwice() = scenario {
        val row = receive(event("已支付¥28.00"))!!
        val next = receive(event("已支付¥12.00", offset = -1000), now = row.received - 1)!!
        assertEquals(row, inbox().latestLive().first())
        val span = Span.month(row.localTime.toLocalDate())
        assertEquals(0L, insights(span).first().breakdown(span).expense)
        val posted = requireNotNull(quickPost(row, "food"))
        assertEquals(2800L, insights(span).first().breakdown(span).expense)
        assertNull(quickPost(row, "ride"))
        assertEquals(-2800L, entries().balance("wechat", "CNY"))
        assertEquals(next, inbox().latestLive().first())
        assertTrue(undo(posted))
        assertEquals(0L, insights(span).first().breakdown(span).expense)
        assertEquals(0L, entries().netExpense("CNY"))
        assertEquals(2, inbox().count().first())
    }

    @Test fun bankAppAndAlipayPairInEitherOrderWithoutDoubleCharging() = scenario {
        for ((index,value) in listOf("19.90","3.20").withIndex()) {
            val time = start + index * 900000L
            val ali = PaymentParser.parse(Source.Alipay,"a",time,"交易提醒",
                "你有一笔${value}元的支出，点击领取10个支付宝积分。")!!
            val bank = PaymentParser.parse(Source.Bank,"b",time + 3000,"招商银行",
                "您账户0000于1月31日18:32在支付宝快捷支付${value}元")!!
            val first = receive(if (index == 0) ali else bank)!!
            val second = receive(if (index == 0) bank else ali)!!
            assertNull(receive(ali))
            assertNull(receive(bank))
            assertEquals(second,inbox().related(first.id).first().single())
            assertNull(quickPost(first,"food"))
            assertTrue(resolve(first,Money.parse(value),"bank","food",false,paired = second))
            assertEquals(0,inbox().count().first())
        }
        assertEquals(2310L,entries().netExpense("CNY"))
    }

    @Test fun twoAmountOnlyAlertsNeedExplicitPairing() = scenario {
        val wx = receive(event("已支付¥28.00"))!!
        val sms = receive(PaymentParser.create(Source.Sms, "bank", start+120000, 2800, null))!!
        assertTrue(inbox().collision(wx.id).first())
        assertNull(quickPost(wx, "food"))
        assertEquals(sms, inbox().related(wx.id).first().single())
        assertTrue(resolve(wx, amount, "bank", "ride", false, paired = sms))
        assertEquals(2800L, entries().netExpense("CNY"))
        assertEquals(0, inbox().count().first())
    }

    @Test fun instantReviewRequiresLiveUnambiguousExpense() = scenario {
        val wx = receive(event("已支付¥28.00"))!!
        assertNull(quickPost(wx.copy(batch = "file"), "food"))
        assertNull(quickPost(wx.copy(refund = true), "food"))
        assertNull(quickPost(wx.copy(minor = null), "food"))
        assertNull(quickPost(wx, "salary"))
        val source = choices().find("wechat")!!
        choices().put(source.copy(archived = true))
        assertNull(quickPost(wx, "ride"))
        choices().put(source)
        val writer = LedgerWriter(this) { wx.localTime }
        assertTrue(writer.save(Request("manual", Kind.EXPENSE, amount)))
        assertNull(quickPost(wx, "ride"))
        assertEquals(2800L, entries().netExpense("CNY"))
    }

    @Test fun repeatedAmountsRankChoicesWithoutInventingAMerchant() = scenario {
        for (i in 1..2) {
            val previous = receive(event("已支付¥28.00", offset = -i*86400000L))!!
            requireNotNull(quickPost(previous, "ride"))
        }
        val row = receive(event("已支付¥28.00"))!!
        val history = inbox().habits(0, start).first()
        val first = row.shortcuts(defaults, history).first()
        assertEquals("ride", first.choice.id)
        assertEquals("同额常用", first.reason)
        assertNull(inbox().find(row.id)!!.merchant)
        assertEquals(1, inbox().count().first())
        assertEquals("food", row.copy(category = "food", merchant = "小店").shortcuts(defaults, history).first().choice.id)
    }
}
