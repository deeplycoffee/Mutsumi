package io.github.deeplycoffee.mutsumi

import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.data.BookDatabase
import io.github.deeplycoffee.mutsumi.data.DatabaseArchive
import io.github.deeplycoffee.mutsumi.data.DatabaseKey
import io.github.deeplycoffee.mutsumi.data.LedgerWriter
import io.github.deeplycoffee.mutsumi.data.PortableBackup
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ledger.Money
import io.github.deeplycoffee.mutsumi.ledger.Request
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class M12BackupTest {
    @Test fun encryptedSnapshotAuthenticatesStagesAndLeavesLiveBookUntouched() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val stage = File(base.noBackupFilesDir,"restore-pending")
        val password = "correct horse battery".toCharArray()
        stage.deleteRecursively()
        base.deleteDatabase("book.db")
        DatabaseKey(base,"book.db").file.delete()
        val db = BookDatabase.open(base)
        try {
            LedgerWriter(db).save(Request("m12-sample",Kind.EXPENSE,Money.parse("28")))
            base.getSharedPreferences("display",0).edit().putInt("payday",12).putBoolean("app_lock",true)
                .putLong("lock_timeout",60_000L).commit()
            val encrypted = ByteArrayOutputStream()
            DatabaseArchive.write(base,db,password.copyOf(),encrypted)
            assertTrue(encrypted.size() > 100)

            DatabaseArchive.inspect(ByteArrayInputStream(encrypted.toByteArray()),"correct horse battery".toCharArray(),base.cacheDir)
            assertTrue(runCatching {
                DatabaseArchive.inspect(ByteArrayInputStream(encrypted.toByteArray()),"wrong password".toCharArray(),base.cacheDir)
            }.isFailure)
            val damaged = encrypted.toByteArray().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
            assertTrue(runCatching {
                DatabaseArchive.restore(ByteArrayInputStream(damaged),"correct horse battery".toCharArray(),base)
            }.isFailure)
            assertFalse(stage.exists())

            DatabaseArchive.restore(ByteArrayInputStream(encrypted.toByteArray()),"correct horse battery".toCharArray(),base)
            assertTrue(File(stage,"PREVIEW").exists())
            assertEquals(32L,File(stage,"key").length())
            assertTrue(File(stage,"db").length() > 100)
            assertFalse(File(stage,"READY").exists())
            assertEquals(2800L,db.entries().netExpense("CNY"))
            base.getSharedPreferences("display",0).edit().putInt("payday",1).putBoolean("app_lock",false)
                .putLong("lock_timeout",30_000L).commit()
            DatabaseArchive.applyPreferences(base,File(stage,"preferences"))
            assertEquals(12,base.getSharedPreferences("display",0).getInt("payday",0))
            assertFalse(base.getSharedPreferences("display",0).getBoolean("app_lock",false))
            assertEquals(30_000L,base.getSharedPreferences("display",0).getLong("lock_timeout",0))
            assertTrue(runCatching {
                DatabaseArchive.restore(ByteArrayInputStream(encrypted.toByteArray()),"correct horse battery".toCharArray(),base)
            }.isFailure)
            DatabaseArchive.cancelRestore(base)
            assertFalse(stage.exists())
            assertEquals(12,base.getSharedPreferences("display",0).getInt("payday",0))
            assertTrue(DatabaseKey(base,"book.db").load().size == 32)
        } finally {
            db.close()
            stage.deleteRecursively()
            base.deleteDatabase("book.db")
            DatabaseKey(base,"book.db").file.delete()
            base.getSharedPreferences("display",0).edit().clear().commit()
        }
    }

    @Test fun authenticatedButInvalidDatabaseRollsBackTheOriginalDatabaseAndKey() = runBlocking {
        val runner = InstrumentationRegistry.getInstrumentation()
        val base = runner.targetContext
        val stage = File(base.noBackupFilesDir,"restore-pending")
        val password = "rollback test password".toCharArray()
        stage.deleteRecursively()
        base.deleteDatabase("book.db")
        DatabaseKey(base,"book.db").file.delete()
        val db = BookDatabase.open(base)
        try {
            LedgerWriter(db).save(Request("keep-original",Kind.EXPENSE,Money.parse("28")))
            val key = DatabaseKey(base,"book.db").load()
            val prefsFile = File(base.cacheDir,"m12-prefs")
            DatabaseArchive.snapshotPreferences(base,prefsFile)
            val prefs = prefsFile.readBytes()
            val archive = ByteArrayOutputStream()
            ZipOutputStream(archive).use { zip ->
                zip.putNextEntry(ZipEntry("manifest"))
                java.io.DataOutputStream(zip).apply {
                    writeInt(1); writeLong(System.currentTimeMillis()); writeInt(11); writeLong(1); writeLong(1); writeInt(0); flush()
                }
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("key")); zip.write(key); zip.closeEntry()
                zip.putNextEntry(ZipEntry("db")); zip.write(ByteArray(256) { 7 }); zip.closeEntry()
                zip.putNextEntry(ZipEntry("preferences")); zip.write(prefs); zip.closeEntry()
            }
            val encrypted = ByteArrayOutputStream()
            PortableBackup.encrypt(ByteArrayInputStream(archive.toByteArray()),encrypted,password.copyOf())
            DatabaseArchive.restore(ByteArrayInputStream(encrypted.toByteArray()),password.copyOf(),base)
            DatabaseArchive.activateRestore(base)
        } finally { db.close() }

        try {
            runner.newApplication(runner.context.classLoader,BookApplication::class.java.name,base).onCreate()
            val reopened = BookDatabase.open(base)
            try {
                assertEquals(2800L,reopened.entries().netExpense("CNY"))
                assertNotNull(reopened.entries().find("keep-original"))
                assertFalse(stage.exists())
            } finally { reopened.close() }
        } finally {
            stage.deleteRecursively()
            base.deleteDatabase("book.db")
            DatabaseKey(base,"book.db").file.delete()
            File(base.cacheDir,"m12-prefs").delete()
        }
    }
}
