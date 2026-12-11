package com.kha333n.fronus.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.push.Push
import kotlinx.coroutines.flow.first

/**
 * Every ~15 minutes: asks the backend for active alerts and notifies new ones.
 * The fallback for push: alerts that already arrived by push are not repeated.
 */
class AlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as FronusApp).container
        if (c.prefs.current().token.isNullOrEmpty() || !c.prefs.notify.first()) return Result.success()

        return runCatching {
            val alerts = c.api.alerts(c.deviceName(), activeOnly = true).filter { it.isAlert }
            val seen = c.prefs.seenAlerts()
            val fresh = alerts.filter { it.key !in seen }
            fresh.forEach { alert ->
                // A push for this code at or after the alert started means the user already got it.
                val pushedAt = c.prefs.lastPushed(alert.code)
                if (pushedAt != null && pushedAt >= alert.startedAt * 1000 - 60_000) return@forEach
                Push.show(
                    applicationContext, alert.code.hashCode(), alert.title,
                    alert.detailText ?: if (alert.severity == "fault") "Inverter fault: check it now" else null,
                )
            }
            c.prefs.markSeen(fresh.map { it.key })
            Result.success()
        }.getOrElse { Result.retry() }
    }
}
