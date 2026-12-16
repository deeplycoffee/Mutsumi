package io.github.deeplycoffee.mutsumi

import io.github.deeplycoffee.mutsumi.capture.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.*

class FormatsTest {
    @Test fun appNoticesRequireSourceTitleAndExactAmount() {
        val trade = "你有一笔19.90元的支出，点击领取10个支付宝积分。"
        val bank = "您账户0000于12月16日08:48在支付宝快捷支付\n19.90元"
        fun read(source: Source, title: String, body: String) =
            PaymentParser.parse(source, "test", 1000, title, body)
        assertEquals(1990L,read(Source.Alipay,"交易提醒",trade)!!.minor)
        assertEquals(1990L,read(Source.Bank,"招商银行",bank)!!.minor)
        assertNull(read(Source.Bank,"招商银行",bank)!!.merchant)
        assertNull(read(Source.Bank,"交易提醒",trade))
        assertNull(read(Source.Alipay,"联系人",trade))
        assertNull(read(Source.Alipay,"交易提醒","点击领取10个支付宝积分。"))
        assertNull(read(Source.Alipay,"交易提醒",trade.replace("19.90","0.00")))
        assertNull(read(Source.Bank,"招商银行",bank + "失败"))
        assertNull(read(Source.Bank,"招商银行",bank.replace("08:48","29:66")))
    }

    @Test fun paidSummaryNeverMultipliesOrAcceptsChat() {
        fun parse(body: String) = PaymentParser.parse(Source.WeChat, "k", 2, "微信支付", body)
        assertEquals(2800L, parse("已支付¥28.00")!!.minor)
        assertEquals(2800L, parse("[9条]微信支付: 已扣费￥28.00")!!.minor)
        assertEquals(2800L, parse("[3条]微信支付：已支付¥28")!!.minor)
        assertNull(parse("[2条]好友: 已支付¥28"))
        assertNull(parse("已支付¥28 余额¥20"))
        assertNull(PaymentParser.wechat("k", 2, "联系人", "已支付¥28"))
    }

    @Test fun banksUseOnlyFinalDebit() {
        val boc = "您的借记卡账户0000，于1月2日网上支付支取人民币28.00元,交易后余额999.00【中国银行】"
        assertEquals(2800L, BankText.parse("95566", boc, 1)!!.minor)
        assertNull(BankText.parse("10000", boc, 1))
        assertNull(BankText.parse("95566", "验证码123456" + boc, 1))
        val prefix = "【招商银行】您账户0000于1月2日12:00在TEST SHOP"
        assertNull(BankText.parse("95555", prefix + "预授权冻结USD5.00（人民币28.00），请留意后续扣款通知。", 1))
        val final = BankText.parse("95555", prefix + "完成扣款人民币28.00（交易预授权时间1月1日12:00）", 1)!!
        assertEquals(2800L, final.minor)
        val icbc = BankText.parse("工商银行", "尾号0000卡1月2日 12:00支出(消费支付宝-雨窗咖啡（分店）)28.00元，余额999.00元。【工商银行】", 1)!!
        assertEquals("雨窗咖啡（分店）", icbc.merchant)
        assertEquals("food", suggest(icbc.merchant))
        assertNull(suggest("美团"))
    }

    @Test fun receiptNeedsBothControlsAndOneAmount() {
        val list = listOf("支付成功","雨窗食堂","¥","28.00","返回商家")
        assertEquals(2800L, ReceiptText.parse(list, 1)!!.minor)
        assertNull(ReceiptText.parse(list.dropLast(1), 1))
        assertNull(ReceiptText.parse(list + "消息", 1))
    }

    @Test fun wechatDoneAndEmbeddedLabels() {
        val receipt = ReceiptText.parse(listOf("微信支付", "支付成功", "雨窗书屋", "￥", "1.00", "完成"), 1)!!
        assertEquals("雨窗书屋", receipt.merchant)
        assertEquals(100L, receipt.minor)
        assertEquals(receipt, ReceiptText.parse(listOf("支付成功\n雨窗书屋\n￥1.00", "完成"), 1))
        assertNull(ReceiptText.parse(listOf("支付失败", "雨窗书屋", "￥1", "完成"), 1))
        assertNull(ReceiptText.parse(listOf("支付成功", "雨窗书屋", "￥1", "￥2", "完成"), 1))
    }

    @Test fun alipayUsesOnlyPaymentSection() {
        val lines = listOf("完成", "支付成功", "¥", "0.01", "测试平台商户", "￥0.01",
            "付款方式", "测试银行储蓄卡(0000)", "+10支付宝积分", "立即领取", "完成")
        val result = ReceiptText.parse(lines, 1, Source.AlipayReceipt)!!
        assertEquals(1L, result.minor)
        assertEquals("测试平台商户", result.merchant)
        assertEquals(Source.AlipayReceipt, result.source)
        assertNull(ReceiptText.parse(lines - "付款方式", 1, Source.AlipayReceipt))
        assertNull(ReceiptText.parse(lines - "测试平台商户", 1, Source.AlipayReceipt))
        assertNull(ReceiptText.parse(lines.map { it.replace("￥0.01", "￥3") }, 1, Source.AlipayReceipt))
        assertNull(ReceiptText.parse(lines, 1))
    }

    @Test fun xlsxPreservesOrderAndSkipsTransfers() {
        val names = "交易时间 交易类型 交易对方 商品 收/支 金额(元) 支付方式 当前状态 交易单号".split(" ")
        val data = listOf("45000.5","商户消费","测试食堂","商品","支出","28.00","零钱","支付成功","123456789012345678901234567890")
        val rows = listOf(names,data,data,data.toMutableList().apply { set(1,"转账") })
        val xml = rows.mapIndexed { idx, cells ->
            val cellsXml = cells.mapIndexed { col, value ->
                """<c r="${'A'+col}${idx+1}" t="inlineStr"><is><t>$value</t></is></c>"""
            }.joinToString("")
            """<row r="${idx+1}">$cellsXml</row>"""
        }.joinToString("")
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use {
            it.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            it.write("<worksheet>$xml</worksheet>".toByteArray())
        }
        val preview = WechatSheet.read(buffer.toByteArray().inputStream())
        assertEquals(1, preview.skipped)
        assertEquals(2800L, preview.payments.single().minor)
        assertEquals(PaymentParser.parse(Source.WeChat, "k", 2, "微信支付",
            "支付成功28元，交易号：" + data.last())!!.id, preview.payments.single().id)
    }
}
