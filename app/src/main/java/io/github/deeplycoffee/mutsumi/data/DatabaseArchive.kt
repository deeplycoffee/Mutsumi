package io.github.deeplycoffee.mutsumi.data

import android.content.Context
import java.io.*
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class BackupPreview(val createdAt: Long, val databaseVersion: Int, val rows: Long, val books: Long, val expenses: String)

internal object DatabaseArchive {
    fun write(context: Context, database: BookDatabase, password: CharArray, output: OutputStream) {
        val file = context.getDatabasePath("book.db")
        val staged = File(context.cacheDir,"backup-" + System.nanoTime() + ".zip")
        try {
            val sql = database.openHelper.writableDatabase
            sql.query("PRAGMA wal_checkpoint(FULL)").use { result ->
                check(result.moveToFirst() && result.getInt(0) == 0) { "checkpoint-busy" }
            }
            sql.beginTransaction()
            try {
                ZipOutputStream(FileOutputStream(staged)).use { zip ->
                    writeManifest(sql,zip)
                    zip.putNextEntry(ZipEntry("key"))
                    zip.write(DatabaseKey(context,"book.db").load())
                    zip.closeEntry()
                    zip.putNextEntry(ZipEntry("preferences"))
                    writePreferences(context,zip)
                    zip.closeEntry()
                    for (suffix in listOf("","-wal")) {
                        val source = File(file.path + suffix)
                        if (!source.isFile) continue
                        check(source.length() <= PortableBackup.MAX_BYTES)
                        zip.putNextEntry(ZipEntry("db" + suffix))
                        source.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            } finally { sql.endTransaction() }
            staged.inputStream().use { PortableBackup.encrypt(it,output,password) }
        } finally { staged.delete(); password.fill('\u0000') }
    }

    fun inspect(input: InputStream, password: CharArray, directory: File) {
        val temp = File(directory,"restore-" + System.nanoTime() + ".zip")
        try {
            PortableBackup.decryptToFile(input,temp,password)
            var key = false
            var main = false
            val seen = mutableSetOf<String>()
            ZipInputStream(temp.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(entry.name in setOf("manifest","key","db","db-wal","preferences") && !entry.isDirectory && seen.add(entry.name))
                    when (entry.name) {
                        "manifest" -> require(drain(zip,1024) > 0)
                        "key" -> { require(drain(zip,32) == 32L); key = true }
                        "db" -> { require(drain(zip,PortableBackup.MAX_BYTES) > 100L); main = true }
                        "db-wal" -> drain(zip,PortableBackup.MAX_BYTES)
                        "preferences" -> require(drain(zip,1024 * 1024L) > 0)
                    }
                }
            }
            require(key && main && "preferences" in seen && "manifest" in seen) { "incomplete-backup" }
        } finally { temp.delete() }
    }

    fun restore(input: InputStream, password: CharArray, context: Context): BackupPreview {
        val decrypted = File(context.cacheDir,"restore-" + System.nanoTime() + ".zip")
        val stage = File(context.noBackupFilesDir,"restore-pending")
        require(!stage.exists())
        try {
            PortableBackup.decryptToFile(input,decrypted,password)
            stage.mkdirs()
            var key = false
            var main = false
            val seen = mutableSetOf<String>()
            var preview: BackupPreview? = null
            ZipInputStream(decrypted.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(entry.name in setOf("manifest","key","db","db-wal","preferences") && !entry.isDirectory && seen.add(entry.name))
                    val out = File(stage,entry.name)
                    require(out.parentFile == stage)
                    FileOutputStream(out).use { copyBounded(zip,it,when(entry.name) {
                        "key" -> 32
                        "manifest" -> 1024
                        "preferences" -> 1024 * 1024
                        else -> PortableBackup.MAX_BYTES
                    }.toLong()) }
                    when(entry.name) {
                        "manifest" -> preview = readManifest(out)
                        "key" -> { require(out.length() == 32L); key = true }
                        "db" -> { require(out.length() > 100); main = true }
                    }
                }
            }
            require(key && main && "preferences" in seen && "manifest" in seen) { "incomplete-backup" }
            val result = requireNotNull(preview) { "missing-manifest" }
            File(stage,"PREVIEW").writeText("1")
            return result
        } catch (failure: Exception) {
            stage.deleteRecursively()
            throw failure
        } finally { decrypted.delete() }
    }

    fun activateRestore(context: Context) {
        val stage = File(context.noBackupFilesDir,"restore-pending")
        check(File(stage,"PREVIEW").exists()) { "restore-preview-missing" }
        check(File(stage,"PREVIEW").renameTo(File(stage,"READY"))) { "restore-confirm-failed" }
    }

    fun cancelRestore(context: Context) {
        val stage = File(context.noBackupFilesDir,"restore-pending")
        if (!File(stage,"READY").exists()) stage.deleteRecursively()
    }

    fun applyPreferences(context: Context, file: File) {
        DataInputStream(file.inputStream().buffered()).use { input ->
            val count = input.readInt()
            require(count in 0..256)
            val restored = linkedMapOf<String,Any>()
            repeat(count) {
                val name = input.readUTF()
                require(name.length <= 256 && name !in setOf("app_lock","lock_grace_until","lock_timeout"))
                restored[name] = when (input.readByte().toInt()) {
                    1 -> input.readBoolean()
                    2 -> input.readInt()
                    3 -> input.readLong()
                    4 -> input.readFloat()
                    5 -> input.readUTF()
                    6 -> {
                        val size = input.readInt()
                        require(size in 0..128)
                        buildSet { repeat(size) { add(input.readUTF()) } }
                    }
                    else -> error("unsupported-preference")
                }
            }
            check(input.read() == -1) { "trailing-preference-data" }
            val prefs = context.getSharedPreferences("display",Context.MODE_PRIVATE)
            val editor = prefs.edit()
            prefs.all.keys.filter { it !in setOf("app_lock","lock_grace_until","lock_timeout") }.forEach(editor::remove)
            restored.forEach { (name,value) -> when(value) {
                is Boolean -> editor.putBoolean(name,value)
                is Int -> editor.putInt(name,value)
                is Long -> editor.putLong(name,value)
                is Float -> editor.putFloat(name,value)
                is String -> editor.putString(name,value)
                is Set<*> -> editor.putStringSet(name,value.filterIsInstance<String>().toSet())
            } }
            check(editor.commit()) { "preferences-write-failed" }
        }
    }

    fun snapshotPreferences(context: Context, file: File) {
        file.outputStream().use { writePreferences(context,it) }
    }

    private fun writePreferences(context: Context, output: OutputStream) {
        val values = context.getSharedPreferences("display",Context.MODE_PRIVATE).all
            .filterKeys { it !in setOf("app_lock","lock_grace_until","lock_timeout") }
        val data = DataOutputStream(output)
        data.writeInt(values.size)
        values.toSortedMap().forEach { (name,value) ->
            data.writeUTF(name)
            when(value) {
                is Boolean -> { data.writeByte(1); data.writeBoolean(value) }
                is Int -> { data.writeByte(2); data.writeInt(value) }
                is Long -> { data.writeByte(3); data.writeLong(value) }
                is Float -> { data.writeByte(4); data.writeFloat(value) }
                is String -> { data.writeByte(5); data.writeUTF(value) }
                is Set<*> -> {
                    val strings = value.filterIsInstance<String>().sorted()
                    require(strings.size == value.size)
                    data.writeByte(6); data.writeInt(strings.size); strings.forEach(data::writeUTF)
                }
                else -> error("unsupported-preference")
            }
        }
        data.flush()
    }

    private fun writeManifest(database: androidx.sqlite.db.SupportSQLiteDatabase, zip: ZipOutputStream) {
        var rows = 0L
        var books = 0L
        database.query("SELECT COUNT(*),(SELECT COUNT(*) FROM ledger_book) FROM entry WHERE voided=0").use {
            check(it.moveToFirst()); rows = it.getLong(0); books = it.getLong(1)
        }
        val totals = mutableListOf<Pair<String,Long>>()
        database.query("""SELECT e.currency,COALESCE(SUM(p.minor),0) FROM posting p
            JOIN entry e ON e.id=p.entryId WHERE p.role='EXPENSE' AND e.voided=0
            GROUP BY e.currency ORDER BY e.currency""").use { cursor ->
            while(cursor.moveToNext()) totals += cursor.getString(0) to cursor.getLong(1)
        }
        zip.putNextEntry(ZipEntry("manifest"))
        DataOutputStream(zip).apply {
            writeInt(1); writeLong(System.currentTimeMillis()); writeInt(database.version); writeLong(rows); writeLong(books)
            writeInt(totals.size); totals.forEach { (currency,minor) -> writeUTF(currency); writeLong(minor) }
            flush()
        }
        zip.closeEntry()
    }

    private fun readManifest(file: File): BackupPreview = DataInputStream(file.inputStream().buffered()).use { input ->
        require(input.readInt() == 1)
        val created = input.readLong()
        val databaseVersion = input.readInt().also { require(it in 1..BOOK_DATABASE_VERSION) { "database-version-too-new" } }
        val rows = input.readLong().also { require(it >= 0) }
        val books = input.readLong().also { require(it >= 0) }
        val count = input.readInt().also { require(it in 0..16) }
        val totals = List(count) { input.readUTF() to input.readLong() }
        require(input.read() == -1)
        val amount = totals.joinToString("、") { (currency,minor) ->
            val whole = kotlin.math.abs(minor) / 100
            val decimal = (kotlin.math.abs(minor) % 100).toString().padStart(2,'0')
            "$currency ${if (minor < 0) "−" else ""}$whole.$decimal"
        }.ifEmpty { "暂无已记支出" }
        BackupPreview(created,databaseVersion,rows,books,amount)
    }

    private fun drain(input: InputStream, limit: Long): Long {
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return total
            total += count
            require(total <= limit) { "entry-too-large" }
        }
    }

    private fun copyBounded(input: InputStream, output: OutputStream, limit: Long) {
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return
            total += count
            require(total <= limit) { "entry-too-large" }
            output.write(buffer,0,count)
        }
    }
}
