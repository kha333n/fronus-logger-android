package com.kha333n.fronus.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.MainActivity
import com.kha333n.fronus.R
import kotlinx.coroutines.flow.first

/**
 * Every ~15 minutes: asks the backend for active alerts and notifies new ones.
 * (Instant push would need Firebase; this needs no extra account.)
 */
class AlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as FronusApp).container
        if (c.prefs.current().token.isNullOrEmpty() || !c.prefs.notify.first()) return Result.success()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        return runCatching {
            val alerts = c.api.alerts(c.deviceName(), activeOnly = true).filter { it.severity != "info" }
            val seen = c.prefs.seenAlerts()
            val fresh = alerts.filter { it.id.toString() !in seen }
            val open = PendingIntent.getActivity(
                applicationContext, 0, Intent(applicationContext, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
            fresh.forEach { alert ->
                val n = NotificationCompat.Builder(applicationContext, FronusApp.ALERTS_CHANNEL)
                    .setSmallIcon(R.drawable.ic_launcher_foreground)
                    .setContentTitle(alert.title)
                    .setContentText(if (alert.severity == "fault") "Inverter fault: check it now" else "Tap to open")
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
                NotificationManagerCompat.from(applicationContext).notify(alert.id.toInt(), n)
            }
            c.prefs.markSeen(fresh.map { it.id.toString() })
            Result.success()
        }.getOrElse { Result.retry() }
    }
}
