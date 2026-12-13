package io.github.deeplycoffee.mutsumi.data

import android.content.Context
import android.util.AtomicFile
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal fun upgradeToMonthly(context: Context, name: String) = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        snapshot(context, name, 1)
        db.execSQL("ALTER TABLE entry ADD COLUMN book TEXT NOT NULL DEFAULT 'personal'")
        db.execSQL("DROP INDEX index_entry_bookDate_createdAt_id")
        db.execSQL("CREATE INDEX index_entry_book_currency_bookDate_createdAt_id " +
            "ON entry(book,currency,bookDate,createdAt,id)")
        db.execSQL("CREATE TABLE budget(book TEXT NOT NULL, currency TEXT NOT NULL, " +
            "month TEXT NOT NULL, minor INTEGER NOT NULL, PRIMARY KEY(book,currency,month))")
    }
}

private fun snapshot(context: Context, name: String, version: Int) {
    // Room holds the upgrade writer lock. Preserve committed WAL frames with the encrypted main file.
    val source = context.getDatabasePath(name)
    val backup = AtomicFile(File(context.noBackupFilesDir, "$name.v$version.zip"))
    val stream = backup.startWrite()
    try {
        val zip = ZipOutputStream(stream)
        zip.setLevel(0)
        for (file in listOf(source, File(source.path + "-wal"))) {
            if (file != source && !file.exists()) continue
            zip.putNextEntry(ZipEntry(file.name))
            file.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
        zip.finish()
        backup.finishWrite(stream)
        zip.close()
    } catch (failure: Exception) {
        backup.failWrite(stream)
        throw failure
    }
}

internal fun upgradeToQuickEntry(context: Context, name: String) = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Chained upgrades run in a single transaction. Only snapshot the actual starting version.
        if (db.version == 2) snapshot(context, name, 2)
        db.execSQL("ALTER TABLE entry ADD COLUMN category TEXT")
        db.execSQL("ALTER TABLE entry ADD COLUMN note TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE entry ADD COLUMN fee INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE entry ADD COLUMN dated INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE TABLE choice(id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, " +
            "name TEXT NOT NULL, archived INTEGER NOT NULL)")
        seedChoices(db)
        db.execSQL("INSERT OR IGNORE INTO choice SELECT DISTINCT account,'ACCOUNT',account,0 " +
            "FROM posting WHERE role='ACCOUNT' AND account IS NOT NULL")
    }
}

internal fun upgradeToHistory(context: Context, name: String) = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (db.version == 3) snapshot(context, name, 3)
        db.execSQL("ALTER TABLE entry ADD COLUMN voided INTEGER NOT NULL DEFAULT 0")
    }
}

internal fun upgradeToInbox(context: Context, name: String) = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (db.version == 4) snapshot(context, name, 4)
        db.execSQL("""CREATE TABLE candidate(id TEXT NOT NULL PRIMARY KEY, source TEXT NOT NULL,
            time INTEGER NOT NULL, zone TEXT NOT NULL, received INTEGER NOT NULL, minor INTEGER,
            merchant TEXT, version INTEGER NOT NULL, category TEXT, state TEXT NOT NULL,
            entryId TEXT, visible INTEGER NOT NULL)""")
        db.execSQL("CREATE TABLE merchant_rule(merchant TEXT NOT NULL PRIMARY KEY, category TEXT NOT NULL)")
    }
}

internal fun upgradeToDecisions(context: Context, name: String) = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (db.version == 5) snapshot(context, name, 5)
        db.execSQL("CREATE INDEX index_entry_createdAt ON entry(createdAt)")
        db.execSQL("ALTER TABLE candidate ADD COLUMN refund INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE candidate ADD COLUMN revision INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE candidate ADD COLUMN orderId TEXT")
        db.execSQL("CREATE UNIQUE INDEX index_candidate_orderId ON candidate(orderId)")
        db.execSQL("CREATE INDEX index_candidate_entryId ON candidate(entryId)")
        db.execSQL("CREATE TABLE event_link(eventId TEXT NOT NULL PRIMARY KEY, candidateId TEXT NOT NULL)")
        db.execSQL("CREATE TABLE decision(candidateId TEXT NOT NULL, revision INTEGER NOT NULL, action TEXT NOT NULL, " +
            "entryId TEXT, decidedAt INTEGER NOT NULL, PRIMARY KEY(candidateId,revision))")
        db.execSQL("CREATE INDEX index_decision_entryId ON decision(entryId)")
        db.execSQL("INSERT INTO decision SELECT id,0,state,entryId,received FROM candidate WHERE state!='待确认'")
    }
}

internal fun upgradeToImports(context: Context, name: String) = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (db.version == 6) snapshot(context, name, 6)
        db.execSQL("ALTER TABLE candidate ADD COLUMN batch TEXT")
        db.execSQL("ALTER TABLE candidate ADD COLUMN proposedAccount TEXT")
        db.execSQL("ALTER TABLE candidate ADD COLUMN previousNote TEXT")
        db.execSQL("ALTER TABLE candidate ADD COLUMN income INTEGER NOT NULL DEFAULT 0")
        db.execSQL("""CREATE TABLE quick_template(name TEXT PRIMARY KEY NOT NULL, income INTEGER NOT NULL,
            account TEXT NOT NULL, category TEXT, amount TEXT NOT NULL)""")
    }
}

internal fun upgradeToPlans(context: Context, name: String) = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (db.version == 7) snapshot(context, name, 7)
        db.execSQL("""CREATE TABLE plan(category TEXT NOT NULL, cycle TEXT NOT NULL,
            anchor TEXT NOT NULL, cap INTEGER, PRIMARY KEY(category,cycle,anchor))""")
    }
}

internal fun upgradeToBooks(context: Context, name: String) = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (db.version == 8) snapshot(context, name, 8)
        db.execSQL("CREATE TABLE ledger_book(id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, archived INTEGER NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX index_ledger_book_name ON ledger_book(name)")
        seedBooks(db)
        db.execSQL("ALTER TABLE plan RENAME TO old_plan")
        db.execSQL("""CREATE TABLE plan(category TEXT NOT NULL, cycle TEXT NOT NULL,
            anchor TEXT NOT NULL, cap INTEGER, book TEXT NOT NULL, currency TEXT NOT NULL,
            PRIMARY KEY(book,currency,category,cycle,anchor))""")
        db.execSQL("INSERT INTO plan SELECT category,cycle,anchor,cap,'personal','CNY' FROM old_plan")
        db.execSQL("DROP TABLE old_plan")
    }
}

internal fun upgradeToExchange(context: Context, name: String) = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (db.version == 9) snapshot(context, name, 9)
        db.execSQL("ALTER TABLE entry ADD COLUMN peerId TEXT")
        db.execSQL("ALTER TABLE entry ADD COLUMN peerCurrency TEXT")
        db.execSQL("ALTER TABLE entry ADD COLUMN peerMinor INTEGER")
        db.execSQL("ALTER TABLE entry ADD COLUMN incoming INTEGER NOT NULL DEFAULT 0")
    }
}

internal fun upgradeToRecurring(context: Context, name: String) = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (db.version == 10) snapshot(context, name, 10)
        db.execSQL("""CREATE TABLE recurring (
            id TEXT NOT NULL PRIMARY KEY, book TEXT NOT NULL, currency TEXT NOT NULL,
            title TEXT NOT NULL, minor INTEGER NOT NULL, account TEXT NOT NULL, category TEXT,
            income INTEGER NOT NULL, mode TEXT NOT NULL, anchor INTEGER NOT NULL, due TEXT NOT NULL)""")
    }
}
