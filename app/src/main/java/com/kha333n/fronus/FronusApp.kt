package com.kha333n.fronus

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.kha333n.fronus.data.Api
import com.kha333n.fronus.data.LocalLink
import com.kha333n.fronus.data.Prefs
import com.kha333n.fronus.work.AlertWorker
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

class FronusApp : Application() {
    lateinit var container: Container
        private set

    override fun onCreate() {
        super.onCreate()
        container = Container(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(ALERTS_CHANNEL, "Inverter alerts", NotificationManager.IMPORTANCE_HIGH),
        )
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "alerts",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AlertWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    companion object {
        const val ALERTS_CHANNEL = "alerts"
    }
}

/** The app's shared pieces. */
class Container(app: Application) {
    val prefs = Prefs(app)
    val api = Api(prefs)
    val local = LocalLink()

    private val lock = Mutex()
    private var deviceName: String? = null

    /** The logger to show: the first one the backend knows (this is a one-inverter app). */
    suspend fun deviceName(): String = lock.withLock {
        deviceName ?: api.devices().firstOrNull()?.name?.also { deviceName = it }
            ?: throw java.io.IOException("No logger has sent data yet")
    }

    fun forgetDevice() {
        deviceName = null
    }
}
