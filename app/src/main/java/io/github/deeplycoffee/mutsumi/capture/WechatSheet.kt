package io.github.deeplycoffee.mutsumi.capture

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

data class SheetPreview(val payments: List<Payment>, val skipped: Int, val invalid: List<Int>, val duplicates: Int = 0)

// Only the first sheet of the WeChat export. Never evaluate formulas or extract paths.
object WechatSheet {
    private const val STRINGS = "xl/sharedStrings.xml"
    private const val SHEET = "xl/worksheets/sheet1.xml"
    fun read(input: InputStream): SheetPreview = BillFile.read(input).preview()

    internal fun rows(input: InputStream, accept: (Int, List<String>) -> Unit) {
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
        val parser = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser()
        for (part in listOf(STRINGS, SHEET)) {
            val xml = parts[part] ?: continue
            parser.parse(InputSource(xml.reader()), object : DefaultHandler() {
                val cells = MutableList(26) { "" }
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
                                type !in listOf("inlineStr","str") && value.length > 15 && !value.contains(".") -> ""
                                else -> value.toString().trim()
                            }
                        }
                        "row" -> accept(row, cells.dropLastWhile { it.isBlank() })
                    }
                }
            })
        }
    }
}
