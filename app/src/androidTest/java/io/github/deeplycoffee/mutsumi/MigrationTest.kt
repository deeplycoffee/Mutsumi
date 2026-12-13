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
    @Test fun encryptedV1AndSnapshotReconcile() = reconcile(1)
    @Test fun encryptedV2PreservesBudget() = reconcile(2)
    @Test fun encryptedV3AddsReversibleHistoryWithoutChangingBalances() = reconcile(3)

    @Test fun encryptedV4PreservesHistory() = reconcile(4)

    @Test fun encryptedV5PreservesDecisions() = reconcile(5)

    @Test fun encryptedV6AddsImportsAndTemplates() = reconcile(6)

    @Test fun encryptedV7KeepsMonthlyBudget() = reconcile(7)

    @Test fun encryptedV8KeepsPlansInPersonalCny() = reconcile(8)

    @Test fun encryptedV9KeepsEntriesWithoutExchangeLinks() = reconcile(9)

    @Test fun encryptedV10StartsWithNoRecurringBills() = reconcile(10)

    private fun reconcile(version: Int) = runBlocking {
        System.loadLibrary("sqlcipher")
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        val name = "upgrade-" + UUID.randomUUID()
        val key = DatabaseKey(context, name)
        val snapshot = File(context.noBackupFilesDir, "$name.v$version.zip")
        val schema = runner.context.assets.open("${BookDatabase::class.java.name}/$version.json")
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
                db.execSQL("INSERT INTO entry(id,kind,minor,currency,account,destination,originalId,createdAt,zoneId,bookDate) VALUES('old','EXPENSE',2800,'CNY','cash',NULL,NULL,1,'UTC','2026-12-01')")
                db.execSQL("INSERT INTO posting VALUES('old',0,'ACCOUNT','cash',-2800),('old',1,'EXPENSE',NULL,2800)")
                if (version >= 2) db.execSQL("INSERT INTO budget VALUES('personal','CNY','2026-12',600000)")
                if (version == 4) {
                    db.execSQL("INSERT INTO entry(id,kind,minor,currency,account,createdAt,zoneId,bookDate,voided) VALUES('void','EXPENSE',500,'CNY','cash',2,'UTC','2026-12-02',1)")
                    db.execSQL("INSERT INTO posting VALUES('void',0,'ACCOUNT','cash',-500),('void',1,'EXPENSE',NULL,500)")
                }
                if (version == 5) {
                    db.execSQL("INSERT INTO candidate VALUES('paid','WeChat',1,'UTC',1,2800,NULL,1,NULL,'已确认','old',1)," +
                        "('skip','Bank',2,'UTC',2,2800,NULL,1,NULL,'已忽略',NULL,1)")
                }
                if (version == 6) db.execSQL("INSERT INTO candidate(id,source,time,zone,received,minor,version,state,visible,orderId) " +
                    "VALUES('imported','WeChat',1,'UTC',1,2800,3,'待确认',1,'known')")
                if (version == 8) db.execSQL("""INSERT INTO plan VALUES
                    ('food','MONTH','2026-12-01',12000),('','WORKDAY','2026-12-01',8000),
                    ('','REPEAT','2026-11-30',NULL),('','CALENDAR','2026-12-05',1)""")
                if (version >= 9) db.execSQL("INSERT INTO ledger_book VALUES('personal','个人账本',0)")
                db.version = version
            }
            val upgraded = BookDatabase.open(context, name)
            try {
                val report = upgraded.overview(YearMonth.of(2026, 12)).first()
                assertEquals(2800L, report.totals.expense)
                if (version >= 2) assertEquals(597200L, report.totals.remaining)
                assertEquals("personal", report.latest.single().book)
                assertEquals(original, report.latest.single().request())
                assertEquals(-2800L, upgraded.entries().balance("cash", "CNY"))
                if (version == 4) assertTrue(upgraded.entries().find("void")!!.voided)
                assertEquals(false, upgraded.entries().find("old")!!.voided)
                val history = HistoryFilter(month = "2026-12")
                assertEquals(2800L, upgraded.history().days(history).sumOf { it.expense })
                if (version == 5) {
                    assertEquals("old", upgraded.inbox().find("paid")!!.entryId)
                    assertEquals("已忽略", upgraded.inbox().find("skip")!!.state)
                    assertEquals(0, upgraded.inbox().count().first())
                }
                if (version == 6) {
                    val item = requireNotNull(upgraded.inbox().byOrder("known"))
                    assertNull(item.batch)
                    assertFalse(item.income)
                    assertEquals(1, upgraded.inbox().count().first())
                }
                if (version == 8) {
                    val plans = upgraded.insights().plans()
                    assertEquals(4,plans.size)
                    assertTrue(plans.all { it.book == "personal" && it.currency == "CNY" })
                    assertEquals(12000L,plans.single { it.category == "food" }.cap)
                    assertTrue(upgraded.insights().plans("personal","HKD").isEmpty())
                    assertTrue(upgraded.books().active("personal"))
                }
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
                assertEquals(version, db.version)
                db.rawQuery("SELECT minor FROM posting WHERE role='ACCOUNT' AND entryId='old'", null).use {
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
