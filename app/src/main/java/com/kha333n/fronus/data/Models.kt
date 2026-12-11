package com.kha333n.fronus.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Shapes of the backend's JSON (fronus-logger-server, docs/APP-API.md). */

@Serializable
data class LoginResponse(val token: String)

@Serializable
data class Reading(
    val ts: Long = 0,
    @SerialName("grid_v") val gridV: Double? = null,
    @SerialName("grid_hz") val gridHz: Double? = null,
    @SerialName("out_v") val outV: Double? = null,
    @SerialName("load_va") val loadVa: Double? = null,
    @SerialName("load_w") val loadW: Double? = null,
    @SerialName("load_pct") val loadPct: Double? = null,
    @SerialName("batt_v") val battV: Double? = null,
    @SerialName("batt_chg_a") val battChgA: Double? = null,
    @SerialName("batt_dis_a") val battDisA: Double? = null,
    val soc: Double? = null,
    @SerialName("temp_c") val tempC: Double? = null,
    @SerialName("pv_v") val pvV: Double? = null,
    @SerialName("pv_w") val pvW: Double? = null,
    val mode: String? = null,
    @SerialName("grid_connected") val gridConnected: Boolean = true,
    @SerialName("grid_w") val gridW: Double? = null,
)

@Serializable
data class LocalInfo(
    val ip: String? = null,
    val ssid: String? = null,
    val port: Int = 80,
    val username: String? = null,
    val password: String? = null,
)

@Serializable
data class Alert(
    val id: Long,
    val code: String,
    val severity: String,
    val title: String,
    @SerialName("started_at") val startedAt: Long,
    @SerialName("ended_at") val endedAt: Long? = null,
    val active: Boolean = false,
)

@Serializable
data class Device(
    val name: String,
    val model: String? = null,
    val firmware: String? = null,
    val latest: Reading? = null,
    @SerialName("age_seconds") val ageSeconds: Long? = null,
    val online: Boolean = false,
    val local: LocalInfo? = null,
    @SerialName("active_alerts") val activeAlerts: List<Alert> = emptyList(),
    @SerialName("settings_pending") val settingsPending: Boolean = false,
    @SerialName("inverter_loss_w") val inverterLossW: Int = 100,
)

@Serializable
data class DevicesResponse(val devices: List<Device>)

@Serializable
data class AlertsResponse(val alerts: List<Alert>)

@Serializable
data class Totals(
    @SerialName("pv_kwh") val pvKwh: Double = 0.0,
    @SerialName("load_kwh") val loadKwh: Double = 0.0,
    @SerialName("grid_kwh") val gridKwh: Double = 0.0,
    @SerialName("batt_charge_kwh") val battChargeKwh: Double = 0.0,
    @SerialName("batt_discharge_kwh") val battDischargeKwh: Double = 0.0,
    @SerialName("self_powered_pct") val selfPoweredPct: Double? = null,
    val savings: Double? = null,
    val currency: String = "PKR",
    @SerialName("load_unknown_hours") val loadUnknownHours: Double = 0.0,
)

@Serializable
data class Stats(
    val range: String,
    val timezone: String = "UTC",
    val from: Long = 0,
    val to: Long = 0,
    val totals: Totals = Totals(),
    val series: List<JsonObject> = emptyList(),
)

@Serializable
data class SettingsResponse(
    val desired: JsonObject? = null,
    val reported: JsonObject? = null,
    val pending: Boolean = false,
    @SerialName("tariff_per_kwh") val tariffPerKwh: Double? = null,
    val currency: String = "PKR",
    @SerialName("grid_lost_alert_soc") val gridLostAlertSoc: Int? = null,
    @SerialName("inverter_loss_w") val inverterLossW: Int = 100,
)
