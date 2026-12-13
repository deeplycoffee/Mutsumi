package io.github.deeplycoffee.mutsumi

import android.app.Application
import android.os.Bundle
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import io.github.deeplycoffee.mutsumi.data.BookDatabase
import io.github.deeplycoffee.mutsumi.data.DatabaseKey
import io.github.deeplycoffee.mutsumi.data.DatabaseArchive
import io.github.deeplycoffee.mutsumi.ui.BookRoot
import java.io.File

class BookApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        applyPendingRestore()
        observeWidget()
        // Retire only the two known cache files from the previous build.
        val old = cacheDir.resolve("ocr-v1")
        old.resolve("tessdata/chi_sim.traineddata").delete()
        old.resolve("model.tmp").delete()
    }

    val database by lazy { BookDatabase.open(this) }

    private fun applyPendingRestore() {
        val stage = File(noBackupFilesDir,"restore-pending")
        if (!File(stage,"READY").exists()) {
            if (File(stage,"PREVIEW").exists()) stage.deleteRecursively()
            return
        }
        val live = getDatabasePath("book.db")
        val old = File(noBackupFilesDir,"restore-rollback")
        old.mkdirs()
        val keyFile = DatabaseKey(this,"book.db").file
        val oldKey = File(old,"book.db.key")
        val oldPreferences = File(old,"preferences")
        val applying = File(old,"APPLYING")
        if (applying.exists()) {
            restoreRollback(old,keyFile,oldPreferences)
            old.deleteRecursively()
        }
        old.deleteRecursively()
        old.mkdirs()
        try {
            if (live.exists()) live.copyTo(File(old,"book.db"),true)
            listOf("book.db-wal","book.db-shm").forEach { name ->
                getDatabasePath(name).takeIf { it.exists() }?.copyTo(File(old,name),true)
            }
            if (keyFile.exists()) keyFile.copyTo(oldKey,true)
            DatabaseArchive.snapshotPreferences(this,oldPreferences)
            applying.writeText("1")
            listOf("book.db","book.db-wal","book.db-shm").forEach { name ->
                val current = getDatabasePath(name)
                val stagedName = name.removePrefix("book.db").let { if (it.isEmpty()) "db" else "db$it" }
                val stagedFile = File(stage,stagedName)
                if (stagedFile.exists()) stagedFile.copyTo(current,true) else current.delete()
            }
            DatabaseKey(this,"book.db").install(File(stage,"key").readBytes())
            val validation = BookDatabase.open(this)
            try { validation.openHelper.writableDatabase } finally { validation.close() }
            DatabaseArchive.applyPreferences(this,File(stage,"preferences"))
            stage.deleteRecursively()
            old.deleteRecursively()
        } catch (_: Exception) {
            if (applying.exists()) restoreRollback(old,keyFile,oldPreferences)
            stage.deleteRecursively()
            old.deleteRecursively()
        }
    }

    private fun restoreRollback(old: File, keyFile: File, preferences: File) {
        listOf("book.db","book.db-wal","book.db-shm").forEach { name ->
            val backup = File(old,name)
            val current = getDatabasePath(name)
            if (backup.exists()) backup.copyTo(current,true) else current.delete()
        }
        val oldKey = File(old,"book.db.key")
        if (oldKey.exists()) oldKey.copyTo(keyFile,true) else keyFile.delete()
        if (preferences.exists()) DatabaseArchive.applyPreferences(this,preferences)
    }
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<BookModel>()
    private var leftAt: Long? = null
    private var verified = false
    private var askingForUnlock = false
    private val unlock = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        askingForUnlock = false
        if (result.resultCode == RESULT_OK) {
            verified = true
            leftAt = null
            window.decorView.visibility = android.view.View.VISIBLE
        } else finish()
    }

    override fun onPause() {
        if (model.appLockEnabled && !askingForUnlock) {
            leftAt = android.os.SystemClock.elapsedRealtime()
            window.decorView.visibility = android.view.View.INVISIBLE
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (askingForUnlock || isFinishing) return
        val expired = leftAt?.let { android.os.SystemClock.elapsedRealtime() - it >= model.appLockTimeout } == true
        if (model.appLockEnabled && (!verified || expired)) {
            window.decorView.visibility = android.view.View.INVISIBLE
            val keyguard = getSystemService(android.app.KeyguardManager::class.java)
            val prompt = keyguard?.createConfirmDeviceCredentialIntent("解锁小睦账本", "请验证设备身份以查看账本")
            if (prompt == null) finish() else {
                askingForUnlock = true
                unlock.launch(prompt)
            }
            return
        }
        verified = true
        window.decorView.visibility = android.view.View.VISIBLE
        model.checkBills()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        openReview(intent)
    }

    private fun openReview(intent: android.content.Intent) {
        when (intent.action) {
            BookWidget.ADD -> if (!model.editing && model.reviewId == null) model.edit(true)
            BookWidget.INBOX -> if (!model.editing) model.reviewId = "widget"
        }
        if (intent.action == android.content.Intent.ACTION_SEND && !model.display.privateMode) {
            @Suppress("DEPRECATION")
            val uri = runCatching { intent.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM) }.getOrNull()
            val text = intent.getStringExtra(android.content.Intent.EXTRA_TEXT)?.take(1024)
            val type = intent.type.orEmpty()
            if (uri?.scheme == "content" && intent.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
                when {
                    type == "text/csv" || type == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" ->
                        model.share(SharedInput(bill = uri))
                }
            } else if (type == "text/plain" && text != null) model.share(SharedInput(text = text))
        }
        if (intent.action == io.github.deeplycoffee.mutsumi.capture.REVIEW)
            model.reviewId = intent.data?.schemeSpecificPart?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openReview(intent)
        setContent {
            val hidden = model.display.privateMode
            val dark = model.display.dark ?: isSystemInDarkTheme()
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
                if (hidden || model.appLockEnabled) window.addFlags(FLAG_SECURE) else window.clearFlags(FLAG_SECURE)
            }
            BookRoot(model)
        }
    }
}
