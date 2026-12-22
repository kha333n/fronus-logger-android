package com.kha333n.fronus.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Authenticator
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/** One value pushed by the logger's own web page: entity id → number, text or on/off. */
data class LiveUpdate(val id: String, val number: Double?, val text: String?, val flag: Boolean?)

/**
 * Talks to the logger directly on the home Wi-Fi: ESPHome's web API, with its
 * digest login. `/events` streams every value as it changes.
 */
class LocalLink {
    private val json = Json { ignoreUnknownKeys = true }

    private fun client(info: LocalInfo, readTimeoutSec: Long) = OkHttpClient.Builder()
        // The logger and the phone both doze their Wi-Fi radios, so the first packet is sometimes
        // lost and resent after 1 s (then 3 s). 4 s rides out two resends.
        .connectTimeout(4000, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
        .authenticator(DigestAuthenticator(info.username.orEmpty(), info.password.orEmpty()))
        .build()

    private fun base(info: LocalInfo) = "http://${info.ip}:${info.port}"

    /** True when the logger answers on this network. */
    suspend fun reachable(info: LocalInfo): Boolean = withContext(Dispatchers.IO) {
        if (info.ip.isNullOrBlank()) return@withContext false
        runCatching {
            client(info, 5).newCall(Request.Builder().url(base(info) + "/").build()).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    fun events(info: LocalInfo): Flow<LiveUpdate> = callbackFlow {
        // The logger sends a value about every second and a ping every ~8 s. 25 s of silence means
        // the link is dead (e.g. the logger restarted), so give up and let the feed fall back.
        val call = client(info, 25).newCall(
            Request.Builder().url(base(info) + "/events").header("Accept", "text/event-stream").build(),
        )
        launch(Dispatchers.IO) {
            try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
                    val source = resp.body.source()
                    var event = ""
                    while (true) {
                        val line = source.readUtf8Line() ?: break
                        when {
                            line.startsWith("event:") -> event = line.substringAfter(':').trim()
                            line.startsWith("data:") && event == "state" ->
                                parse(line.substringAfter(':').trim())?.let { trySend(it) }
                        }
                    }
                }
                close()
            } catch (e: Exception) {
                close(e)
            }
        }
        awaitClose { call.cancel() }
    }

    private fun parse(data: String): LiveUpdate? = runCatching {
        val obj = json.parseToJsonElement(data) as JsonObject
        val id = obj["id"]?.jsonPrimitive?.content ?: return null
        val value = obj["value"] as? JsonPrimitive
        LiveUpdate(
            id = id,
            number = value?.doubleOrNull,
            text = if (value?.isString == true) value.content else obj["state"]?.jsonPrimitive?.content,
            flag = value?.booleanOrNull,
        )
    }.getOrNull()
}

/** HTTP digest authentication (RFC 2617, MD5), as ESPHome's web server asks for. */
class DigestAuthenticator(private val user: String, private val pass: String) : Authenticator {
    private var count = 0
    private val random = SecureRandom()

    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.priorResponse != null) return null   // already tried once: wrong login
        val header = response.headers("WWW-Authenticate").firstOrNull { it.startsWith("Digest", true) } ?: return null
        val p = Regex("""(\w+)=(?:"([^"]*)"|([^,\s]*))""").findAll(header.substringAfter(' '))
            .associate { it.groupValues[1].lowercase() to it.groupValues[2].ifEmpty { it.groupValues[3] } }
        val realm = p["realm"] ?: return null
        val nonce = p["nonce"] ?: return null
        val qop = p["qop"]?.split(',')?.map { it.trim() }?.firstOrNull { it == "auth" }
        val request = response.request
        val uri = request.url.encodedPath + (request.url.encodedQuery?.let { "?$it" } ?: "")
        val ha1 = md5("$user:$realm:$pass")
        val ha2 = md5("${request.method}:$uri")
        val nc = "%08x".format(++count)
        val cnonce = ByteArray(8).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        val digest = if (qop != null) md5("$ha1:$nonce:$nc:$cnonce:$qop:$ha2") else md5("$ha1:$nonce:$ha2")
        val value = buildString {
            append("Digest username=\"$user\", realm=\"$realm\", nonce=\"$nonce\", uri=\"$uri\", response=\"$digest\"")
            p["opaque"]?.let { append(", opaque=\"$it\"") }
            if (qop != null) append(", qop=$qop, nc=$nc, cnonce=\"$cnonce\"")
            p["algorithm"]?.let { append(", algorithm=$it") }
        }
        return request.newBuilder().header("Authorization", value).build()
    }

    private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
