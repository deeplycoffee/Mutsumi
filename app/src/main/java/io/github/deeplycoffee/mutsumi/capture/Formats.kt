package io.github.deeplycoffee.mutsumi.capture

import io.github.deeplycoffee.mutsumi.ledger.Money

object BankText {
    private const val number = """([0-9]{1,12}(?:\.[0-9]{1,2})?)"""
    private const val date = """\d{1,2}月\d{1,2}日"""
    private val boc = Regex("""您的借记卡账户\d{4}[，,]于${date}网上支付支取人民币${number}元[，,]交易后余额[\d.]+元?。?【中国银行】""")
    private val cmb = Regex("""【招商银行】您账户\d{4}于${date}\d{1,2}:\d{2}在(.{1,100})完成扣款人民币$number(?:[（(]交易预授权时间${date}\d{1,2}:\d{2}[）)])?。?""")
    private val icbc = Regex("""尾号\d{4}卡${date}\d{1,2}:\d{2}支出[(（]消费(.{1,100})[)）]${number}元[，,]余额[\d.]+元。?【工商银行】""")

    fun parse(sender: String, body: String, time: Long): Payment? {
        if (body.length > 320 || time <= 0 || listOf("验证码","冻结","失败","撤销","退款").any(body::contains)) return null
        val bank = when (sender.trim().removePrefix("+86")) {
            "95566", "中国银行" -> "95566" to boc
            "95555", "招商银行" -> "95555" to cmb
            "95588", "工商银行" -> "95588" to icbc
            else -> return null
        }
        val match = bank.second.matchEntire(body.filterNot { it.isWhitespace() }) ?: return null
        val minor = runCatching { Money.parse(match.groupValues.last()).minor }.getOrNull() ?: return null
        val merchant = if (bank.second == boc) null else match.groupValues[1]
            .removePrefix("支付宝-").removePrefix("微信支付-").substringBefore('\\').take(64).ifBlank { null }
        return PaymentParser.create(Source.Sms, bank.first + "/" + minor, time, minor, merchant)
    }
}

object ReceiptText {
    private val amount = Regex("""[¥￥]\s*([0-9]{1,12}(?:\.[0-9]{1,2})?)""")
    fun parse(lines: List<String>, time: Long): Payment? {
        if (lines.size !in 4..12 || lines.first() != "支付成功" || lines.last() != "返回商家") return null
        val shop = lines[1]
        if (shop.length !in 1..48 || shop.any { it in "¥￥\n" } || shop.all(Char::isDigit)) return null
        val value = amount.matchEntire(lines.subList(2, lines.lastIndex).joinToString("")) ?: return null
        val minor = runCatching { Money.parse(value.groupValues[1]).minor }.getOrNull() ?: return null
        return PaymentParser.create(Source.Receipt, "page", time, minor, shop)
    }
}

fun suggest(shop: String?): String? = when {
    shop == null -> null
    listOf("咖啡", "餐厅", "食堂", "奶茶", "美团外卖", "饿了么", "麦当劳", "肯德基").any(shop::contains) -> "food"
    listOf("地铁", "公交", "滴滴出行", "哈啰普惠", "出租车").any(shop::contains) -> "ride"
    listOf("超市", "便利店").any(shop::contains) -> "daily"
    listOf("电影院", "影城", "游戏").any(shop::contains) -> "fun"
    else -> null
}
