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
import java.time.YearMonth
import io.github.deeplycoffee.mutsumi.data.Budget
import io.github.deeplycoffee.mutsumi.data.overview
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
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

    fun report(month: YearMonth, role: String?, count: Int) = flow {
        val db = withContext(Dispatchers.IO) { app.database }
        emitAll(db.overview(month, role = role, count = count))
    }

    var budgetMonth by mutableStateOf<YearMonth?>(null)
        private set
    var existingBudget by mutableStateOf<Long?>(null)
        private set

    fun edit(open: Boolean, month: YearMonth? = null, limit: Long? = null) {
        if (saving || editing == open || (open && SystemClock.uptimeMillis() < reopenAfter)) return
        budgetMonth = month
        existingBudget = limit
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

    fun save(remove: Boolean = false) {
        if (!editing || saving || rows == null || unavailable) return
        val month = budgetMonth
        if (remove && (month == null || existingBudget == null)) return
        val money = if (remove) null else try {
            Money.parse(amount)
        } catch (_: IllegalArgumentException) {
            error = "请输入正数，最多两位小数"
            return
        }
        saving = true
        error = null
        viewModelScope.launch {
            try {
                val db = withContext(Dispatchers.IO) { app.database }
                when {
                    month == null -> LedgerWriter(db).save(
                        Request(UUID.randomUUID().toString(), Kind.EXPENSE, checkNotNull(money))
                    )
                    money == null -> db.months().remove("personal", "CNY", month.toString())
                    else -> db.months().put(Budget("personal", "CNY", month.toString(), money.minor))
                }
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
