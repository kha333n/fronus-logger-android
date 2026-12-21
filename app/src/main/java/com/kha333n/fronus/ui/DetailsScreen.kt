package com.kha333n.fronus.ui

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.data.SettingOption
import com.kha333n.fronus.data.canonical
import com.kha333n.fronus.data.displayOptions
import kotlinx.coroutines.flow.MutableStateFlow

class DetailsViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as FronusApp).container
    val live = c.live.state

    /** Labels and units of the inverter settings, from the settings endpoint (fetched once). */
    val options = MutableStateFlow<Map<String, SettingOption>>(emptyMap())

    suspend fun loadOptions() {
        if (options.value.isNotEmpty()) return
        runCatching { c.api.settings(c.deviceName()).displayOptions() }
            .onSuccess { list -> options.value = list.associateBy { it.key } }
    }
}

/** Every live value, grouped, label left and value right. Updates like Home (direct on home Wi-Fi, else via the server). */
@Composable
fun DetailsScreen(onBack: () -> Unit, onOpenControl: () -> Unit, vm: DetailsViewModel = viewModel()) {
    LaunchedEffect(Unit) { vm.loadOptions() }
    val s by vm.live.collectAsStateWithLifecycle()
    val options by vm.options.collectAsStateWithLifecycle()
    val now by tickingNow()
    val r = s.reading
    val d = s.device
    val log = s.logger
    val ageSec = if (s.receivedAtMs == 0L) null else ((now - s.receivedAtMs) / 1000).coerceAtLeast(0)
    val fresh = ageSec != null && ageSec < 60

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBack).semantics { contentDescription = "Back" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.left, null, tint = C.text, modifier = Modifier.size(20.dp)) }
            ScreenTitle("All readings", Modifier.weight(1f).padding(start = 4.dp))
            StatusPill(
                if (ageSec == null) "Waiting" else if (fresh) "Live" else "Delayed",
                if (fresh) C.battery else C.muted, blink = fresh,
                icon = if (s.direct) Icons.wifi else Icons.cloud,
                iconDescription = if (s.direct) "Direct on home Wi-Fi" else "Via server",
            )
        }
        Text(
            (ageSec?.let { "Updated ${ageText(it)}" } ?: "Waiting for data") + " · " + (d?.model ?: "Inverter"),
            fontSize = 13.sp, color = C.muted, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp),
        )
        if (s.error != null) ErrorLine("Can't reach the server: ${s.error}", Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp))

        Section("Grid") {
            InfoRow("Voltage", one(r?.gridV, " V"))
            InfoRow("Frequency", one(r?.gridHz, " Hz"))
            InfoRow("Estimated import", watts(r?.gridW))
            val wired = d?.relayCutsGrid ?: true
            InfoRow(
                "Relay",
                r?.let {
                    when {
                        wired -> if (it.gridConnected) "Connected" else "Disconnected"
                        else -> (if (it.gridConnected) "On" else "Off") + " · not wired in"
                    }
                } ?: "–",
                divider = false,
            )
        }
        Section("Output") {
            InfoRow("Voltage", one(r?.outV, " V"))
            InfoRow("Frequency", one(r?.outHz, " Hz"))
            InfoRow("Load", if (r?.loadUnmeasured == true) "under 150 W (too small to measure on grid)" else watts(r?.loadW))
            InfoRow("Apparent power", whole(r?.loadVa, " VA"))
            InfoRow("Load of rating", whole(r?.loadPct, "%"), divider = false)
        }
        Section("Battery") {
            InfoRow("Charge", pct(r?.soc))
            InfoRow("Voltage", one(r?.battV, " V"))
            InfoRow("Charging current", one(r?.battChgA, " A"))
            InfoRow("Discharge current", one(r?.battDisA, " A"))
            val charge = r?.chargeW ?: 0.0
            val discharge = r?.dischargeW ?: 0.0
            InfoRow(
                "Power",
                when {
                    r == null -> "–"
                    charge > 0 -> "+${watts(charge)} charging"
                    discharge > 0 -> "${watts(discharge)} discharging"
                    else -> "0 W"
                },
                valueColor = if (charge > 0 || discharge > 0) C.battery else C.text, divider = false,
            )
        }
        Section("Solar") {
            InfoRow("PV voltage", one(r?.pvV, " V"))
            InfoRow("PV current", one(r?.pvA, " A"))
            InfoRow("PV power", watts(r?.pvW), valueColor = if ((r?.pvW ?: 0.0) > FLOW_MIN_W) C.sun else C.text, divider = false)
        }
        Section("Inverter") {
            InfoRow("Mode", modeName(r?.mode))
            InfoRow("Heatsink temperature", whole(r?.tempC, " °C"))
            InfoRow("Bus voltage", whole(r?.busV, " V"))
            InfoRow("Load on", yesNo(r?.loadOn))
            // Flags as the inverter reports them; they stay set while charging is allowed, even at 0 A.
            InfoRow("Charging flag", yesNo(r?.charging))
            InfoRow("Solar charging flag", yesNo(r?.sccCharging))
            InfoRow("Grid charging flag", yesNo(r?.acCharging))
            InfoRow("Warning", yesNo(r?.warning), valueColor = if (r?.warning == true) C.alert else C.text)
            InfoRow("Fault", yesNo(r?.fault), valueColor = if (r?.fault == true) C.alert else C.text, divider = false)
        }
        Section("Inverter settings") {
            val inverter = d?.inverter.orEmpty()
            if (inverter.isEmpty()) {
                Text("Not reported yet", fontSize = 14.sp, color = C.muted, modifier = Modifier.padding(vertical = 9.dp))
            }
            inverter.forEach { (key, value) ->
                val o = options[key]
                val v = canonical(value)
                InfoRow(o?.label ?: key.replace('_', ' ').replaceFirstChar { it.uppercase() }, o?.display(v) ?: v.ifEmpty { "–" })
            }
            Row(
                Modifier.fillMaxWidth().clip(CardShape).clickable(onClick = onOpenControl).padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Change in Control", fontSize = 14.sp, fontWeight = FontWeight.W500, modifier = Modifier.weight(1f))
                Icon(Icons.right, null, tint = C.muted, modifier = Modifier.size(18.dp))
            }
        }
        Section("Logger") {
            InfoRow("Firmware", log?.fw ?: d?.firmware ?: "–")
            InfoRow("IP address", log?.ip ?: d?.local?.ip ?: "–")
            InfoRow("Wi-Fi network", log?.ssid ?: d?.local?.ssid ?: "–")
            InfoRow("Signal", log?.rssi?.let { "$it dBm" } ?: "–")
            // Noise on the inverter cable: the logger retries and skips a 10 s reading it can't read cleanly.
            log?.linkOkPct?.let { pct ->
                InfoRow("Inverter link", "$pct% clean (10 min)", valueColor = if (pct < 80) C.alert else C.text)
            }
            log?.skipped1h?.let { skipped ->
                val total = skipped + (log?.kept1h ?: 0)
                InfoRow(
                    "Readings skipped",
                    if (total > 0) "$skipped of $total (1 h)" else "$skipped (1 h)",
                    valueColor = if (total > 0 && skipped * 10 > total) C.alert else C.text,
                )
            }
            InfoRow("Free memory", log?.freeHeap?.let { "${it / 1024} kB" } ?: "–")
            InfoRow("Uptime", log?.uptimeS?.let { durationText(it) } ?: "–")
            InfoRow("Queued readings", log?.queued?.toString() ?: "–")
            log?.thinned?.let { InfoRow("Thinned readings", it.toString()) }
            InfoRow("Last upload", log?.lastUploadAt?.let { ageText((now / 1000 - it).coerceAtLeast(0)) } ?: "–")
            InfoRow("Connection", if (s.direct) "Direct on home Wi-Fi" else "Via server", divider = false)
        }
        Section("Active warnings") {
            val active = d?.activeAlerts.orEmpty()
            if (active.isEmpty()) InfoRow("None", "", divider = false)
            active.forEachIndexed { i, a ->
                InfoRow(a.title, "since ${hhmm(a.startedAt)}", valueColor = if (a.isAlert) C.alert else C.muted, divider = i < active.lastIndex)
            }
        }
        BottomClearance()
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Panel(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), padding = 16.dp) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.W500, color = C.muted, modifier = Modifier.padding(bottom = 2.dp))
        Column(verticalArrangement = Arrangement.Top) { content() }
    }
}

private fun yesNo(b: Boolean?) = when (b) {
    true -> "Yes"
    false -> "No"
    null -> "–"
}
