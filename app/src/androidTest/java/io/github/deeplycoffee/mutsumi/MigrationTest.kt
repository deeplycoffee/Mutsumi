package io.github.deeplycoffee.mutsumi

import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.io.File
import java.time.YearMonth
import java.util.UUID
import java.util.zip.ZipFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MigrationTest {
    @Test fun encryptedV1AndSnapshotReconcile() = runBlocking {
        System.loadLibrary("sqlcipher")
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        val name = "upgrade-" + UUID.randomUUID()
        val key = DatabaseKey(context, name)
        val snapshot = File(context.noBackupFilesDir, "$name.v1.zip")
        val schema = runner.context.assets.open("${BookDatabase::class.java.name}/1.json")
            .bufferedReader().use { JSONObject(it.readText()) }.getJSONObject("database")
        val original = Request("old", Kind.EXPENSE, Money.parse("28"))
        val restored = File(context.cacheDir, name)
        try {
            SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, key.load(), null,
                SQLiteDatabase.CREATE_IF_NECESSARY, null).use { db ->
                val entities = schema.getJSONArray("entities")
                for (index in 0 until entities.length()) {
                    val table = entities.getJSONObject(index)
                    fun create(obj: JSONObject) {
                        db.execSQL(obj.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName")))
                    }
                    create(table)
                    val indices = table.optJSONArray("indices") ?: continue
                    for (i in 0 until indices.length()) create(indices.getJSONObject(i))
                }
                db.execSQL("INSERT INTO entry VALUES('old','EXPENSE',2800,'CNY','cash',NULL,NULL,1,'UTC','2026-12-01')")
                db.execSQL("INSERT INTO posting VALUES('old',0,'ACCOUNT','cash',-2800),('old',1,'EXPENSE',NULL,2800)")
                db.version = 1
            }
            val upgraded = BookDatabase.open(context, name)
            try {
                val report = upgraded.overview(YearMonth.of(2026, 12)).first()
                assertEquals(2800L, report.totals.expense)
                assertEquals(original, report.latest.single().request())
                assertEquals(-2800L, upgraded.entries().balance("cash", "CNY"))
                assertFalse(LedgerWriter(upgraded).save(original))
            } finally {
                upgraded.close()
            }
            ZipFile(snapshot).use { zip ->
                for (item in zip.entries()) {
                    zip.getInputStream(item).use { source ->
                        File(context.cacheDir, item.name).outputStream().use { source.copyTo(it) }
                    }
                }
            }
            SQLiteDatabase.openDatabase(restored.path, key.load(), null, SQLiteDatabase.OPEN_READWRITE, null).use { db ->
                assertEquals(1, db.version)
                db.rawQuery("SELECT minor FROM posting WHERE role='ACCOUNT'", null).use {
                    assertTrue(it.moveToFirst())
                    assertEquals(-2800L, it.getLong(0))
                }
            }
        } finally {
            context.deleteDatabase(name)
            key.file.delete()
            snapshot.delete()
            restored.delete()
            File(restored.path + "-wal").delete()
            File(restored.path + "-shm").delete()
        }
        Unit
    }
}
