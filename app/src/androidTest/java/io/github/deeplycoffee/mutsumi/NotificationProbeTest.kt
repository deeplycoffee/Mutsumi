package io.github.deeplycoffee.mutsumi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.capture.ProbeService
import java.util.concurrent.TimeUnit
import android.os.ParcelFileDescriptor
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import io.github.deeplycoffee.mutsumi.capture.CaptureSettings
import io.github.deeplycoffee.mutsumi.capture.PaymentService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class NotificationProbeTest {
    @Test fun reviewReminderIsPrivateAndDoesNotContainPaymentFields() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("probe") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(NotificationManager::class.java)
        val reminder = io.github.deeplycoffee.mutsumi.capture.Reminder(context)
        val before = reminder.enabled
        val id = "a".repeat(64)
        try {
            reminder.enabled = true
            reminder.post(id)
            android.os.SystemClock.sleep(500)
            val notice = manager.activeNotifications.single { it.tag == id }.notification
            assertEquals(Notification.VISIBILITY_SECRET, notice.visibility)
            assertEquals("有一笔记录待核对", notice.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
            assertEquals("核对与分类", notice.actions.single().title.toString())
            assertNotNull(notice.contentIntent)
        } finally {
            reminder.dismiss(id)
            reminder.enabled = before
        }
    }

    @Test fun paymentListenerConnectsRevokesAndReconnects() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("probe") == "true")
        val runner = InstrumentationRegistry.getInstrumentation()
        val settings = CaptureSettings(runner.targetContext)
        suspend fun access(value: Boolean) {
            val action = if (value) "allow_listener" else "disallow_listener"
            val command = "cmd notification $action " + settings.component.flattenToShortString()
            ParcelFileDescriptor.AutoCloseInputStream(runner.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
            withTimeout(10000) { PaymentService.connected.first { it == value } }
            assertEquals(value, settings.granted())
        }
        try {
            access(true)
            access(false)
            access(true)
        } finally {
            access(false)
        }
    }

    // Opt in only on a dedicated test device. Grant after instrumentation starts.
    @Test fun postSyntheticEvents() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("probe") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = "synthetic"
        manager.createNotificationChannel(
            NotificationChannel(channel, "测试通知", NotificationManager.IMPORTANCE_LOW)
        )
        assumeTrue(manager.areNotificationsEnabled())
        val component = context.packageName + "/.capture.ProbeService"
        fun access(allow: Boolean) {
            val action = if (allow) "allow_listener" else "disallow_listener"
            val shell = InstrumentationRegistry.getInstrumentation().uiAutomation
            val fd = shell.executeShellCommand("cmd notification $action $component")
            ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
        }
        fun send(index: Int, text: String) {
            val notification = Notification.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentText(text)
                .build()
            manager.notify(101 + index, notification)
        }
        ProbeService.receipts.clear()
        ProbeService.connected.clear()
        try {
            access(true)
            assertEquals(true, ProbeService.connected.poll(10, TimeUnit.SECONDS))
            listOf("M02 TEST PAID 28.00", "M02 TEST PAID ***", "M02 TEST FAILED 28.00")
            .forEachIndexed { index, text ->
                send(index, text)
                assertEquals((101 + index) to (index == 0), ProbeService.receipts.poll(5, TimeUnit.SECONDS))
            }
            access(false)
            assertEquals(false, ProbeService.connected.poll(10, TimeUnit.SECONDS))
            send(3, "M02 TEST PAID 28.00")
            assertNull(ProbeService.receipts.poll(1, TimeUnit.SECONDS))
        } finally {
            access(false)
            for (id in 101..104) manager.cancel(id)
        }
    }
}
