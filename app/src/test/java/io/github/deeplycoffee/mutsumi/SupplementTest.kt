package io.github.deeplycoffee.mutsumi

import io.github.deeplycoffee.mutsumi.capture.*
import io.github.deeplycoffee.mutsumi.feature.entry.quickInput
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SupplementTest {
    @Test fun sentenceAndScreenshot() {
        val input = quickInput("昨天支付宝打车 36", LocalDate.of(2026,1,1))
        assertEquals("36.00", input.amounts.single())
        assertEquals("alipay", input.draft.account)
        assertEquals("ride", input.draft.category)
        assertEquals("2025-12-31", input.draft.date.toString())
        val receipt = quickInput("支付成功\n雨窗咖啡\n¥39.00\n实付 ¥36.00\n余额 9元", screenshot = true)
        assertEquals("雨窗咖啡", receipt.draft.note)
        assertEquals("36.00", receipt.amounts.single())
        assertTrue(quickInput("支付失败 ¥20").amounts.isEmpty())
        assertEquals(2, quickInput("¥30 ¥36", screenshot = true).amounts.size)
    }

    @Test fun csvEncodingQuotesAndReplays() {
        val csv = "明细\n交易时间,交易对方,收/支,金额（元）,交易状态,交易订单号\n" +
            "2026/1/2 09:45,\"小店,东区\",支出,12.30,交易成功,abc123\n" +
            "2026/1/2 09:45,小店,支出,7,交易关闭,abc124\n" +
            "2026/2/30,小店,收入,2,成功,abc125"
        for (encoding in listOf("UTF-8","GB18030")) {
            val bill = BillFile.read(csv.byteInputStream(charset(encoding))).preview()
            assertEquals(listOf(5), bill.invalid)
            assertEquals(1, bill.skipped)
            val p = bill.payments.single()
            assertEquals(Source.Alipay, p.source)
            assertEquals("小店,东区", p.merchant)
            assertEquals(1230L, p.minor)
        }
    }

    @Test fun customColumnsAndUnsupportedCurrency() {
        val data = "when,what,value,币种\n2026-01-12,收入,23,CNY\n2026-01-12,收入,25,USD"
        val input = BillFile.read(data.byteInputStream())
        val fields = input.mapping + mapOf("日期" to 0, "收支" to 1, "金额" to 2)
        val result = input.preview(fields)
        assertTrue(result.payments.single().income)
        assertEquals(listOf(3), result.invalid)
        assertEquals(result, BillFile.read(data.byteInputStream()).preview(fields))
    }
}
