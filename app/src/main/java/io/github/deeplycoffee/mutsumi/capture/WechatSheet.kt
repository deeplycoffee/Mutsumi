package io.github.deeplycoffee.mutsumi.capture

import io.github.deeplycoffee.mutsumi.ledger.Money
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.math.RoundingMode
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

data class SheetPreview(val payments: List<Payment>, val skipped: Int, val invalid: List<Int>, val duplicates: Int = 0)

// Only the first sheet of the WeChat export. Never evaluate formulas or extract paths.
object WechatSheet {
    private const val STRINGS = "xl/sharedStrings.xml"
    private const val SHEET = "xl/worksheets/sheet1.xml"
    private val header = listOf("交易时间","交易类型","交易对方","商品","收/支","金额(元)","支付方式","当前状态","交易单号")
    private val zone = ZoneId.of("Asia/Shanghai")

    fun read(input: InputStream): SheetPreview {
        val parts = mutableMapOf<String, String>()
        ZipInputStream(input.buffered()).use { zip ->
            var remaining = 8 * 1024 * 1024
            var count = 0
            val buffer = ByteArray(8192)
            while (true) {
                val name = zip.nextEntry?.name ?: break
                require(++count <= 80)
                val bytes = java.io.ByteArrayOutputStream()
                val wanted = name == STRINGS || name == SHEET
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    remaining -= n
                    require(remaining >= 0)
                    if (wanted) bytes.write(buffer, 0, n)
                }
                if (wanted) {
                    val xml = bytes.toString("UTF-8")
                    require("<!DOCTYPE" !in xml && "<!ENTITY" !in xml && name !in parts)
                    parts[name] = xml
                }
            }
        }
        val strings = mutableListOf<String>()
        val payments = mutableListOf<Payment>()
        val invalid = mutableListOf<Int>()
        var found = false
        var skipped = 0
        val parser = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser()
        for (part in listOf(STRINGS, SHEET)) {
            val xml = parts[part] ?: continue
            parser.parse(InputSource(xml.reader()), object : DefaultHandler() {
                val cells = MutableList(9) { "" }
                var index = -1
                var type = ""
                var row = 0
                var text = false
                val value = StringBuilder()
                override fun startElement(uri: String, local: String, q: String, a: Attributes) {
                    when (local) {
                        "row" -> {
                            cells.fill("")
                            row = a.getValue("r").toInt()
                            require(row in 1..10000)
                        }
                        "si" -> value.clear()
                        "c" -> {
                            value.clear()
                            type = a.getValue("t").orEmpty()
                            val ref = a.getValue("r").takeWhile { it.isLetter() }
                            index = if (ref.length == 1) ref.first() - 'A' else -1
                        }
                        "v", "t" -> text = true
                        "f" -> error("不支持公式")
                    }
                }
                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (text) value.append(ch, start, length)
                    require(value.length <= 4096)
                }
                override fun endElement(uri: String, local: String, q: String) {
                    when (local) {
                        "si" -> {
                            require(strings.size < 80000)
                            strings.add(value.toString().trim())
                        }
                        "v", "t" -> text = false
                        "c" -> if (index in cells.indices) {
                            cells[index] = when {
                                type == "s" -> strings[value.toString().toInt()]
                                index == 8 && type !in listOf("inlineStr","str") -> ""
                                else -> value.toString().trim()
                            }
                        }
                        "row" -> when {
                            !found -> found = cells == header
                            cells[4] != "支出" || cells[7] !in listOf("支付成功", "已转账")
                                || cells[1] !in listOf("商户消费", "扫二维码付款") -> skipped++
                            else -> runCatching { payment(cells) }
                                .onSuccess { payments.add(it) }.onFailure { invalid.add(row) }
                        }
                    }
                }
            })
        }
        require(found)
        val unique = payments.distinctBy { it.id }
        return SheetPreview(unique, skipped, invalid, payments.size - unique.size)
    }

    private fun payment(row: List<String>): Payment {
        val date = if ('-' in row[0]) LocalDateTime.parse(row[0], DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss"))
        else {
            require(row[0].matches(Regex("""[0-9]{5}(?:\.[0-9]{1,16})?""")))
            val seconds = row[0].toBigDecimal().multiply(86400.toBigDecimal()).setScale(0, RoundingMode.HALF_UP)
            LocalDate.of(1899, 12, 30).atStartOfDay().plusSeconds(seconds.longValueExact())
        }
        val time = date.atZone(zone).toInstant().toEpochMilli()
        val minor = Money.parse(row[5].removePrefix("¥").removePrefix("￥")).minor
        val order = row[8]
        require(order.matches(Regex("[a-zA-Z0-9_-]{4,64}")) && row[2].length in 1..80)
        return PaymentParser.create(Source.WeChat, "file/$order", time, minor, row[2], order).copy(zone = zone.id)
    }
}
