package io.github.deeplycoffee.mutsumi

import android.app.Application
import android.os.Bundle
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import io.github.deeplycoffee.mutsumi.data.BookDatabase
import io.github.deeplycoffee.mutsumi.ui.BookRoot

class BookApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Retire only the two known cache files from the previous build.
        val old = cacheDir.resolve("ocr-v1")
        old.resolve("tessdata/chi_sim.traineddata").delete()
        old.resolve("model.tmp").delete()
    }

    val database by lazy { BookDatabase.open(this) }
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<BookModel>()

    override fun onResume() {
        super.onResume()
        model.checkBills()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        openReview(intent)
    }

    private fun openReview(intent: android.content.Intent) {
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
                if (hidden) window.addFlags(FLAG_SECURE) else window.clearFlags(FLAG_SECURE)
            }
            BookRoot(model)
        }
    }
}
