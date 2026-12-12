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
        // Room holds the upgrade writer lock. Preserve committed WAL frames with the encrypted main file.
        val source = context.getDatabasePath(name)
        val backup = AtomicFile(File(context.noBackupFilesDir, "$name.v1.zip"))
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

        db.execSQL("ALTER TABLE entry ADD COLUMN book TEXT NOT NULL DEFAULT 'personal'")
        db.execSQL("DROP INDEX index_entry_bookDate_createdAt_id")
        db.execSQL("CREATE INDEX index_entry_book_currency_bookDate_createdAt_id " +
            "ON entry(book,currency,bookDate,createdAt,id)")
        db.execSQL("CREATE TABLE budget(book TEXT NOT NULL, currency TEXT NOT NULL, " +
            "month TEXT NOT NULL, minor INTEGER NOT NULL, PRIMARY KEY(book,currency,month))")
    }
}
