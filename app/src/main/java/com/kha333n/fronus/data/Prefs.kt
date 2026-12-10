package com.kha333n.fronus.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("fronus")

data class Session(val server: String, val token: String?)

/** What the app keeps on the phone: server, login token, and a few switches. */
class Prefs(private val context: Context) {
    private object K {
        val server = stringPreferencesKey("server")
        val token = stringPreferencesKey("token")
        val notify = booleanPreferencesKey("notify")
        val showInfo = booleanPreferencesKey("show_info")
        val seen = stringSetPreferencesKey("seen_alerts")
    }

    val session: Flow<Session> = context.store.data.map { Session(it[K.server] ?: "", it[K.token]) }
    val notify: Flow<Boolean> = context.store.data.map { it[K.notify] ?: true }
    val showInfo: Flow<Boolean> = context.store.data.map { it[K.showInfo] ?: false }

    suspend fun current(): Session = session.first()

    suspend fun saveLogin(server: String, token: String) = context.store.edit {
        it[K.server] = server
        it[K.token] = token
    }

    suspend fun logout() = context.store.edit { it.remove(K.token) }

    suspend fun setNotify(on: Boolean) = context.store.edit { it[K.notify] = on }

    suspend fun setShowInfo(on: Boolean) = context.store.edit { it[K.showInfo] = on }

    suspend fun seenAlerts(): Set<String> = context.store.data.first()[K.seen] ?: emptySet()

    suspend fun markSeen(ids: Collection<String>) = context.store.edit {
        it[K.seen] = ((it[K.seen] ?: emptySet()) + ids).toList().takeLast(300).toSet()
    }
}
