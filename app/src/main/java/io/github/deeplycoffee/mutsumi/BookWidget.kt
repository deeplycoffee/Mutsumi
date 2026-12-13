package io.github.deeplycoffee.mutsumi

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.widget.RemoteViews
import io.github.deeplycoffee.mutsumi.ledger.BillingCalendar
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

class BookWidget : AppWidgetProvider() {
    companion object {
        const val ADD = "io.github.deeplycoffee.mutsumi.ADD"
        const val INBOX = "io.github.deeplycoffee.mutsumi.INBOX"
    }

    override fun onEnabled(context: Context) { installed.value = true }
    override fun onDisabled(context: Context) { installed.value = false }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val result = goAsync()
        worker.launch {
            try { (context.applicationContext as BookApplication).renderWidget() }
            finally { result.finish() }
        }
    }
}

private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private val installed = MutableStateFlow(false)
private val refresh = Mutex()
private val preferenceChange = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
    changes.tryEmit(Unit)
}
private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

internal fun BookApplication.observeWidget() {
    getSharedPreferences("display",0).registerOnSharedPreferenceChangeListener(preferenceChange)
    worker.launch {
        installed.value = AppWidgetManager.getInstance(this@observeWidget)
            .getAppWidgetIds(ComponentName(this@observeWidget,BookWidget::class.java)).isNotEmpty()
        installed.collectLatest { active ->
            if (active) merge(changes, database.invalidationTracker.createFlow("entry","posting","budget").map { Unit })
                .conflate().collect { renderWidget() }
        }
    }
}

internal fun SharedPreferences.widgetHidden() = getBoolean("private",false) ||
    getBoolean("app_lock",false) || getBoolean("hideWidget",true)

private suspend fun BookApplication.renderWidget() = refresh.withLock {
    val manager = AppWidgetManager.getInstance(this)
    val ids = manager.getAppWidgetIds(ComponentName(this,BookWidget::class.java))
    if (ids.isEmpty()) return@withLock
    manager.updateAppWidget(ids,widgetViews())
}

internal suspend fun BookApplication.widgetViews(): RemoteViews {
    val prefs = getSharedPreferences("display",0)
    val views = RemoteViews(packageName,R.layout.book_widget)
    fun open(action: String) = PendingIntent.getActivity(this,0,
        Intent(this,MainActivity::class.java).setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE)
    views.setOnClickPendingIntent(R.id.add,open(BookWidget.ADD))
    views.setOnClickPendingIntent(R.id.inbox,open(BookWidget.INBOX))
    views.setOnClickPendingIntent(R.id.balance,open(Intent.ACTION_MAIN))
    val balance = if (prefs.widgetHidden()) null else runCatching {
        val calendar = BillingCalendar(prefs.getInt("payday",1))
        val month = calendar.monthOf(LocalDate.now())
        val totals = database.months().totals("personal","CNY",month.toString(),
            calendar.start(month).toString(),calendar.start(month.plusMonths(1)).toString())
        totals.remaining?.let { "本期剩余  ¥ " + java.math.BigDecimal.valueOf(it,2).toPlainString() } ?: "本期未设预算"
    }.getOrNull()
    if (balance != null && !prefs.widgetHidden()) views.setTextViewText(R.id.balance,balance)
    else views.setTextViewText(R.id.balance,getString(R.string.widget_masked))
    return views
}
