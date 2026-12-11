package com.kha333n.fronus.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : IOException(message)

/** Marker: use the saved login token. */
private val USE_SAVED: String = String(charArrayOf('*'))

/** How the app reads the backend's JSON: unknown keys ignored, nulls fall back to defaults. */
val ApiJson = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

/** The backend's app API, over HTTPS. */
class Api(private val prefs: Prefs) {
    private val json = ApiJson

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json".toMediaType()

    suspend fun login(server: String, username: String, password: String, deviceName: String): String {
        val body = buildJsonObject {
            put("username", username)
            put("password", password)
            put("device_name", deviceName)
        }
        val text = call("POST", "login", body, server = server, token = null)
        return json.decodeFromString<LoginResponse>(text).token
    }

    suspend fun logout() = runCatching { call("POST", "logout", JsonObject(emptyMap())) }

    suspend fun devices(): List<Device> = json.decodeFromString<DevicesResponse>(call("GET", "devices")).devices

    suspend fun device(name: String): Device = json.decodeFromString(call("GET", "devices/${enc(name)}"))

    suspend fun stats(name: String, range: String, date: String): Stats =
        json.decodeFromString(call("GET", "devices/${enc(name)}/stats?range=$range&date=$date"))

    suspend fun alerts(name: String, activeOnly: Boolean = false, limit: Int = 100): List<Alert> =
        json.decodeFromString<AlertsResponse>(
            call("GET", "devices/${enc(name)}/alerts?limit=$limit" + if (activeOnly) "&active=1" else ""),
        ).alerts

    suspend fun settings(name: String): SettingsResponse = json.decodeFromString(call("GET", "devices/${enc(name)}/settings"))

    suspend fun saveSettings(name: String, changes: JsonObject): SettingsResponse =
        json.decodeFromString(call("PUT", "devices/${enc(name)}/settings", changes))

    /** Registers (or, with [register] false, removes) this phone's FCM token for push alerts. */
    suspend fun pushToken(token: String, register: Boolean) {
        val body = buildJsonObject {
            put("token", token)
            put("platform", "android")
        }
        call(if (register) "POST" else "DELETE", "push-token", body)
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private suspend fun call(
        method: String,
        path: String,
        body: JsonObject? = null,
        server: String? = null,
        token: String? = USE_SAVED,
    ): String = withContext(Dispatchers.IO) {
        val session = prefs.current()
        val bearer = if (token === USE_SAVED) session.token else token
        val base = (server ?: session.server).trim().trimEnd('/')
        if (base.isEmpty()) throw ApiException(0, "No server set")
        val url = "$base/api/v1/$path".toHttpUrl()
        val builder = Request.Builder().url(url).header("Accept", "application/json")
        bearer?.let { builder.header("Authorization", "Bearer $it") }
        val payload = body?.let { json.encodeToString(JsonObject.serializer(), it).toRequestBody(jsonType) }
        builder.method(method, payload ?: if (method == "GET") null else ByteArray(0).toRequestBody(jsonType))

        http.newCall(builder.build()).execute().use { resp ->
            val text = resp.body.string()
            if (resp.code == 401 && server == null) prefs.logout()
            if (!resp.isSuccessful) {
                val msg = runCatching {
                    json.parseToJsonElement(text).let { it as? JsonObject }?.get("message")?.toString()?.trim('"')
                }.getOrNull()
                throw ApiException(resp.code, msg ?: "Server error ${resp.code}")
            }
            text
        }
    }
}
