package io.github.deeplycoffee.mutsumi.feature.entry

import io.github.deeplycoffee.mutsumi.capture.suggest
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ledger.Money
import java.time.LocalDate

data class QuickInput(val draft: Draft, val amounts: List<String>, val warning: String? = null)

private val date = Regex("""(20\d\d)[年./-](\d{1,2})[月./-](\d{1,2})日?""")
private val time = Regex("""\d{1,2}:\d{2}(:\d{2})?""")
private val amount = Regex("""(?<![\d.])(?:\d{1,3}(?:,\d{3})+|\d{1,12})(?:\.\d{1,2})?(?![\d.%])""")
private val paid = Regex("""(?:实际支付|实付|付款金额|支付金额|到账金额)[:：¥￥]*([\d,.]+)""")
private val merchant = Regex("""^(?:收款方|交易对方|商家名称|商家|商户)[:：]?(.+)$""")

fun quickInput(text: String, today: LocalDate = LocalDate.now(), screenshot: Boolean = false): QuickInput {
    val lines = text.take(4096).lines().map { it.replace(Regex("\\s+"), "") }.filter { it.isNotBlank() }
    val all = lines.joinToString("\n")
    if (listOf("失败","取消","待支付","验证码","处理中","退款","转账","还款").any(all::contains))
        return QuickInput(Draft(), emptyList(), "状态或类型需要核对，请手动记账")
    val account = when {
        "储蓄卡" in all || "银行卡" in all -> "bank"
        "信用卡" in all -> "credit"
        "支付宝" in all || "付款方式" in all -> "alipay"
        "微信" in all || "零钱" in all || "返回商家" in all -> "wechat"
        else -> "cash"
    }
    val income = listOf("收入","工资","奖金","到账","收款成功").any(all::contains)
    val match = date.find(all)
    val day = when {
        match != null -> runCatching {
            val (y, m, d) = match.destructured
            LocalDate.of(y.toInt(), m.toInt(), d.toInt())
        }.getOrNull()
        "前天" in all -> today.minusDays(2)
        "昨天" in all -> today.minusDays(1)
        else -> today
    }
    val clean = lines.filterNot { line -> listOf("卡号","尾号","订单号","交易号","积分","储蓄卡","信用卡(").any(line::contains) }
        .map { it.replace(date, "").replace(time, "") }
    val exact = clean.flatMap { paid.findAll(it).map { m -> m.groupValues[1] } }
    val raw = exact.ifEmpty {
        clean.filterNot { line -> listOf("余额","原价","优惠","手续费","折扣").any(line::contains) }
            .filter { !screenshot || '¥' in it || '￥' in it || "元" in it || it.matches(Regex("""\d+\.\d{2}""")) }
            .flatMap { line -> amount.findAll(line).map { it.value } }
    }
    val amounts = raw.mapNotNull { runCatching { Money.parse(it.replace(",", "")).decimal() }.getOrNull() }.distinct()
    val title = lines.indexOfFirst { "支付成功" in it || "付款成功" in it }
    val shop = lines.firstNotNullOfOrNull { merchant.matchEntire(it)?.groupValues?.get(1) }
        ?: lines.drop(if (title < 0) lines.size else title + 1).take(3)
            .map { it.substringBefore('¥').substringBefore('￥') }.firstOrNull {
                it.length in 2..60 && it !in listOf("完成","付款方式","返回商家","支付成功") &&
                    it.none(Char::isDigit) && !it.contains("银行")
            }
    val category = when {
        income -> when { "工资" in all -> "salary"; "奖金" in all -> "bonus"; else -> null }
        "打车" in all || "公交" in all -> "ride"
        listOf("早餐","午饭","晚餐","吃饭").any(all::contains) -> "food"
        else -> suggest(shop ?: all)
    }
    val warning = when {
        day == null -> "日期无效，请手动调整"
        amounts.size > 1 -> "发现多个金额，请选择实付金额"
        amounts.isEmpty() -> "未识别金额，可手动补全"
        screenshot && title < 0 -> "未读到支付成功标记，请核实状态"
        else -> null
    }
    return QuickInput(Draft(if (income) Kind.INCOME else Kind.EXPENSE, account, category = category,
        date = day ?: today, note = shop ?: if (screenshot) "" else text.trim().take(80)), amounts, warning)
}
