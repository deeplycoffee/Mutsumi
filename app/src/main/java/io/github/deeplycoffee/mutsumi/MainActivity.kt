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
    val database by lazy { BookDatabase.open(this) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model by viewModels<BookModel>()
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
