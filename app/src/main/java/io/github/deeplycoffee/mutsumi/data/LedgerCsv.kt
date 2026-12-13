package io.github.deeplycoffee.mutsumi.data

import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

object LedgerCsv {
    private val header = listOf("id","book","date","createdAt","timezone","kind","minor","currency",
        "account","destination","category","note","fee","originalId","peerId","status","incoming")

    fun write(rows: Sequence<ExportRow>, output: OutputStream) {
        OutputStreamWriter(output,StandardCharsets.UTF_8).buffered().use { writer ->
            writer.write(header.joinToString(",") { cell(it) } + "\r\n")
            for (row in rows) {
                val fields = listOf(row.id,row.book,row.bookDate,row.createdAt.toString(),row.zoneId,row.kind.name,
                    row.minor.toString(),row.currency,row.account,row.destination.orEmpty(),row.category.orEmpty(),
                    row.note,row.fee.toString(),row.originalId.orEmpty(),row.peerId.orEmpty(),
                    if (row.voided) "voided" else "posted",row.incoming.toString())
                writer.write(fields.joinToString(",") { cell(it) } + "\r\n")
            }
        }
    }

    private fun cell(value: String): String {
        val safe = if (value.firstOrNull() in listOf('=','+','-','@','\t','\r')) "'$value" else value
        val quote = 34.toChar()
        return quote + safe.replace(quote.toString(), "$quote$quote") + quote
    }
}
