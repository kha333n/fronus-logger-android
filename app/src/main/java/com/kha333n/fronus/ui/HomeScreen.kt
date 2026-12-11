package com.kha333n.fronus.ui

import android.app.Application
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.data.Alert
import com.kha333n.fronus.data.LocalInfo
import com.kha333n.fronus.data.LiveUpdate
import com.kha333n.fronus.data.Reading
import com.kha333n.fronus.data.Totals
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

data class HomeState(
    val reading: Reading? = null,
    val receivedAtMs: Long = 0,       // when `reading` was taken (phone clock)
    val direct: Boolean = false,      // reading straight from the logger on home Wi-Fi
    val today: Totals? = null,
    val alerts: List<Alert> = emptyList(),
    val model: String? = null,
    val error: String? = null,
)

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as FronusApp).container
    val state = MutableStateFlow(HomeState())

    @Volatile private var local: LocalInfo? = null
    @Volatile private var lossW: Int = 100

    /** Runs while Home is on screen. */
    suspend fun run() = coroutineScope {
        launch {
            while (true) {
                refreshBackend()
                delay(if (state.value.direct) 30_000 else 10_000)
            }
        }
        launch {
            while (true) {
                val info = local
                if (info != null && c.local.reachable(info)) {
                    runCatching { c.local.events(info).collect { apply(it) } }
                    state.update { it.copy(direct = false) }
                }
                delay(30_000)
            }
        }
        launch {
            while (true) {
                runCatching {
                    val today = LocalDate.now(ZoneId.of("Asia/Karachi")).toString()
                    c.api.stats(c.deviceName(), "day", today).totals
                }.onSuccess { t -> state.update { it.copy(today = t) } }
                delay(60_000)
            }
        }
    }

    private suspend fun refreshBackend() {
        runCatching { c.api.device(c.deviceName()) }
            .onSuccess { d ->
                local = d.local
                lossW = d.inverterLossW
                state.update { s ->
                    val r = d.latest
                    if (s.direct || r == null) s.copy(alerts = d.activeAlerts, model = d.model, error = null)
                    else s.copy(
                        reading = r, receivedAtMs = System.currentTimeMillis() - (d.ageSeconds ?: 0) * 1000,
                        alerts = d.activeAlerts, model = d.model, error = null,
                    )
                }
            }
            .onFailure { e -> state.update { it.copy(error = e.message) } }
    }

    /** One value from the logger's own event stream. */
    private fun apply(u: LiveUpdate) = state.update { s ->
        val r = s.reading ?: Reading()
        val n = u.number
        val next = when (u.id) {
            "sensor/PV power" -> r.copy(pvW = n)
            "sensor/PV voltage" -> r.copy(pvV = n)
            "sensor/Load power" -> r.copy(loadW = n)
            "sensor/Battery" -> r.copy(soc = n)
            "sensor/Battery voltage" -> r.copy(battV = n)
            "sensor/Battery charging current" -> r.copy(battChgA = n)
            "sensor/Battery discharge current" -> r.copy(battDisA = n)
            "sensor/Grid voltage" -> r.copy(gridV = n)
            "sensor/Heatsink temperature" -> r.copy(tempC = n)
            "text_sensor/Mode" -> r.copy(mode = u.text ?: r.mode)
            "binary_sensor/Grid relay: grid connected" -> r.copy(gridConnected = u.flag ?: r.gridConnected)
            else -> return@update s
        }
        s.copy(reading = next.copy(gridW = estimateGrid(next)), receivedAtMs = System.currentTimeMillis(), direct = true)
    }

    /** Same rule as the server: line mode carries load + uncovered charging; the inverter's own use whenever the grid is connected. */
    private fun estimateGrid(r: Reading): Double {
        val gridPresent = (r.gridV ?: 0.0) > 100   // voltage at the inverter input, not the relay state
        val own = if (gridPresent) lossW.toDouble() else 0.0
        if (r.mode != "L") return own
        val charge = (r.battV ?: 0.0) * (r.battChgA ?: 0.0)
        return (r.loadW ?: 0.0) + maxOf(0.0, charge - (r.pvW ?: 0.0)) + own
    }
}

@Composable
fun HomeScreen(onOpenCharts: () -> Unit, vm: HomeViewModel = viewModel()) {
    LaunchedEffect(Unit) { vm.run() }
    val s by vm.state.collectAsStateWithLifecycle()
    val r = s.reading
    val now by tickingNow()
    val ageSec = if (s.receivedAtMs == 0L) null else ((now - s.receivedAtMs) / 1000).coerceAtLeast(0)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.model ?: "Fronus inverter", color = C.muted, fontSize = 13.sp)
                ScreenTitle("Live")
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val fresh = ageSec != null && ageSec < 60
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(if (fresh) Color(0xFF0F2A24) else C.card)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (fresh) C.good else C.faint))
                    Text(
                        if (ageSec == null) "Waiting" else "Live · ${ageText(ageSec)}",
                        color = if (fresh) Color(0xFFBFE9D6) else C.muted, fontSize = 12.sp,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                Text(if (s.direct) "Direct on home Wi-Fi" else "Via server", color = C.muted, fontSize = 11.sp)
            }
        }

        ErrorLine(s.error?.let { "Can't reach the server: $it" })
        s.alerts.firstOrNull { it.severity != "info" }?.let { a ->
            Card(color = C.warnBg) {
                Text(a.title, color = C.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text("Active alert", color = Color(0xFFD9C29A), fontSize = 12.sp)
            }
        }

        EnergyFlow(r)

        Card {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Mode", color = C.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(
                    "${modeName(r?.mode)} · ${r?.tempC?.let { "%.0f °C".format(it) } ?: "–"}",
                    color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Row(verticalAlignment = Alignment.Bottom) {
            Text("Today", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("See charts", color = C.muted, fontSize = 13.sp, modifier = Modifier.clickable(onClick = onOpenCharts).padding(8.dp))
        }
        val t = s.today
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Generated", kwh(t?.pvKwh), C.solar, Modifier.weight(1f))
            StatCard("Used", kwh(t?.loadKwh), C.load, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("From grid (est.)", kwh(t?.gridKwh), C.text, Modifier.weight(1f))
            StatCard("Saved today", money(t?.savings, t?.currency ?: "PKR"), C.good, Modifier.weight(1f), bg = C.goodBg, labelColor = Color(0xFFA7DCC4))
        }
        Box(Modifier.height(12.dp))
    }
}

@Composable
private fun EnergyFlow(r: Reading?) {
    val pv = r?.pvW ?: 0.0
    val load = r?.loadW ?: 0.0
    val charge = (r?.battV ?: 0.0) * (r?.battChgA ?: 0.0)
    val discharge = (r?.battV ?: 0.0) * (r?.battDisA ?: 0.0)
    val grid = r?.gridW ?: 0.0
    val phase by rememberInfiniteTransition(label = "flow").animateFloat(
        0f, 24f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "dash",
    )

    BoxWithConstraints(Modifier.fillMaxWidth().height(320.dp)) {
        val w = maxWidth
        val cx = w / 2
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            fun flow(from: Offset, to: Offset, color: Color, active: Boolean) {
                drawLine(
                    if (active) color else Color(0xFF26334D), from, to, strokeWidth = 3.dp.toPx(),
                    pathEffect = if (active) PathEffect.dashPathEffect(floatArrayOf(10f, 14f), -phase * 2) else
                        PathEffect.dashPathEffect(floatArrayOf(4f, 14f)),
                )
            }
            val r0 = 34.dp.toPx()
            flow(Offset(c.x, 70.dp.toPx()), Offset(c.x, c.y - r0), C.solar, pv > 5)
            if (discharge > charge) flow(Offset(70.dp.toPx(), c.y), Offset(c.x - r0, c.y), C.battery, discharge > 5)
            else flow(Offset(c.x - r0, c.y), Offset(70.dp.toPx(), c.y), C.battery, charge > 5)
            flow(Offset(c.x + r0, c.y), Offset(size.width - 70.dp.toPx(), c.y), C.load, load > 5)
            flow(Offset(c.x, size.height - 70.dp.toPx()), Offset(c.x, c.y + r0), C.grid, grid > 5)
            drawCircle(C.card, r0, c)
            drawCircle(C.edge, r0, c, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }
        Icon(Icons.inverter, null, tint = C.muted, modifier = Modifier.offset(cx - 13.dp, 147.dp).size(26.dp))

        Node(Icons.sun, C.solar, Color(0xFF2B2110), Modifier.offset(cx - 26.dp, 8.dp))
        Text(
            watts(pv), color = C.solar, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.offset(cx + 36.dp, 12.dp),
        )
        Text("Solar" + (r?.pvV?.let { " · %.0f V".format(it) } ?: ""), color = C.muted, fontSize = 12.sp, modifier = Modifier.offset(cx + 36.dp, 42.dp))

        SideNode(
            Icons.battery, C.battery, Color(0xFF0F2A28), Modifier.offset(0.dp, 104.dp),
            r?.soc?.let { "%.0f%%".format(it) } ?: "–",
            when {
                charge > 5 -> "+${watts(charge)} charging"
                discharge > 5 -> "−${watts(discharge)} using"
                else -> "Idle"
            },
        )
        SideNode(Icons.home, C.load, Color(0xFF1E1A33), Modifier.offset(w - 96.dp, 104.dp), watts(load), "Home use")

        Node(Icons.pylon, C.grid, Color(0xFF121A2A), Modifier.offset(cx - 26.dp, 244.dp))
        Text(
            "Grid ${watts(grid)} (est.)" + if (r?.gridConnected == false) " · relay off" else "",
            color = C.muted, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.offset(0.dp, 300.dp).width(w),
        )
    }
}

@Composable
private fun Node(icon: ImageVector, tint: Color, bg: Color, modifier: Modifier) {
    Box(modifier.size(52.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun SideNode(icon: ImageVector, tint: Color, bg: Color, modifier: Modifier, value: String, sub: String) {
    Column(modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Node(icon, tint, bg, Modifier)
        Text(value, color = C.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Text(sub, color = tint, fontSize = 11.sp, textAlign = TextAlign.Center)
    }
}

private fun ageText(sec: Long): String = when {
    sec < 60 -> "$sec s ago"
    sec < 3600 -> "${sec / 60} min ago"
    else -> "${sec / 3600} h ago"
}

/** Current time, updated every second, for the "x s ago" badge. */
@Composable
private fun tickingNow(): androidx.compose.runtime.State<Long> {
    val state = androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            state.longValue = System.currentTimeMillis()
            delay(1000)
        }
    }
    return state
}

