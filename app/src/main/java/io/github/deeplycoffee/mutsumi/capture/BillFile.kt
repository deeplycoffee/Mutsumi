package io.github.deeplycoffee.mutsumi.capture

import io.github.deeplycoffee.mutsumi.ledger.Money
import java.io.InputStream
import java.math.RoundingMode
import java.nio.charset.CharacterCodingException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.time.*
import java.time.format.DateTimeFormatter

private val columns = linkedMapOf(
    "日期" to listOf("交易时间","交易创建时间","付款时间","日期","时间","记账日","date"),
    "金额" to listOf("金额(元)","金额（元）","金额","交易金额","amount"),
    "收支" to listOf("收/支","收支","方向","类型","type"),
    "商家" to listOf("交易对方","商家","商户","对方","merchant"),
    "订单" to listOf("交易单号","交易订单号","支付宝交易号","交易号","订单号","稳定ID","id"),
    "状态" to listOf("当前状态","交易状态","状态","status"),
    "币种" to listOf("币种","货币","currency")
)
private val zone = ZoneId.of("Asia/Shanghai")
private val dateFormat = DateTimeFormatter.ofPattern("uuuu-M-d[ H:mm[:ss]]")
    .withResolverStyle(java.time.format.ResolverStyle.STRICT)

private fun billTime(value: String): Long {
    val date = if (value.matches(Regex("""[0-9]{5}(?:\.[0-9]{1,16})?"""))) {
        val seconds = value.toBigDecimal().multiply(86400.toBigDecimal()).setScale(0, RoundingMode.HALF_UP)
        LocalDate.of(1899, 12, 30).atStartOfDay().plusSeconds(seconds.longValueExact())
    } else {
        val normalized = value.replace('/', '-').replace('T', ' ')
        if (' ' in normalized) LocalDateTime.parse(normalized, dateFormat)
        else LocalDate.parse(normalized, dateFormat).atStartOfDay()
    }
    require(date.year in 1900..2200)
    return date.atZone(zone).toInstant().toEpochMilli()
}

class BillFile private constructor(val header: List<String>, private val rows: List<Pair<Int, List<String>>>,
    private val hash: String) {
    val mapping = columns.mapValues { (_, names) -> header.indexOfFirst { it in names } }
    val source = when {
        "交易单号" in header && "交易类型" in header -> Source.WeChat
        "交易订单号" in header || "支付宝交易号" in header || "交易创建时间" in header -> Source.Alipay
        else -> Source.File
    }

    fun retry(numbers: Set<Int>) = BillFile(header, rows.filter { it.first in numbers }, hash)

    fun preview(fields: Map<String, Int> = mapping, check: () -> Unit = {}): SheetPreview {
        require(listOf("日期","金额","收支").all { fields.getValue(it) in header.indices })
        val used = fields.values.filter { it >= 0 }
        require(used.distinct().size == used.size)
        val payments = linkedMapOf<String, Payment>()
        val invalid = mutableListOf<Int>()
        var skipped = 0
        var repeats = 0
        for ((number, cells) in rows) {
            check()
            fun field(key: String) = cells.getOrNull(fields.getValue(key)).orEmpty()
            val state = field("状态")
            val type = cells.getOrNull(header.indexOf("交易类型")).orEmpty()
            val direction = field("收支")
            val refund = direction == "退款" || type.contains("退款") || state == "退款成功"
            if (type in listOf("转账","信用卡还款","零钱提现","充值") || (fields.getValue("状态") >= 0 && state.isBlank())) {
                skipped++
                continue
            }
            val income = direction in listOf("收入","入账","INCOME") && !refund
            if (state !in listOf("", "成功","支付成功","交易成功","已转账","已收钱","退款成功","已完成","已入账") ||
                (source == Source.WeChat && !refund && !income && type !in listOf("商户消费","扫二维码付款")) ||
                (!income && !refund && direction !in listOf("支出","付款","EXPENSE"))) {
                skipped++
                continue
            }
            try {
                require(field("币种").uppercase() in listOf("", "人民币","CNY","RMB"))
                val time = billTime(field("日期"))
                val amount = field("金额").trimStart('¥','￥','+','-').trim()
                require(amount.matches(Regex("""(?:\d+|\d{1,3}(?:,\d{3})+)(?:\.\d{1,2})?""")))
                val minor = Money.parse(amount.replace(",", "")).minor
                val shop = field("商家").takeIf { it.isNotBlank() && it != "/" }
                require(shop == null || shop.length <= 80 && shop.none(Char::isISOControl))
                val order = field("订单").ifBlank {
                    require(source == Source.File)
                    "$hash/$number"
                }
                require(order.length <= 100 && order.none(Char::isISOControl))
                if (source != Source.File) require(order.matches(Regex("[a-zA-Z0-9_-]{4,100}")))
                val key = if (income) "income/$order" else order
                val p = PaymentParser.create(source, "file/$key", time, minor, shop, key, refund)
                    .copy(zone = zone.id, income = income)
                val old = payments.putIfAbsent(p.id, p)
                if (old != null) {
                    require(old == p)
                    repeats++
                }
            } catch (_: RuntimeException) { invalid.add(number) }
        }
        return SheetPreview(payments.values.toList(), skipped, invalid, repeats)
    }

    companion object {
        fun read(input: InputStream, check: () -> Unit = {}): BillFile {
            val data = input.buffered()
            data.mark(4)
            val zip = data.read() == 80 && data.read() == 75
            data.reset()
            val digest = MessageDigest.getInstance("SHA-256")
            val stream = DigestInputStream(data, digest)
            val rows = mutableListOf<Pair<Int, List<String>>>()
            fun accept(number: Int, cells: List<String>) {
                check()
                if (cells.size >= 2) rows.add(number to cells)
                require(rows.size <= 10050)
            }
            if (zip) WechatSheet.rows(stream, ::accept)
            else {
                data.mark(8 * 1024 * 1024 + 1)
                try { csv(stream, "UTF-8", ::accept) }
                catch (_: CharacterCodingException) {
                    data.reset()
                    digest.reset()
                    rows.clear()
                    csv(stream, "GB18030", ::accept)
                }
            }
            val index = rows.take(50).indexOfFirst { (_, cells) ->
                columns.values.count { names -> cells.any { it in names } } >= 3
            }.coerceAtLeast(0)
            require(rows.size > index + 1)
            val hash = digest.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
            return BillFile(rows[index].second, rows.drop(index + 1), hash)
        }
    }
}

// Quoted commas, escaped quotes and newlines. Report the physical first line of each record.
private fun csv(input: InputStream, encoding: String, accept: (Int, List<String>) -> Unit) {
    val reader = java.io.InputStreamReader(input, charset(encoding).newDecoder()).buffered()
    val cells = mutableListOf<String>()
    val value = StringBuilder()
    var quoted = false
    var line = 1
    var start = 1
    var count = 0
    fun endCell() {
        require(cells.size < 64)
        cells.add(value.toString().trim())
        value.clear()
    }
    while (true) {
        val c = reader.read()
        if (c == -1) break
        require(++count <= 4_000_000 && value.length <= 4096 && line <= 20000)
        when (val ch = c.toChar()) {
            '\uFEFF', '\r' -> Unit
            '"' -> {
                reader.mark(1)
                if (quoted && reader.read() == 34) value.append('"')
                else { reader.reset(); quoted = !quoted }
            }
            ',' -> if (quoted) value.append(ch) else endCell()
            '\n' -> {
                line++
                if (quoted) value.append(ch) else {
                    endCell()
                    accept(start, cells.toList())
                    cells.clear()
                    start = line
                }
            }
            else -> value.append(ch)
        }
    }
    require(!quoted)
    if (cells.isNotEmpty() || value.isNotEmpty()) { endCell(); accept(start, cells) }
}
