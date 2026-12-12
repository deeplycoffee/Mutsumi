package io.github.deeplycoffee.mutsumi.capture

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import android.os.UserManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.deeplycoffee.mutsumi.BookApplication
import io.github.deeplycoffee.mutsumi.data.receive
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

class CaptureSettings(private val context: Context) {
    private val prefs = context.getSharedPreferences("capture", 0)
    val component = ComponentName(context, PaymentService::class.java)
    fun granted() = if (Build.VERSION.SDK_INT >= 27)
        context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component)
    else android.provider.Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == component }

    fun enabled(source: Source? = null) = prefs.getBoolean(source?.name ?: "enabled", false)
    fun set(source: Source?, value: Boolean) {
        prefs.edit { putBoolean(source?.name ?: "enabled", value) }
        if (value && granted() && !PaymentService.connected.value)
            NotificationListenerService.requestRebind(component)
    }
    fun missed() = prefs.getBoolean("gap", false)
    fun gap(value: Boolean) = prefs.edit { putBoolean("gap", value) }
}

// A short, opt-in, in-process check. Never pass notification strings to the diagnostic UI.
object ChannelCheck {
    private val status = MutableStateFlow<Map<Source, String>>(emptyMap())
    val results: kotlinx.coroutines.flow.StateFlow<Map<Source, String>> = status
    private var deadline = 0L

    fun start(sources: List<Source>) {
        deadline = android.os.SystemClock.elapsedRealtime() + 300_000
        status.value = sources.associateWith { "等待通知" }
    }

    fun finish() { status.value = emptyMap() }

    fun expired() = android.os.SystemClock.elapsedRealtime() >= deadline

    fun record(source: Source, outcome: String) {
        if (source !in status.value || expired() || status.value[source] == "已匹配模板") return
        status.value = status.value + (source to outcome)
    }
}

class PaymentService : NotificationListenerService() {
    companion object {
        val connected = MutableStateFlow(false)
    }
    private val settings by lazy { CaptureSettings(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onListenerConnected() { connected.value = true }
    override fun onListenerDisconnected() {
        connected.value = false
        if (settings.enabled() && settings.granted()) requestRebind(settings.component)
    }
    override fun onDestroy() {
        connected.value = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val source = Source.entries.find { it.appId == sbn.packageName } ?: return
        if (!connected.value || !settings.enabled() || !settings.enabled(source)) return
        ChannelCheck.record(source, "收到通知 · 已过滤消息或摘要")
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 ||
            n.category in listOf(Notification.CATEGORY_MESSAGE, Notification.CATEGORY_PROMO) ||
            n.extras.containsKey(Notification.EXTRA_MESSAGES)) return
        ChannelCheck.record(source, "收到通知 · 缺少标题或正文")
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val body = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: return
        ChannelCheck.record(source, "收到通知 · 未匹配模板")
        val payment = PaymentParser.parse(source, sbn.key, n.`when`.takeIf { it > 0 } ?: sbn.postTime,
            title, body) ?: return
        ChannelCheck.record(source, "已匹配模板")
        scope.launch {
            try {
                if (!connected.value || !settings.enabled() || !settings.enabled(source) || !settings.granted()) return@launch
                check(getSystemService(UserManager::class.java).isUserUnlocked)
                (application as BookApplication).database.receive(payment)?.let { row ->
                    runCatching { Reminder(this@PaymentService).post(row.id) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                settings.gap(true)
            }
        }
    }
}
