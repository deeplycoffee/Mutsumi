package io.github.deeplycoffee.mutsumi.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.*

class BankReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val settings = CaptureSettings(context)
        if (!settings.enabled() || !settings.granted() || !settings.enabled(Source.Sms) || !settings.smsAccess()) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val first = parts.firstOrNull() ?: return
        val sender = first.originatingAddress?.removePrefix("+86") ?: return
        if (sender !in setOf("95555", "95566", "95588") || parts.any { it.originatingAddress != first.originatingAddress }) return
        ChannelCheck.record(Source.Sms, "收到银行短信 · 未匹配扣款")
        val payment = BankText.parse(sender, parts.joinToString("") { it.messageBody.orEmpty() },
            first.timestampMillis) ?: return
        ChannelCheck.record(Source.Sms, "已匹配模板")
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (settings.smsAccess()) context.saveCapture(payment)
            } catch (_: Exception) {
                settings.gap(true)
            } finally {
                pending.finish()
            }
        }
    }
}
