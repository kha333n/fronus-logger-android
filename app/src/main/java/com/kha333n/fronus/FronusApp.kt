package com.kha333n.fronus

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.net.ConnectivityManager
import android.net.Network
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.kha333n.fronus.data.Api
import com.kha333n.fronus.data.LiveFeed
import com.kha333n.fronus.data.LocalLink
import com.kha333n.fronus.data.Prefs
import com.kha333n.fronus.push.Push
import com.kha333n.fronus.work.AlertWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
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
        // The fallback when push is not set up or a push is missed.
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "alerts",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AlertWorker>(15, TimeUnit.MINUTES).build(),
        )
        container.push.init()
        container.scope.launch { container.push.sync() }
    }

    companion object {
        const val ALERTS_CHANNEL = "alerts"
    }
}

/** The app's shared pieces. */
class Container(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val prefs = Prefs(app)
    val api = Api(prefs)

    /** Fires when the phone moves to another network (e.g. another access point), so the feed looks for the logger again at once. */
    val networkChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val local = LocalLink()
    val live = LiveFeed(this, scope)
    val push = Push(app, prefs, api)

    private val lock = Mutex()
    private var deviceName: String? = null

    init {
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) { networkChanged.tryEmit(Unit) }
                },
            )
        }
    }

    /** The logger to show: the first one the backend knows (this is a one-inverter app). */
    suspend fun deviceName(): String = lock.withLock {
        deviceName ?: api.devices().firstOrNull()?.name?.also { deviceName = it }
            ?: throw java.io.IOException("No logger has sent data yet")
    }

    /** After a successful login. */
    suspend fun signedIn(server: String, token: String) {
        forgetDevice()
        prefs.saveLogin(server, token)
        push.sync()
    }

    /** Removes this phone's push token, revokes the login token and forgets the session. */
    suspend fun signOut() {
        push.unregister()
        api.logout()
        forgetDevice()
        prefs.logout()
    }

    private fun forgetDevice() {
        deviceName = null
        live.reset()
    }
}
