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
    fun smsAccess() = context.checkSelfPermission(android.Manifest.permission.RECEIVE_SMS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    private val prefs = context.getSharedPreferences("capture", 0)
    val component = ComponentName(context, PaymentService::class.java)
    fun granted() = if (Build.VERSION.SDK_INT >= 27)
        context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component)
    else android.provider.Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == component }

    fun enabled(source: Source? = null) = prefs.getBoolean(source?.name ?: "enabled", false)
    fun set(source: Source?, value: Boolean) {
        prefs.edit { putBoolean(source?.name ?: "enabled", value) }
        if (value && source?.isPage != true && granted() && !PaymentService.connected.value)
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
        status.value = sources.associateWith { if (it.isPage) "等待支付页" else "等待通知" }
    }

    fun finish() { status.value = emptyMap() }

    fun expired() = android.os.SystemClock.elapsedRealtime() >= deadline

    fun record(source: Source, outcome: String) {
        if (source !in status.value || expired() || status.value[source] == "已匹配模板") return
        if (source.isPage) {
            val stages = listOf("等待支付页", "收到应用事件", "未取得对应窗口", "已取得窗口 · 未见支付成功",
                "已见支付成功 · 缺少确认控件", "已见成功页 · 未匹配版式", "已匹配模板")
            if (stages.indexOf(outcome) <= stages.indexOf(status.value[source])) return
        }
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
        if (!connected.value || !settings.enabled()) return
        val source = when (sbn.packageName) {
            Source.WeChat.appId -> Source.WeChat
            Source.Alipay.appId -> Source.Alipay
            Source.Bank.appId -> Source.Bank
            else -> if (settings.enabled(Source.Sms) && !settings.smsAccess() &&
                sbn.packageName == android.provider.Telephony.Sms.getDefaultSmsPackage(this)) Source.Sms else return
        }
        if (!settings.enabled(source)) return
        ChannelCheck.record(source, "收到通知 · 缺少标题或正文")
        val n = sbn.notification
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val bodies = listOf(Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TEXT)
            .mapNotNull { n.extras.getCharSequence(it)?.toString() }.distinct()
        if (bodies.isEmpty()) return
        val time = n.`when`.takeIf { it > 0 } ?: sbn.postTime
        ChannelCheck.record(source, "收到通知 · 未匹配模板")
        val summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val message = n.category == Notification.CATEGORY_MESSAGE || n.extras.containsKey(Notification.EXTRA_MESSAGES)
        if (n.category == Notification.CATEGORY_PROMO) return
        val payment = bodies.firstNotNullOfOrNull { body ->
            when {
                source == Source.Sms -> BankText.parse(title, body, time)
                source == Source.WeChat && (message || summary) -> PaymentParser.wechat(sbn.key, time, title, body)
                summary -> null
                message -> PaymentParser.tradeNotice(source, sbn.key, time, title, body)
                else -> PaymentParser.parse(source, sbn.key, time, title, body)
            }
        } ?: return
        ChannelCheck.record(source, "已匹配模板")
        scope.launch {
            try {
                if (!connected.value || !settings.enabled() || !settings.enabled(source) || !settings.granted()) return@launch
                saveCapture(payment)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                settings.gap(true)
            }
        }
    }
}

internal suspend fun Context.saveCapture(payment: Payment) {
    check(getSystemService(UserManager::class.java).isUserUnlocked)
    val settings = CaptureSettings(this)
    if (!settings.enabled(payment.source)) return
    if (!payment.source.isPage && (!settings.enabled() || !settings.granted())) return
    (applicationContext as BookApplication).database.receive(payment)?.let { row ->
        runCatching { Reminder(this).post(row.id) }
    }
}
