package com.kha333n.fronus.push

import android.content.Intent
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.kha333n.fronus.FronusApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Alert pushes from the server: notification {title, body} plus data {type, code, severity}
 * on the "alerts" channel.
 */
class FcmService : FirebaseMessagingService() {
    private val container get() = (application as FronusApp).container

    /**
     * Every incoming message passes here, also those the system shows by itself while the app is
     * in the background. Drops them when Notify is off or nobody is signed in, and notes the alert
     * code so the 15-minute fallback check does not notify the same alert again.
     * (Deprecated in firebase-messaging 26 but still the only hook that sees background messages.)
     */
    @Suppress("OVERRIDE_DEPRECATION")
    override fun handleIntent(intent: Intent) {
        if (intent.action == RECEIVE) {
            val prefs = container.prefs
            val allowed = runBlocking { !prefs.current().token.isNullOrEmpty() && prefs.notify.first() }
            if (!allowed) return
            intent.getStringExtra("code")?.let { code -> runBlocking { prefs.markPushed(code, System.currentTimeMillis()) } }
        }
        super.handleIntent(intent)
    }

    /** Only called while the app is in the foreground (or for data-only messages): show it ourselves. */
    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val title = message.notification?.title ?: data["title"] ?: return
        val body = message.notification?.body ?: data["body"]
        val id = (data["code"] ?: title).hashCode()
        Push.show(applicationContext, id, title, body)
    }

    override fun onNewToken(token: String) {
        container.scope.launch { container.push.sync(freshToken = token) }
    }

    private companion object {
        const val RECEIVE = "com.google.android.c2dm.intent.RECEIVE"
    }
}
