package io.github.deeplycoffee.mutsumi.capture

import io.github.deeplycoffee.mutsumi.ledger.Money
import java.security.MessageDigest
import java.time.ZoneId

enum class Source(val appId: String, val title: String, val account: String) {
    WeChat("com.tencent.mm", "微信支付", "wechat"),
    Alipay("com.eg.android.AlipayGphone", "支付宝", "alipay"),
    Bank("cmb.pb", "招商银行", "bank"),
    File("local-file", "账单文件", "cash"),
    Sms("bank-sms", "银行短信", "bank"),
    Receipt("wechat-page", "微信成功页", "wechat"),
    AlipayReceipt("alipay-page", "支付宝成功页", "alipay");

    val isPage get() = this == Receipt || this == AlipayReceipt
}

data class Payment(val id: String, val source: Source, val time: Long, val zone: String,
    val minor: Long?, val merchant: String?, val version: Int = 2,
    val eventId: String = id, val orderId: String? = null, val refund: Boolean = false, val income: Boolean = false)

// Only accept complete, anchored CNY templates. Never persist notification text.
object PaymentParser {
    private val paid = Regex("""(?:\[\d{1,4}条]微信支付[：:]\s*)?已(?:支付|扣费)\s*[¥￥]\s*([0-9]{1,12}(?:\.[0-9]{1,2})?|\*{2,8})元?""")

    fun wechat(key: String, time: Long, title: String, body: String): Payment? {
        if (title.trim() != Source.WeChat.title || body.length > 100) return null
        val amount = paid.matchEntire(body.trim())?.groupValues?.get(1) ?: return null
        return parse(Source.WeChat, key, time, title.trim(), "支付成功${amount}元")
    }

    private val debit = Regex("""(?:向([^，。\n]{1,32})付款成功|支付成功|消费成功|支出)[：: ]*(?:人民币|¥|￥)?([0-9]{1,12}(?:\.[0-9]{1,2})?|\*{2,8})元(?:[， ]商户[：:]([^，。\n]{1,32}))?(?:[， ](?:交易号|订单号)[：:]([a-zA-Z0-9_-]{4,64}))?[。]?""")
    private val credit = Regex("""退款到账[：: ]*(?:人民币|¥|￥)?([0-9]{1,12}(?:\.[0-9]{1,2})?|\*{2,8})元(?:[， ]商户[：:]([^，。\n]{1,32}))?(?:[， ]退款号[：:]([a-zA-Z0-9_-]{4,64}))?[。]?""")

    private val alipayNotice = Regex("""你有一笔([0-9]{1,12}(?:\.[0-9]{1,2})?)元的支出(?:[，,]点击领取\d{1,6}个支付宝积分)?。?""")
    private val cmbNotice = Regex("""您账户\d{4}于(?:0?[1-9]|1[0-2])月(?:0?[1-9]|[12]\d|3[01])日(?:[01]?\d|2[0-3]):[0-5]\d在支付宝快捷支付([0-9]{1,12}(?:\.[0-9]{1,2})?)元。?""")

    fun tradeNotice(source: Source, key: String, time: Long, title: String, body: String): Payment? {
        if (time <= 0 || body.length > 120) return null
        val pattern = when {
            source == Source.Alipay && title.trim() == "交易提醒" -> alipayNotice
            source == Source.Bank && title.trim() == source.title -> cmbNotice
            else -> return null
        }
        val value = pattern.matchEntire(body.filterNot { it.isWhitespace() })?.groupValues?.get(1) ?: return null
        val minor = runCatching { Money.parse(value).minor }.getOrNull()?.takeIf { it > 0 } ?: return null
        return create(source, "$key/$minor", time, minor, null)
    }

    fun parse(source: Source, key: String, time: Long, title: String, body: String): Payment? {
        tradeNotice(source,key,time,title,body)?.let { return it }
        if (time <= 0 || body.length > 200 || title != source.title ||
            listOf("验证码", "优惠", "失败", "取消", "待支付", "处理中").any(body::contains)) return null
        if (source == Source.WeChat && !body.startsWith("支付成功"))
            wechat(key, time, title, body)?.let { return it }
        val refund = body.trim().startsWith("退款到账")
        val match = (if (refund) credit else debit).matchEntire(body.trim()) ?: return null
        val (payee, amount, shop, order) = if (refund) listOf("") + match.groupValues.drop(1) else match.groupValues.drop(1)
        if (payee.isNotEmpty() && shop.isNotEmpty()) return null
        val minor = if (amount.startsWith("*")) null else
            runCatching { Money.parse(amount).minor }.getOrNull() ?: return null
        val merchant = (payee + shop).trim().ifEmpty { null }
        return create(source, key, time, minor, merchant, order, refund)
    }

    fun create(source: Source, key: String, time: Long, minor: Long?, merchant: String?,
        order: String = "", refund: Boolean = false): Payment {
        val direction = if (refund) "refund" else "debit"
        fun hash(value: String) = MessageDigest.getInstance("SHA-256")
            .digest("${source.appId}/$direction/$value".toByteArray()).joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
        val eventId = hash("event/$key/$time")
        val orderId = order.takeIf { it.isNotEmpty() }?.let { hash("order/$it") }
        return Payment(orderId ?: eventId, source, time, ZoneId.systemDefault().id, minor, merchant,
            version = 3, eventId = eventId, orderId = orderId, refund = refund)
    }
}
