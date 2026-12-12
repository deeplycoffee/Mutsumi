package io.github.deeplycoffee.mutsumi

import android.app.Application
import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.deeplycoffee.mutsumi.data.EntryRow
import io.github.deeplycoffee.mutsumi.data.LedgerWriter
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ledger.Money
import io.github.deeplycoffee.mutsumi.ledger.Request
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Display(
    val privateMode: Boolean = false,
    val artwork: Boolean = true,
    val dark: Boolean? = null
)

class BookModel(application: Application) : AndroidViewModel(application) {
    private val app = getApplication<BookApplication>()
    private val preferences = app.getSharedPreferences("display", 0)
    var display by mutableStateOf(
        Display(
            preferences.getBoolean("private", false),
            preferences.getBoolean("artwork", true),
            if (preferences.contains("dark")) preferences.getBoolean("dark", false) else null
        )
    )
        private set

    fun changeDisplay(next: Display) {
        display = next
        preferences.edit().apply {
            putBoolean("private", next.privateMode)
            putBoolean("artwork", next.artwork)
            if (next.dark == null) remove("dark") else putBoolean("dark", next.dark)
        }.apply()
    }

    var editing by mutableStateOf(false)
        private set

    // The save button and the underlying + share the same touch position.
    private var reopenAfter = 0L

    fun edit(open: Boolean) {
        if (saving || editing == open || (open && SystemClock.uptimeMillis() < reopenAfter)) return
        editing = open
        amount = ""
        error = null
    }

    var amount by mutableStateOf("")
        private set
    var saving by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var rows by mutableStateOf<List<EntryRow>?>(null)
        private set
    var unavailable by mutableStateOf(false)
        private set

    fun press(key: String) {
        if (!editing || saving) return
        if (key != "⌫" && amount.length >= 22) {
            error = "金额过长，请退格修改"
            return
        }
        amount = if (key == "⌫") amount.dropLast(1) else amount + key
        error = null
    }

    init {
        viewModelScope.launch {
            try {
                val db = withContext(Dispatchers.IO) { app.database }
                db.entries().recent().collect { rows = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                unavailable = true
            }
        }
    }

    fun save() {
        if (!editing || saving || rows == null || unavailable) return
        val money = try {
            Money.parse(amount)
        } catch (_: IllegalArgumentException) {
            error = "请输入正数，最多两位小数"
            return
        }
        val request = Request(UUID.randomUUID().toString(), Kind.EXPENSE, money)
        saving = true
        error = null
        viewModelScope.launch {
            try {
                LedgerWriter(app.database).save(request)
                reopenAfter = SystemClock.uptimeMillis() + ViewConfiguration.getDoubleTapTimeout()
                editing = false
                amount = ""
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "保存失败，请检查可用空间后重试"
            } finally {
                saving = false
            }
        }
    }
}
