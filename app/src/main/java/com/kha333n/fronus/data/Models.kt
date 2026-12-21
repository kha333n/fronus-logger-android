package com.kha333n.fronus.data

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.math.BigDecimal

/**
 * Shapes of the backend's JSON (fronus-logger-server, docs/APP-API.md and the v0.3 contract).
 * Everything the v0.3 server added is optional, so an older server still parses.
 */

@Serializable
data class LoginResponse(val token: String)

/**
 * An object, or null for anything else: PHP encodes an empty map as `[]`, which must not
 * fail the whole response.
 */
@OptIn(ExperimentalSerializationApi::class)
open class ObjectOrNull<T : Any>(private val inner: KSerializer<T>) : KSerializer<T?> {
    override val descriptor: SerialDescriptor = inner.descriptor.nullable

    override fun deserialize(decoder: Decoder): T? {
        val json = decoder as? JsonDecoder ?: return inner.deserialize(decoder)
        val e = json.decodeJsonElement()
        return if (e is JsonObject) json.json.decodeFromJsonElement(inner, e) else null
    }

    override fun serialize(encoder: Encoder, value: T?) {
        if (value == null) encoder.encodeNull() else inner.serialize(encoder, value)
    }
}

object JsonObjectOrNull : ObjectOrNull<JsonObject>(JsonObject.serializer())
object LocalInfoOrNull : ObjectOrNull<LocalInfo>(LocalInfo.serializer())
object LoggerInfoOrNull : ObjectOrNull<LoggerInfo>(LoggerInfo.serializer())
object TotalsOrNull : ObjectOrNull<Totals>(Totals.serializer())

@Serializable
data class Reading(
    val ts: Long = 0,
    val mode: String? = null,
    @SerialName("grid_v") val gridV: Double? = null,
    @SerialName("grid_hz") val gridHz: Double? = null,
    @SerialName("out_v") val outV: Double? = null,
    @SerialName("out_hz") val outHz: Double? = null,
    @SerialName("load_va") val loadVa: Double? = null,
    @SerialName("load_w") val loadW: Double? = null,
    @SerialName("load_pct") val loadPct: Double? = null,
    @SerialName("bus_v") val busV: Double? = null,
    @SerialName("batt_v") val battV: Double? = null,
    @SerialName("batt_chg_a") val battChgA: Double? = null,
    @SerialName("batt_dis_a") val battDisA: Double? = null,
    val soc: Double? = null,
    @SerialName("temp_c") val tempC: Double? = null,
    @SerialName("pv_v") val pvV: Double? = null,
    @SerialName("pv_a") val pvA: Double? = null,
    @SerialName("pv_w") val pvW: Double? = null,
    @SerialName("load_on") val loadOn: Boolean? = null,
    val charging: Boolean? = null,
    @SerialName("scc_charging") val sccCharging: Boolean? = null,
    @SerialName("ac_charging") val acCharging: Boolean? = null,
    val warning: Boolean? = null,
    val fault: Boolean? = null,
    @SerialName("grid_connected") val gridConnected: Boolean = true,
    @SerialName("grid_w") val gridW: Double? = null,
) {
    val chargeW: Double get() = (battV ?: 0.0) * (battChgA ?: 0.0)

    /**
     * On grid (line mode) this inverter reports 0 W for any house load under ~150 W while its
     * output is live, so 0 W there means "small, not measured", not "nothing".
     */
    val loadUnmeasured: Boolean get() = mode == "L" && (loadW ?: 1.0) <= 0.0 && (outV ?: 0.0) > 100
    val dischargeW: Double get() = (battV ?: 0.0) * (battDisA ?: 0.0)

    /** Voltage at the inverter's grid input decides whether the grid is there (not the relay state). */
    val gridPresent: Boolean get() = (gridV ?: 0.0) >= 100
}

@Serializable
data class LocalInfo(
    val ip: String? = null,
    val ssid: String? = null,
    val port: Int = 80,
    val username: String? = null,
    val password: String? = null,
)

/** The logger's own health, from the device endpoint (and live from the logger when on home Wi-Fi). */
@Serializable
data class LoggerInfo(
    val fw: String? = null,
    val queued: Int? = null,
    val thinned: Int? = null,
    val rssi: Int? = null,
    @SerialName("free_heap") val freeHeap: Long? = null,
    @SerialName("uptime_s") val uptimeS: Long? = null,
    val ip: String? = null,
    val ssid: String? = null,
    @SerialName("last_upload_at") val lastUploadAt: Long? = null,
    /** Why the grid relay is as it is now, in the logger's words. */
    val relay: String? = null,
    /** Inverter cable link (fw 0.6.3+): share of clean replies and failed replies, last 10 minutes. */
    @SerialName("link_ok_pct") val linkOkPct: Int? = null,
    @SerialName("link_errors_10m") val linkErrors10m: Int? = null,
    /** 10 s readings in the last hour: skipped (no clean reply in that slot) and recorded. */
    @SerialName("skipped_1h") val skipped1h: Int? = null,
    @SerialName("kept_1h") val kept1h: Int? = null,
)

@Serializable
data class Alert(
    val id: Long = 0,
    val code: String = "",
    val severity: String = "info",       // "info", "warning" or "fault"
    val title: String = "",
    @SerialName("started_at") val startedAt: Long = 0,
    @SerialName("ended_at") val endedAt: Long? = null,
    val details: JsonElement? = null,
) {
    val active: Boolean get() = endedAt == null

    /** Anything that is not "info" is a real alert (warning or fault). */
    val isAlert: Boolean get() = severity != "info"

    val key: String get() = if (id != 0L) "$id" else "$code@$startedAt"

    /** The server's detail line: plain text, or an object with a text field. */
    val detailText: String?
        get() = when (val d = details) {
            null, JsonNull -> null
            is JsonPrimitive -> d.contentOrNull?.takeIf { it.isNotBlank() }
            is JsonObject -> listOf("text", "message", "detail", "body")
                .firstNotNullOfOrNull { k -> (d[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } }
            else -> null
        }
}

@Serializable
data class Device(
    val name: String,
    val model: String? = null,
    val firmware: String? = null,
    val latest: Reading? = null,
    @SerialName("last_seen_at") val lastSeenAt: Long? = null,
    @SerialName("age_seconds") val ageSeconds: Long? = null,
    val online: Boolean = false,
    @Serializable(with = LocalInfoOrNull::class) val local: LocalInfo? = null,
    @SerialName("active_alerts") val activeAlerts: List<Alert> = emptyList(),
    @SerialName("settings_pending") val settingsPending: Boolean = false,
    @SerialName("inverter_loss_w") val inverterLossW: Int = 100,
    /** False while the logger's relay is not wired into the grid line (server works it out). */
    @SerialName("relay_cuts_grid") val relayCutsGrid: Boolean = true,
    @Serializable(with = TotalsOrNull::class) @SerialName("today_totals") val todayTotals: Totals? = null,
    /** What the inverter reports now: setting key → semantic value. */
    @Serializable(with = JsonObjectOrNull::class) val inverter: JsonObject? = null,
    @Serializable(with = LoggerInfoOrNull::class) val logger: LoggerInfo? = null,
)

@Serializable
data class DevicesResponse(val devices: List<Device> = emptyList())

@Serializable
data class AlertsResponse(val alerts: List<Alert> = emptyList())

@Serializable
data class Totals(
    @SerialName("pv_kwh") val pvKwh: Double = 0.0,
    @SerialName("load_kwh") val loadKwh: Double = 0.0,
    @SerialName("grid_kwh") val gridKwh: Double = 0.0,
    @SerialName("batt_charge_kwh") val battChargeKwh: Double = 0.0,
    @SerialName("batt_discharge_kwh") val battDischargeKwh: Double = 0.0,
    @SerialName("house_sun_kwh") val houseSunKwh: Double? = null,
    @SerialName("house_batt_kwh") val houseBattKwh: Double? = null,
    @SerialName("house_grid_kwh") val houseGridKwh: Double? = null,
    @SerialName("sun_batt_kwh") val sunBattKwh: Double? = null,
    @SerialName("grid_batt_kwh") val gridBattKwh: Double? = null,
    @SerialName("own_use_kwh") val ownUseKwh: Double? = null,
    @SerialName("losses_kwh") val lossesKwh: Double? = null,
    @SerialName("self_powered_pct") val selfPoweredPct: Double? = null,
    val saved: Double? = null,
    val wasted: Double? = null,
    val savings: Double? = null,          // older servers: same as saved
    val currency: String = "PKR",
    @SerialName("price_now") val priceNow: Double? = null,
) {
    val savedOrOld: Double? get() = saved ?: savings
    val hasSplit: Boolean get() = houseSunKwh != null && houseBattKwh != null && houseGridKwh != null

    /** House share run on sun and battery, in %. */
    val selfPowered: Double?
        get() = selfPoweredPct ?: if (hasSplit && loadKwh > 0) ((houseSunKwh!! + houseBattKwh!!) / loadKwh * 100) else null
}

@Serializable
data class Stats(
    val range: String = "day",
    val timezone: String = "Asia/Karachi",
    val from: Long = 0,
    val to: Long = 0,
    val totals: Totals = Totals(),
    val series: List<JsonObject> = emptyList(),
)

@Serializable
data class TariffEntry(
    @SerialName("rate_per_kwh") val ratePerKwh: Double? = null,
    val currency: String? = null,
    /** Unix seconds or a date string, depending on the server. */
    @SerialName("effective_from") val effectiveFrom: JsonElement? = null,
)

@Serializable
data class SettingsResponse(
    @Serializable(with = JsonObjectOrNull::class) val desired: JsonObject? = null,
    @Serializable(with = JsonObjectOrNull::class) val reported: JsonObject? = null,
    val pending: Boolean = false,
    @SerialName("tariff_per_kwh") val tariffPerKwh: Double? = null,
    val currency: String = "PKR",
    @SerialName("grid_lost_alert_soc") val gridLostAlertSoc: Int? = null,
    @SerialName("inverter_loss_w") val inverterLossW: Int = 100,
    @SerialName("tariff_history") val tariffHistory: List<TariffEntry> = emptyList(),
    /** The inverter settings the app may change, in display order. Parsed leniently by [settingOptions]. */
    @Serializable(with = JsonObjectOrNull::class) val options: JsonObject? = null,
    /** Labels and units for every inverter setting the app shows read-only (Details). */
    @Serializable(with = JsonObjectOrNull::class) val display: JsonObject? = null,
) {
    /** desired first (a change may still be on its way), then what the logger reported. */
    fun value(key: String): JsonElement? = desired?.get(key)?.takeIf { it != JsonNull } ?: reported?.get(key)?.takeIf { it != JsonNull }
}

/** One inverter setting as the server describes it in `options`. */
data class SettingOption(
    val key: String,
    val label: String,
    val group: String,
    val type: String,              // "choice" or "number"
    val unit: String?,
    val values: List<JsonPrimitive>,
    val labels: Map<String, String>,
    val help: String?,
) {
    val isOnOff: Boolean get() = type == "choice" && values.map { canonical(it) }.toSet() == setOf("on", "off")
}

/** `options` in server order; an entry the app cannot read is skipped rather than failing the screen. */
fun SettingsResponse.settingOptions(): List<SettingOption> = parseOptions(options)

/** `display` (every setting shown read-only), falling back to `options` for an older server. */
fun SettingsResponse.displayOptions(): List<SettingOption> = parseOptions(display).ifEmpty { settingOptions() }

private fun parseOptions(json: JsonObject?): List<SettingOption> = json.orEmpty().mapNotNull { (key, raw) ->
    runCatching {
        val o = raw.jsonObject
        fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
        val labels = (o["labels"] as? JsonObject).orEmpty()
            .mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { canonicalKey(k) to it } }.toMap().toMutableMap()
        str("zero_label")?.let { labels.putIfAbsent("0", it) }
        SettingOption(
            key = key,
            label = str("label") ?: key,
            group = str("group") ?: "Inverter",
            type = str("type") ?: "choice",
            unit = str("unit"),
            values = (o["values"] as? JsonArray).orEmpty().mapNotNull { it as? JsonPrimitive },
            labels = labels,
            help = str("help"),
        )
    }.getOrNull()
}

/** One stable text form for a setting value, so 54, 54.0 and "54" compare equal. */
fun canonical(e: JsonElement?): String {
    val p = e as? JsonPrimitive ?: return ""
    if (p == JsonNull) return ""
    if (p.isString) return p.content
    return canonicalKey(p.content)
}

private fun canonicalKey(text: String): String =
    runCatching { BigDecimal(text).stripTrailingZeros().toPlainString() }.getOrDefault(text)
