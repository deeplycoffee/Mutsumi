package io.github.deeplycoffee.mutsumi.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import io.github.deeplycoffee.mutsumi.ledger.Kind

class PortableBackupTest {
    @Test fun encryptedStreamRoundTripsAndRejectsWrongPassword() {
        val plain = ByteArray(200_000) { (it % 251).toByte() }
        val encrypted = ByteArrayOutputStream()
        PortableBackup.encrypt(ByteArrayInputStream(plain),encrypted,"correct horse battery".toCharArray())
        assertFalse(plain.contentEquals(encrypted.toByteArray()))
        val restored = ByteArrayOutputStream()
        PortableBackup.decrypt(ByteArrayInputStream(encrypted.toByteArray()),restored,"correct horse battery".toCharArray())
        assertArrayEquals(plain,restored.toByteArray())
        assertTrue(runCatching {
            PortableBackup.decrypt(ByteArrayInputStream(encrypted.toByteArray()),ByteArrayOutputStream(),"wrong password".toCharArray())
        }.isFailure)
    }

    @Test fun damagedHeaderAndCiphertextAreRejected() {
        val encrypted = ByteArrayOutputStream()
        PortableBackup.encrypt(ByteArrayInputStream("synthetic ledger".toByteArray()),encrypted,"long test password".toCharArray())
        for (index in listOf(0,10,encrypted.size()-1)) {
            val changed = encrypted.toByteArray().also { it[index] = (it[index].toInt() xor 1).toByte() }
            assertTrue(runCatching { PortableBackup.decrypt(ByteArrayInputStream(changed),ByteArrayOutputStream(),"long test password".toCharArray()) }.isFailure)
        }
        assertTrue(runCatching { PortableBackup.decrypt(ByteArrayInputStream(byteArrayOf(1,2)),ByteArrayOutputStream(),"long test password".toCharArray()) }.isFailure)
    }

    @Test fun csvQuotesFieldsAndPreventsSpreadsheetFormulas() {
        val row = ExportRow("id","personal","2026-12-13",1,"Asia/Hong_Kong",Kind.EXPENSE,
            2800,"CNY","cash",null,"food","=1+1, \"coffee\"",0,null,null,false,false)
        val out = ByteArrayOutputStream()
        LedgerCsv.write(sequenceOf(row),out)
        val text = out.toString("UTF-8")
        assertTrue(text.contains("\"'=1+1, \"\"coffee\"\"\""))
        assertTrue(text.startsWith("\"id\","))
    }
}
