package io.github.deeplycoffee.mutsumi

import android.app.Application
import android.os.Bundle
import androidx.activity.viewModels
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.data.BookDatabase
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ledger.Money

class BookApplication : Application() {
    val database by lazy { BookDatabase.open(this) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val model by viewModels<BookModel>()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF386B63))) {
                Surface(Modifier.fillMaxSize(), color = Color(0xFFF6F8FA)) {
                    LedgerPage(model)
                }
            }
        }
    }
}

@Composable
private fun LedgerPage(model: BookModel) {
    LazyColumn(
        modifier = Modifier.safeDrawingPadding().imePadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { Text("小睦账本", style = MaterialTheme.typography.headlineMedium) }
        if (model.unavailable) {
            item { Text("账本暂时无法打开。请解锁设备后重启应用，保留本机数据。") }
        } else if (model.rows == null) {
            item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        } else {
            item {
                OutlinedTextField(
                    value = model.amount,
                    onValueChange = {
                        model.amount = it
                        model.error = null
                    },
                    label = { Text("现金支出（元）") },
                    singleLine = true,
                    enabled = !model.saving,
                    isError = model.error != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            item {
                Button(
                    onClick = model::save,
                    enabled = !model.saving && model.amount.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text(if (model.saving) "保存中…" else "保存支出") }
            }
            item { Text("最近流水", style = MaterialTheme.typography.titleLarge) }
            val recent = model.rows.orEmpty()
            if (recent.isEmpty()) item { Text("还没有记录") }
            items(recent, key = { it.id }) { row ->
                val sign = when (row.kind) {
                    Kind.EXPENSE -> "−"
                    Kind.TRANSFER -> "转账 "
                    else -> "+"
                }
                Text(row.bookDate, style = MaterialTheme.typography.bodySmall)
                Text("$sign${row.currency} ${Money(row.minor, row.currency).decimal()}",
                    style = MaterialTheme.typography.titleMedium)
                HorizontalDivider()
            }
        }
    }
}
