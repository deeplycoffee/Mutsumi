package io.github.deeplycoffee.mutsumi

import android.Manifest
import android.app.*
import android.app.job.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import io.github.deeplycoffee.mutsumi.data.runBills
import kotlinx.coroutines.*
import java.time.LocalDate

private const val JOB = 114
private const val CHANNEL = "due_bills"

class BillJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.IO).launch {
            val result = runCatching { (application as BookApplication).refreshBills() }
            if (isActive) jobFinished(params,result.isFailure)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}

internal suspend fun BookApplication.refreshBills(): Boolean {
    val today = LocalDate.now()
    val scheduler = getSystemService(JobScheduler::class.java)
    val notices = getSystemService(NotificationManager::class.java)
    if (!database.recurring().any()) {
        scheduler.cancel(JOB)
        notices.cancel(JOB)
        return false
    }
    if (scheduler.getPendingJob(JOB) == null) {
        scheduler.schedule(JobInfo.Builder(JOB,ComponentName(this,BillJob::class.java))
            .setPeriodic(6 * 60 * 60 * 1000L).build())
    }
    val due = database.recurring().due(today.toString())
    if (due.isNotEmpty()) database.runBills(today)
    val prefs = getSharedPreferences("display",0)
    if (database.recurring().due(today.toString()).isEmpty()) {
        notices.cancel(JOB)
    } else if (prefs.getString("billNotice",null) != today.toString() && notices.areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)) {
        notices.createNotificationChannel(NotificationChannel(CHANNEL,"周期账单",NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this,JOB,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        notices.notify(JOB,Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_capture)
            .setContentTitle("小睦账本").setContentText("有周期账单到期，请在本月预算中核对")
            .setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_SECRET).build())
        prefs.edit { putString("billNotice",today.toString()) }
    }
    return due.isNotEmpty()
}
