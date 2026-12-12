package io.github.deeplycoffee.mutsumi.capture

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

class ReceiptService : AccessibilityService() {
    companion object { val connected = MutableStateFlow(false) }
    private val settings by lazy { CaptureSettings(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pendingWindow = -1
    private val trailingScan = Runnable { scan(pendingWindow) }
    private var lastScan = -100L
    private var lastKey = 0
    private var lastSeen = -60001L

    override fun onServiceConnected() { connected.value = true }
    override fun onInterrupt() = Unit
    override fun onDestroy() {
        connected.value = false
        handler.removeCallbacks(trailingScan)
        scope.cancel()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName?.toString() != Source.WeChat.appId || !settings.enabled(Source.Receipt)) return
        pendingWindow = event.windowId
        handler.removeCallbacks(trailingScan)
        val elapsed = SystemClock.elapsedRealtime() - lastScan
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && elapsed < 40) {
            handler.postDelayed(trailingScan, 40 - elapsed)
        } else scan(pendingWindow)
    }

    private fun scan(windowId: Int) {
        if (!settings.enabled(Source.Receipt)) return
        val now = SystemClock.elapsedRealtime()
        lastScan = now
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != Source.WeChat.appId || root.windowId != windowId) return
        // Gate text collection on the two visible receipt controls. Never retain nodes or click.
        if (root.findAccessibilityNodeInfosByText("支付成功").none { it.isVisibleToUser } ||
            root.findAccessibilityNodeInfosByText("返回商家").none { it.isVisibleToUser }) return
        ChannelCheck.record(Source.Receipt, "已见成功页 · 未匹配版式")
        val lines = mutableListOf<String>()
        var visited = 0
        fun visit(node: AccessibilityNodeInfo) {
            if (++visited > 64 || node.isPassword || node.isEditable || lines.size > 12) return
            if (node.isVisibleToUser) {
                (node.text ?: node.contentDescription)?.toString()?.take(128)?.lineSequence()
                    ?.map { it.trim() }?.filter { it.isNotBlank() }?.let { lines.addAll(it) }
            }
            for (index in 0 until node.childCount) {
                if (visited >= 64) break
                node.getChild(index)?.let { visit(it) }
            }
        }
        visit(root)
        val payment = ReceiptText.parse(lines, System.currentTimeMillis()) ?: return
        val key = Triple(windowId, payment.merchant, payment.minor).hashCode()
        if (key == lastKey && now - lastSeen < 60000) return
        lastSeen = now
        lastKey = key
        ChannelCheck.record(Source.Receipt, "已匹配模板")
        scope.launch {
            try { saveCapture(payment) } catch (_: Exception) { settings.gap(true) }
        }
    }
}
