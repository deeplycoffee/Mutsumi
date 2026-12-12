package io.github.deeplycoffee.mutsumi.capture

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import io.github.deeplycoffee.mutsumi.MainActivity
import io.github.deeplycoffee.mutsumi.R

const val REVIEW = "io.github.deeplycoffee.mutsumi.REVIEW"
private const val CHANNEL = "review"

class Reminder(private val context: Context) {
    private val prefs = context.getSharedPreferences("capture", 0)
    private val manager = context.getSystemService(NotificationManager::class.java)
    var enabled: Boolean
        get() = prefs.getBoolean("remind", false)
        set(value) {
            prefs.edit { putBoolean("remind", value) }
            if (!value) manager.activeNotifications.filter { it.notification.channelId == CHANNEL }
                .forEach { manager.cancel(it.tag, it.id) }
        }

    fun available() = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun dismiss(id: String) = manager.cancel(id, 1)

    fun post(id: String) {
        if (!enabled || !available()) return
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "逐笔核对", NotificationManager.IMPORTANCE_DEFAULT))
        val intent = Intent(context, MainActivity::class.java).setAction(REVIEW)
            .setData(android.net.Uri.fromParts("mutsumi", id, null))
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        val notice = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_capture)
            .setContentTitle("小睦账本").setContentText("有一笔记录待核对")
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setAutoCancel(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "核对与分类", open).build())
            .build()
        manager.notify(id, 1, notice)
    }
}
