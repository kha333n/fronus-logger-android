package com.kha333n.fronus.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.style.TextOverflow
import android.app.Application
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.data.Alert
import com.kha333n.fronus.data.Reading
import com.kha333n.fronus.data.SettingsResponse
import com.kha333n.fronus.data.Totals
import com.kha333n.fronus.data.canonical
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

data class HomeExtras(
    val settings: SettingsResponse? = null,   // relay limits and the grid-loss alert %, for the battery card
    val todayFallback: Totals? = null,        // today's totals from /stats when the server has no today_totals yet
)

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as FronusApp).container
    val live = c.live.state
    val extras = MutableStateFlow(HomeExtras())

    /** Runs while Home is on screen; the live data itself comes from the shared feed. */
    suspend fun run() = coroutineScope {
        launch {
            while (true) {
                runCatching { c.api.settings(c.deviceName()) }.onSuccess { s -> extras.update { it.copy(settings = s) } }
                delay(60_000)
            }
        }
        launch {
            while (true) {
                if (live.value.device?.todayTotals == null) {
                    runCatching { c.api.stats(c.deviceName(), "day", LocalDate.now(ZONE).toString()).totals }
                        .onSuccess { t -> extras.update { it.copy(todayFallback = t) } }
                }
                delay(60_000)
            }
        }
    }
}

@Composable
fun HomeScreen(onOpenDetails: () -> Unit, onOpenAlerts: () -> Unit, vm: HomeViewModel = viewModel()) {
    LaunchedEffect(Unit) { vm.run() }
    val s by vm.live.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
    val r = s.reading
    val now by tickingNow()
    val ageSec = if (s.receivedAtMs == 0L) null else ((now - s.receivedAtMs) / 1000).coerceAtLeast(0)
    val alerts = s.device?.activeAlerts.orEmpty()
    val activeAlert = alerts.firstOrNull { it.isAlert }
    val gridLostSince = (alerts.firstOrNull { it.code == "line_fail" } ?: alerts.firstOrNull { it.code == "grid_lost_low_battery" })?.startedAt

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // One line: shrinks a little for the longer states instead of wrapping.
            BasicText(
                headline(r), modifier = Modifier.weight(1f), maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 24.sp, stepSize = 1.sp),
                style = LocalTextStyle.current.merge(fontWeight = FontWeight.W500, letterSpacing = (-0.02).em, color = C.text),
            )
            val fresh = ageSec != null && ageSec < 60
            StatusPill(
                text = when {
                    ageSec == null -> "Waiting"
                    fresh -> "Live"
                    else -> "Delayed"
                },
                dot = if (fresh) C.battery else C.muted, blink = fresh,
                icon = if (s.direct) Icons.wifi else Icons.cloud,
                iconDescription = if (s.direct) "Direct on home Wi-Fi" else "Via server",
            )
        }
        Text(
            shortDate(LocalDate.now(ZONE)) + " · " + (ageSec?.let { "updated ${ageText(it)}" } ?: "waiting for data") +
                " · " + (if (s.direct) "home Wi-Fi" else "via server"),
            fontSize = 13.sp, color = C.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp),
        )

        if (s.error != null) ErrorLine("Can't reach the server: ${s.error}", Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp))

        FlowHero(
            r, gridLostSince, onClick = onOpenDetails, modifier = Modifier.padding(top = 12.dp),
            relayCutsGrid = s.device?.relayCutsGrid ?: true,
            gridAlert = alerts.any { it.code == "grid_lost_low_battery" },
        )

        activeAlert?.let { AlertBanner(it, onOpenAlerts) }
        BatteryCard(r, extras.settings)
        TodayCard(s.device?.todayTotals ?: extras.todayFallback)

        Panel(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).clip(CardShape).clickable(onClick = onOpenDetails)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("All readings", fontSize = 15.sp, fontWeight = FontWeight.W500)
                    Text("Grid, output, battery, solar, inverter and logger", fontSize = 12.sp, color = C.muted, modifier = Modifier.padding(top = 2.dp))
                }
                Icon(Icons.right, null, tint = C.muted, modifier = Modifier.size(18.dp))
            }
        }
        BottomClearance()
    }
}

/** The status headline, from what the inverter is doing now. */
private fun headline(r: Reading?): String {
    if (r == null) return "Waiting for data"
    val pv = r.pvW ?: 0.0
    val load = r.loadW ?: 0.0
    return when {
        r.mode == "F" || r.fault == true -> "Inverter fault"
        // The inverter's "AC charging" flag stays set while the charger is merely allowed,
        // so only the measured charge power decides.
        r.mode == "L" && r.chargeW > pv + 50 -> "Charging from grid"
        r.mode == "L" -> "Running on grid"
        pv > FLOW_MIN_W && pv + FLOW_MIN_W >= load -> "Running on sun"
        pv > FLOW_MIN_W -> "Sun and battery"
        load > 0 || r.dischargeW > FLOW_MIN_W -> "Running on battery"
        r.mode == "S" -> "On standby"
        else -> "All quiet"
    }
}

@Composable
private fun AlertBanner(a: Alert, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).fillMaxWidth().clip(shape)
            .background(C.alert.copy(alpha = 0.1f)).hairline(shape, C.alert.copy(alpha = 0.35f))
            .clickable(onClickLabel = "Open alerts", onClick = onOpen).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BlinkDot(C.alert, blink = true)
        Column(Modifier.weight(1f)) {
            Text(a.title, fontSize = 15.sp, fontWeight = FontWeight.W500)
            Text(a.detailText ?: "Active since ${hhmm(a.startedAt)}", fontSize = 12.sp, color = C.alert, modifier = Modifier.padding(top = 2.dp))
        }
        Icon(Icons.right, null, tint = C.alert, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun BatteryCard(r: Reading?, settings: SettingsResponse?) {
    val soc = r?.soc
    val alertSoc = settings?.gridLostAlertSoc ?: 30
    val relayMode = settings?.value("grid_mode")?.let { canonical(it) }
    val onSoc = settings?.value("grid_on_soc")?.let { canonical(it).toDoubleOrNull()?.roundToInt() }
    val offSoc = settings?.value("grid_off_soc")?.let { canonical(it).toDoubleOrNull()?.roundToInt() }
    val auto = relayMode == "auto" && onSoc != null && offSoc != null
    val low = soc != null && soc <= alertSoc
    val charge = r?.chargeW ?: 0.0
    val discharge = r?.dischargeW ?: 0.0

    Panel(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("Battery", fontSize = 13.sp, color = C.muted)
                NumberUnit(
                    whole(soc), "%", Modifier.padding(top = 4.dp), size = 34.sp, unitSize = 20.sp, weight = FontWeight.W300,
                    unitWeight = FontWeight.W300,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                val first = buildAnnotatedString {
                    when {
                        charge > FLOW_MIN_W -> {
                            val pv = r?.pvW ?: 0.0
                            val from = when {
                                r?.mode == "L" && charge > pv + 50 && pv > FLOW_MIN_W -> " from sun and grid"
                                r?.mode == "L" && charge > pv + 50 -> " from grid"
                                else -> " from solar"
                            }
                            withStyle(SpanStyle(color = C.battery)) { append("+" + watts(charge)) }
                            append(from)
                        }
                        discharge > FLOW_MIN_W -> {
                            withStyle(SpanStyle(color = C.text)) { append(watts(discharge)) }
                            append(" to the house")
                        }
                        r == null -> append("–")
                        else -> append("Idle")
                    }
                }
                Text(first, fontSize = 13.sp, lineHeight = 19.sp, color = C.muted, style = Num)
                val amps = if (charge >= discharge) r?.battChgA else r?.battDisA
                Text("${one(r?.battV, " V")} · ${one(amps, " A")}", fontSize = 13.sp, lineHeight = 19.sp, color = C.muted, style = Num)
            }
        }

        SocCells(soc, low, Modifier.padding(top = 14.dp))

        // Markers under the cells: the relay's on/off levels, and the alert level once the battery is below it.
        val markers = buildList {
            if (auto) {
                add(Triple(onSoc, "$onSoc", C.grid))
                add(Triple(offSoc, "$offSoc", C.grid))
            }
            if (low) {
                removeAll { it.first == alertSoc }
                add(Triple(alertSoc, "$alertSoc alert", C.alert))
            }
        }
        if (markers.isNotEmpty()) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(18.dp).padding(top = 4.dp)) {
                markers.forEach { (pct, label, color) ->
                    val x = maxWidth * (pct / 100f)
                    val flip = pct > 80
                    Box(Modifier.offset(x = x).width(1.dp).height(14.dp).background(color))
                    Text(
                        label, fontSize = 11.sp, lineHeight = 14.sp, color = if (color == C.alert) C.alert else C.muted, style = Num,
                        modifier = if (flip) Modifier.align(Alignment.TopEnd).padding(end = maxWidth - x + 3.dp) else Modifier.offset(x = x + 4.dp),
                    )
                }
            }
        }

        val caption = when {
            low && auto -> "Below your $alertSoc% alert. Relay reconnects at $onSoc%."
            low -> "Below your $alertSoc% alert."
            auto -> "Grid relay connects at $onSoc% and disconnects at $offSoc%"
            relayMode == "on" -> "Grid relay keeps the grid connected"
            relayMode == "off" -> "Grid relay keeps the grid disconnected"
            else -> null
        }
        if (caption != null) Text(caption, fontSize = 12.sp, color = C.muted, modifier = Modifier.padding(top = if (markers.isEmpty()) 10.dp else 2.dp))
    }
}

/** 20 cells of 5 %; coral at or below the grid-loss alert level. The top filled cell breathes. */
@Composable
private fun SocCells(soc: Double?, low: Boolean, modifier: Modifier) {
    val filled = soc?.let { (it / 5).roundToInt().coerceIn(0, 20) } ?: 0
    val reduced = rememberReducedMotion()
    val blink = if (reduced) null else rememberInfiniteTransition(label = "cell").animateFloat(
        1f, 0.35f, infiniteRepeatable(tween(1000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a",
    )
    val on = if (low) C.alert else C.battery
    Row(modifier.fillMaxWidth().height(22.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(20) { i ->
            val isOn = i < filled
            val top = isOn && i == filled - 1
            Box(
                Modifier.weight(1f).fillMaxSize()
                    .graphicsLayer { alpha = if (top) blink?.value ?: 1f else 1f }
                    .clip(RoundedCornerShape(4.dp)).background(if (isOn) on else C.track),
            )
        }
    }
}

@Composable
private fun TodayCard(t: Totals?) {
    Panel(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            NumberUnit(
                kwhNum(t?.loadKwh), " kWh used today", Modifier.weight(1f), size = 26.sp, unitSize = 14.sp, weight = FontWeight.W300,
            )
            val saved = t?.savedOrOld
            val wasted = t?.wasted
            Column(horizontalAlignment = Alignment.End) {
                if (saved == null && wasted == null) {
                    Text(if (t == null) "" else "Set a price in Control", fontSize = 13.sp, color = C.muted)
                } else {
                    Text("Saved ${money(saved, t.currency)}", fontSize = 13.sp, lineHeight = 18.sp, color = C.battery, style = Num)
                    Text("Wasted ${money(wasted, t.currency)}", fontSize = 13.sp, lineHeight = 18.sp, color = C.alert, style = Num)
                }
            }
        }
        val sun = t?.houseSunKwh
        val batt = t?.houseBattKwh
        val grid = t?.houseGridKwh
        SplitBar(listOf(sun to C.sun, batt to C.battery, grid to C.grid), Modifier.padding(top = 12.dp).height(12.dp), radius = 6, gap = 3)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(sun to "from sun", batt to "from battery", grid to "from grid").forEach { (v, label) ->
                Column(Modifier.weight(1f)) {
                    Text(kwhNum(v), fontSize = 17.sp, fontWeight = FontWeight.W500, style = Num)
                    Text(label, fontSize = 12.sp, color = C.muted)
                }
            }
        }
    }
}

/**
 * A horizontal bar split into coloured parts by value; outer ends rounder than the joins.
 * Empty (a muted track) when no part has a value.
 */
@Composable
fun SplitBar(parts: List<Pair<Double?, Color>>, modifier: Modifier, radius: Int, gap: Int, alphas: List<Float>? = null) {
    val shown = parts.mapIndexedNotNull { i, (v, c) -> if (v != null && v > 0) Triple(v, c, alphas?.get(i) ?: 1f) else null }
    if (shown.isEmpty()) {
        Box(modifier.fillMaxWidth().clip(RoundedCornerShape(radius.dp)).background(C.track))
        return
    }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
        shown.forEachIndexed { i, (v, c, a) ->
            val r = radius.dp
            val s = 2.dp
            val shape = RoundedCornerShape(
                topStart = if (i == 0) r else s, bottomStart = if (i == 0) r else s,
                topEnd = if (i == shown.lastIndex) r else s, bottomEnd = if (i == shown.lastIndex) r else s,
            )
            Box(Modifier.weight(v.toFloat()).fillMaxSize().clip(shape).background(c.copy(alpha = c.alpha * a)))
        }
    }
}

/** Current time, updated every second, for "updated N s ago". */
@Composable
fun tickingNow(): State<Long> {
    val state = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            state.longValue = System.currentTimeMillis()
            delay(1000)
        }
    }
    return state
}
