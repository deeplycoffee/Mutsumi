package io.github.deeplycoffee.mutsumi.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import java.util.concurrent.LinkedBlockingQueue

// Only synthetic messages posted by this debug app can reach the parser.
class ProbeService : NotificationListenerService() {
    private val gate by lazy { ProbeGate(packageName) }

    override fun onListenerConnected() {
        gate.connected = true
        connected.offer(true)
        Log.i(TAG, "connected")
    }

    override fun onListenerDisconnected() {
        gate.connected = false
        connected.offer(false)
        Log.i(TAG, "disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != packageName || !gate.connected) return
        val message = sbn.notification.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val accepted = gate.read(sbn.packageName, message) != null
        receipts.offer(sbn.id to accepted)
        if (accepted) Log.i(TAG, "synthetic event received")
    }

    companion object {
        private const val TAG = "MutsumiProbe"
        val connected = LinkedBlockingQueue<Boolean>(8)
        val receipts = LinkedBlockingQueue<Pair<Int, Boolean>>(16)
    }
}
