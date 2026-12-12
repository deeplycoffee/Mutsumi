package io.github.deeplycoffee.mutsumi

import android.app.Application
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

class BookModel(application: Application) : AndroidViewModel(application) {
    private val app = getApplication<BookApplication>()
    var amount by mutableStateOf("")
    var saving by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var rows by mutableStateOf<List<EntryRow>?>(null)
    var unavailable by mutableStateOf(false)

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
        if (saving || rows == null || unavailable) return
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
