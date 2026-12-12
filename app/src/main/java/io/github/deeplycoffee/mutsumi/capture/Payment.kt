package io.github.deeplycoffee.mutsumi.capture

import io.github.deeplycoffee.mutsumi.ledger.Money
import java.security.MessageDigest
import java.time.ZoneId

enum class Source(val appId: String, val title: String, val account: String) {
    WeChat("com.tencent.mm", "微信支付", "wechat"),
    Alipay("com.eg.android.AlipayGphone", "支付宝", "alipay"),
    Bank("cmb.pb", "招商银行", "bank")
}

data class Payment(val id: String, val source: Source, val time: Long, val zone: String,
    val minor: Long?, val merchant: String?, val version: Int = 1)

// Only accept complete, anchored CNY debit templates. Never persist notification text.
object PaymentParser {
    private val debit = Regex("""(?:向([^，。\n]{1,32})付款成功|支付成功|消费成功|支出)[：: ]*(?:人民币|¥|￥)?([0-9]{1,12}(?:\.[0-9]{1,2})?|\*{2,8})元(?:[， ]商户[：:]([^，。\n]{1,32}))?(?:[， ](?:交易号|订单号)[：:]([a-zA-Z0-9_-]{4,64}))?[。]?""")
    fun parse(source: Source, key: String, time: Long, title: String, body: String): Payment? {
        if (time <= 0 || body.length > 200 || title != source.title ||
            listOf("验证码", "优惠", "失败", "取消", "待支付", "退款", "处理中").any(body::contains)) return null
        val match = debit.matchEntire(body.trim()) ?: return null
        val (payee, amount, shop, order) = match.destructured
        if (payee.isNotEmpty() && shop.isNotEmpty()) return null
        val minor = if (amount.startsWith("*")) null else
            runCatching { Money.parse(amount).minor }.getOrNull() ?: return null
        val merchant = (payee + shop).trim().ifEmpty { null }
        val identity = if (order.isNotEmpty()) "order/$order" else "event/$key/$time"
        val bytes = MessageDigest.getInstance("SHA-256").digest("${source.appId}/debit/$identity".toByteArray())
        val id = bytes.joinToString("") { "%02x".format(it) }
        return Payment(id, source, time, ZoneId.systemDefault().id, minor, merchant)
    }
}
