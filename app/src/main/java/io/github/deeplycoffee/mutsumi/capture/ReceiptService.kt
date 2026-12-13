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
    private var retry: Runnable? = null
    private val lastPages = mutableMapOf<Source, Pair<Int, Long>>()
    private var lastScan = -100L


    override fun onServiceConnected() { connected.value = true }
    override fun onInterrupt() = Unit
    override fun onDestroy() {
        connected.value = false
        retry?.let(handler::removeCallbacks)
        scope.cancel()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val appId = event.packageName?.toString() ?: return
        val source = when (appId) {
            Source.WeChat.appId -> Source.Receipt
            Source.Alipay.appId -> Source.AlipayReceipt
            else -> return
        }
        if (!settings.enabled(source)) return
        ChannelCheck.record(source, "收到应用事件")
        val id = event.windowId
        retry?.let(handler::removeCallbacks)
        val elapsed = SystemClock.elapsedRealtime() - lastScan
        val delay = if (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) 40 - elapsed else 0
        fun attempt(remaining: Int) {
            if (!settings.enabled(source)) return
            lastScan = SystemClock.elapsedRealtime()
            val root = applicationRoot(id, appId)
            if (root == null) ChannelCheck.record(source, "未取得对应窗口")
            else if (readReceipt(root, source, id)) return
            // Retry only a missing window or an unfinished receipt, never poll ordinary screens.
            if (remaining > 0) {
                retry = Runnable { attempt(remaining - 1) }
                handler.postDelayed(requireNotNull(retry), if (remaining == 2) 65 else 145)
            }
        }
        if (delay <= 0) attempt(2) else {
            retry = Runnable { attempt(2) }
            handler.postDelayed(requireNotNull(retry), delay)
        }
    }

    private fun applicationRoot(id: Int, appId: String): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active?.windowId == id && active.packageName?.toString() == appId) return active
        // A heads-up notification can own focus. Only inspect the exact event window.
        return windows.firstOrNull { it.id == id && it.type ==
            android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
            ?.root?.takeIf { it.packageName?.toString() == appId }
    }

    private fun readReceipt(root: AccessibilityNodeInfo, source: Source, windowId: Int): Boolean {
        fun has(label: String) = root.findAccessibilityNodeInfosByText(label).any {
            !it.isEditable && !it.isPassword &&
                (it.text?.contains(label) == true || it.contentDescription?.contains(label) == true)
        }
        if (!has("支付成功")) {
            ChannelCheck.record(source, "已取得窗口 · 未见支付成功")
            return true
        }
        val controls = if (source == Source.Receipt) has("完成") || has("返回商家")
            else has("付款方式") && has("完成")
        if (!controls) {
            ChannelCheck.record(source, "已见支付成功 · 缺少确认控件")
            return false
        }
        ChannelCheck.record(source, "已见成功页 · 未匹配版式")
        val lines = mutableListOf<String>()
        var visited = 0
        fun visit(node: AccessibilityNodeInfo) {
            if (++visited > 128 || node.isPassword || node.isEditable || lines.size > 48) return
            if (node.packageName?.toString() != root.packageName?.toString()) return
            val text = node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription
            text?.toString()?.take(160)?.let { if (lines.lastOrNull() != it) lines.add(it) }
            for (index in 0 until node.childCount) {
                if (visited >= 128) break
                node.getChild(index)?.let { visit(it) }
            }
        }
        visit(root)
        val payment = ReceiptText.parse(lines, System.currentTimeMillis(), source) ?: return false
        val now = SystemClock.elapsedRealtime()
        val key = Triple(windowId, payment.merchant, payment.minor).hashCode()
        ChannelCheck.record(source, "已匹配模板")
        val prior = lastPages[source]
        if (prior?.first == key && now - prior.second < 60000) return true
        lastPages[source] = key to now
        scope.launch {
            try { saveCapture(payment) } catch (_: Exception) { settings.gap(true) }
        }
        return true
    }
}
