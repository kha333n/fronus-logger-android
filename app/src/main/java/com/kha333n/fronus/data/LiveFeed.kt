package com.kha333n.fronus.data

import com.kha333n.fronus.Container
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class LiveState(
    val device: Device? = null,       // last device payload from the server
    val reading: Reading? = null,     // newest reading: from the server, or straight from the logger
    val receivedAtMs: Long = 0,       // when `reading` was taken (phone clock)
    val direct: Boolean = false,      // reading straight from the logger on home Wi-Fi
    val logger: LoggerInfo? = null,   // logger health; live values from the logger win while direct
    val error: String? = null,
)

/**
 * Live data shared by Home, Details and Control. Runs only while a screen collects it:
 * polls the server (every 10 s, 30 s while direct) and, when the logger answers on this
 * network, streams its values directly (server-sent events) instead. It looks for the logger
 * every 5 s at first (15 s, then 30 s after repeated misses) and again whenever the network changes.
 */
class LiveFeed(private val c: Container, scope: CoroutineScope) {
    private val internal = MutableStateFlow(LiveState())

    @Volatile private var local: LocalInfo? = null
    @Volatile private var lossW: Int = 100
    @Volatile private var liveLogger = LoggerInfo()

    val state: StateFlow<LiveState> = channelFlow {
        internal.update { it.copy(direct = false) }
        launch {
            while (true) {
                refreshServer()
                delay(if (internal.value.direct) 30_000 else 10_000)
            }
        }
        launch {
            var misses = 0
            while (true) {
                val info = local
                if (info != null && c.local.reachable(info)) {
                    val started = System.currentTimeMillis()
                    runCatching { c.local.events(info).collect { apply(it) } }
                    internal.update { it.copy(direct = false, logger = it.device?.logger) }
                    // A stream that ran a while just dropped: look again in a second. One that
                    // died at once counts as a miss, so a refusing logger is not hammered.
                    if (System.currentTimeMillis() - started > 10_000) { misses = 0; delay(1_000); continue }
                }
                if (info != null) misses++
                // Retry soon (a dozing radio can lose one try), then back off for when away from home.
                // Moving to another network starts over at once.
                val wait = when {
                    info == null -> 2_000L
                    misses <= 3 -> 5_000L
                    misses <= 6 -> 15_000L
                    else -> 30_000L
                }
                if (withTimeoutOrNull(wait) { c.networkChanged.first() } != null) misses = 0
            }
        }
        internal.collect { send(it) }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), internal.value)

    /** Forget everything (sign out). */
    fun reset() {
        local = null
        liveLogger = LoggerInfo()
        internal.value = LiveState()
    }

    private suspend fun refreshServer() {
        runCatching { c.api.device(c.deviceName()) }
            .onSuccess { d ->
                local = d.local
                lossW = d.inverterLossW
                internal.update { s ->
                    val r = d.latest
                    val base = s.copy(device = d, logger = if (s.direct) merge(d.logger) else d.logger, error = null)
                    // Direct values win while they keep coming; if they stall, the server's are newer.
                    val directFresh = s.direct && System.currentTimeMillis() - s.receivedAtMs < 30_000
                    if (directFresh || r == null) base
                    else base.copy(reading = r, receivedAtMs = System.currentTimeMillis() - (d.ageSeconds ?: 0) * 1000)
                }
            }
            .onFailure { e -> internal.update { it.copy(error = e.message ?: "Network error") } }
    }

    private fun merge(server: LoggerInfo?): LoggerInfo {
        val s = server ?: LoggerInfo()
        val l = liveLogger
        return s.copy(rssi = l.rssi ?: s.rssi, queued = l.queued ?: s.queued, freeHeap = l.freeHeap ?: s.freeHeap)
    }

    /** One value from the logger's own event stream (entity names from the logger's ESPHome config). */
    private fun apply(u: LiveUpdate) {
        val n = u.number
        when (u.id) {
            "sensor/Wi-Fi signal" -> liveLogger = liveLogger.copy(rssi = n?.toInt())
            "sensor/Queued readings" -> liveLogger = liveLogger.copy(queued = n?.toInt())
            "sensor/Free memory" -> liveLogger = liveLogger.copy(freeHeap = n?.let { (it * 1024).toLong() })
        }
        internal.update { s ->
            val r = s.reading ?: Reading()
            val next = when (u.id) {
                "sensor/Grid voltage" -> r.copy(gridV = n)
                "sensor/Grid frequency" -> r.copy(gridHz = n)
                "sensor/Output voltage" -> r.copy(outV = n)
                "sensor/Output frequency" -> r.copy(outHz = n)
                "sensor/Load apparent power" -> r.copy(loadVa = n)
                "sensor/Load power" -> r.copy(loadW = n)
                "sensor/Load percent" -> r.copy(loadPct = n)
                "sensor/Bus voltage" -> r.copy(busV = n)
                "sensor/Battery voltage" -> r.copy(battV = n)
                "sensor/Battery charging current" -> r.copy(battChgA = n)
                "sensor/Battery discharge current" -> r.copy(battDisA = n)
                "sensor/Battery" -> r.copy(soc = n)
                "sensor/Heatsink temperature" -> r.copy(tempC = n)
                "sensor/PV voltage" -> r.copy(pvV = n)
                "sensor/PV current" -> r.copy(pvA = n)
                "sensor/PV power" -> r.copy(pvW = n)
                "text_sensor/Mode" -> r.copy(mode = u.text ?: r.mode)
                "binary_sensor/Load on" -> r.copy(loadOn = u.flag ?: r.loadOn)
                "binary_sensor/Charging" -> r.copy(charging = u.flag ?: r.charging)
                "binary_sensor/Solar charging" -> r.copy(sccCharging = u.flag ?: r.sccCharging)
                "binary_sensor/Grid charging" -> r.copy(acCharging = u.flag ?: r.acCharging)
                "binary_sensor/Warning active" -> r.copy(warning = u.flag ?: r.warning)
                "binary_sensor/Fault active" -> r.copy(fault = u.flag ?: r.fault)
                "binary_sensor/Grid relay: grid connected" -> r.copy(gridConnected = u.flag ?: r.gridConnected)
                else -> null
            }
            if (next == null) s.copy(logger = merge(s.device?.logger), direct = true)
            else s.copy(
                reading = next.copy(gridW = estimateGrid(next)), receivedAtMs = System.currentTimeMillis(),
                direct = true, logger = merge(s.device?.logger),
            )
        }
    }

    /** Same rule as the server: line mode carries load + uncovered charging; the inverter's own use whenever the grid is there. */
    private fun estimateGrid(r: Reading): Double {
        val own = if (r.gridPresent) lossW.toDouble() else 0.0
        if (r.mode != "L") return own
        return (r.loadW ?: 0.0) + maxOf(0.0, r.chargeW - (r.pvW ?: 0.0)) + own
    }
}
