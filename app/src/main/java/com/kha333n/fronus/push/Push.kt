package com.kha333n.fronus.push

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.kha333n.fronus.BuildConfig
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.MainActivity
import com.kha333n.fronus.R
import com.kha333n.fronus.data.Api
import com.kha333n.fronus.data.Prefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Firebase Cloud Messaging, set up by hand from local.properties (no google-services plugin).
 * Without the four FCM_* values push is skipped and the 15-minute AlertWorker is the only notifier.
 */
class Push(private val context: Context, private val prefs: Prefs, private val api: Api) {
    private val lock = Mutex()

    /** True once Firebase was set up at app start. */
    var enabled = false
        private set

    fun init() {
        val options = listOf(BuildConfig.FCM_API_KEY, BuildConfig.FCM_APP_ID, BuildConfig.FCM_PROJECT_ID, BuildConfig.FCM_SENDER_ID)
        if (options.any { it.isBlank() }) return
        enabled = runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(
                    context,
                    FirebaseOptions.Builder()
                        .setApiKey(BuildConfig.FCM_API_KEY)
                        .setApplicationId(BuildConfig.FCM_APP_ID)
                        .setProjectId(BuildConfig.FCM_PROJECT_ID)
                        .setGcmSenderId(BuildConfig.FCM_SENDER_ID)
                        .build(),
                )
            }
            true
        }.onFailure { Log.w(TAG, "Firebase setup failed; push is off", it) }.getOrDefault(false)
    }

    /**
     * Makes the server's copy match the phone: token registered while signed in with Notify on,
     * removed otherwise. Safe to call often (after login, at start, when Notify changes).
     */
    suspend fun sync(freshToken: String? = null) {
        if (!enabled) return
        lock.withLock {
            runCatching {
                val signedIn = !prefs.current().token.isNullOrEmpty()
                val want = signedIn && prefs.notify.first()
                val known = prefs.pushToken()
                if (want) {
                    // getToken() is the default in firebase-messaging 26; its replacement register() is opt-in
                    // (manifest meta-data) and only reports the token through onNewToken.
                    @Suppress("DEPRECATION")
                    val token = freshToken ?: FirebaseMessaging.getInstance().token.await()
                    if (known != null && known != token) runCatching { api.pushToken(known, register = false) }
                    api.pushToken(token, register = true)
                    prefs.setPushToken(token)
                } else if (known != null && signedIn) {
                    api.pushToken(known, register = false)
                    prefs.setPushToken(null)
                }
            }.onFailure { Log.w(TAG, "Push token sync failed", it) }
        }
    }

    /** Before signing out: tell the server to stop pushing to this phone (needs the login still valid). */
    suspend fun unregister() {
        lock.withLock {
            val known = prefs.pushToken() ?: return
            runCatching { api.pushToken(known, register = false) }
            prefs.setPushToken(null)
        }
    }

    companion object {
        private const val TAG = "FronusPush"

        /** Shows an alert notification on the "alerts" channel, if the user allows notifications. */
        fun show(context: Context, id: Int, title: String, body: String?) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(context, FronusApp.ALERTS_CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(body ?: "Tap to open")
                .setStyle(NotificationCompat.BigTextStyle().bigText(body ?: "Tap to open"))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(id, n)
        }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        val e = task.exception
        if (e != null) cont.resumeWithException(e)
        else if (task.isCanceled) cont.cancel()
        else cont.resume(task.result)
    }
}
