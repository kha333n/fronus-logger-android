package com.kha333n.fronus.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.data.Alert
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class AlertsState(val alerts: List<Alert> = emptyList(), val loaded: Boolean = false, val error: String? = null)

class AlertsViewModel(app: Application) : AndroidViewModel(app) {
    val c = (app as FronusApp).container
    val state = MutableStateFlow(AlertsState())

    suspend fun run() {
        while (true) {
            runCatching { c.api.alerts(c.deviceName(), limit = 100) }
                .onSuccess { a -> state.update { it.copy(alerts = a, loaded = true, error = null) } }
                .onFailure { e -> state.update { it.copy(error = e.message, loaded = true) } }
            delay(30_000)
        }
    }

    /** Notify on/off; the server's push token follows it. */
    suspend fun setNotify(on: Boolean) {
        c.prefs.setNotify(on)
        c.push.sync()
    }
}

/** One line of the history: an alert starting, or ending. */
private data class Event(val key: String, val ts: Long, val title: String, val text: String?, val color: Color, val alert: Boolean)

private fun events(alerts: List<Alert>): List<Event> = alerts.flatMap { a ->
    val start = Event("s" + a.key, a.startedAt, a.title, a.detailText ?: if (a.active) "Still active" else null, startColor(a), a.isAlert)
    val end = a.endedAt?.let { t -> Event("e" + a.key, t, endTitle(a), "After ${durationText(t - a.startedAt)}", endColor(a), a.isAlert) }
    listOfNotNull(start, end)
}.sortedByDescending { it.ts }

private fun startColor(a: Alert): Color = when {
    a.isAlert -> C.alert
    a.code == "line_fail" -> C.grid   // grid lost on its own is information, not an alert
    "full" in a.code || "pv" in a.code || "solar" in a.code -> C.sun
    "batt" in a.code -> C.battery
    "setting" in a.code -> C.house
    else -> C.info
}

private fun endColor(a: Alert): Color = when {
    a.code == "line_fail" || "grid" in a.code -> C.grid
    "batt" in a.code -> C.battery
    else -> C.info
}

private fun endTitle(a: Alert): String = when (a.code) {
    "line_fail" -> "Grid back"
    "logger_offline" -> "Logger back online"
    "grid_lost_low_battery" -> "Battery alert cleared"
    else -> "${a.title} ended"
}

private fun iconFor(a: Alert): ImageVector = when {
    "grid" in a.code || a.code == "line_fail" -> Icons.pylon
    "batt" in a.code -> Icons.batteryLow
    "logger" in a.code -> Icons.wifi
    else -> Icons.bell
}

@Composable
fun AlertsScreen(vm: AlertsViewModel = viewModel()) {
    LaunchedEffect(Unit) { vm.run() }
    val s by vm.state.collectAsStateWithLifecycle()
    val notify by vm.c.prefs.notify.collectAsStateWithLifecycle(true)
    var filter by rememberSaveable { mutableStateOf("all") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scope.launch { vm.setNotify(granted) }
    }
    LaunchedEffect(notify) {
        if (notify && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun shown(isAlert: Boolean) = when (filter) {
        "alerts" -> isAlert
        "info" -> !isAlert
        else -> true
    }
    // Only real alerts get the card on top; a grid outage on its own stays a quiet line in the list.
    val active = s.alerts.filter { it.active && it.isAlert && shown(true) }
    val days = events(s.alerts).filter { shown(it.alert) }.groupBy { dateOf(it.ts) }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Header("Alerts") {
                Row(
                    Modifier.height(44.dp).clip(RoundedCornerShape(22.dp))
                        .toggleable(notify, role = Role.Switch) { on -> scope.launch { vm.setNotify(on) } }
                        .padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Notify", fontSize = 13.sp, color = C.muted)
                    Toggle(notify, onChange = null)
                }
            }
        }
        item {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "All", "alerts" to "Alerts", "info" to "Info").forEach { (k, label) ->
                    Chip(label, on = filter == k, onClick = { filter = k })
                }
            }
        }
        if (s.error != null) item { ErrorLine(s.error, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) }

        items(active, key = { "active" + it.key }) { a -> ActiveCard(a) }

        if (days.isEmpty()) item {
            Text(
                when {
                    !s.loaded -> "Loading…"
                    filter == "alerts" -> "No alerts so far"
                    else -> "Nothing logged yet"
                },
                fontSize = 14.sp, color = C.muted, modifier = Modifier.padding(start = 20.dp, top = 20.dp),
            )
        }
        days.forEach { (day, list) ->
            item(key = "day$day") { DayHeading(day) }
            items(list, key = { it.key }) { e -> TimelineRow(e) }
        }
        item { BottomClearance() }
    }
}

@Composable
private fun ActiveCard(a: Alert) {
    val tint = if (a.isAlert) C.alert else C.muted
    val shape = CardShape
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).fillMaxWidth().clip(shape)
            .background(if (a.isAlert) C.alert.copy(alpha = 0.1f) else C.card)
            .border(1.dp, if (a.isAlert) C.alert.copy(alpha = 0.35f) else C.hairline, shape).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) { Icon(iconFor(a), null, tint = tint, modifier = Modifier.size(20.dp)) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BlinkDot(tint, blink = true)
                Text("Active · since ${hhmm(a.startedAt)}", fontSize = 12.sp, color = tint, style = Num)
            }
            Text(a.title, fontSize = 17.sp, fontWeight = FontWeight.W500, modifier = Modifier.padding(top = 4.dp))
            Text(
                a.detailText ?: "For ${durationText(System.currentTimeMillis() / 1000 - a.startedAt)} so far",
                fontSize = 13.sp, lineHeight = 19.sp, color = C.soft, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun DayHeading(day: LocalDate) {
    Text(
        dayName(day), fontSize = 13.sp, fontWeight = FontWeight.W500, color = C.muted,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
    )
}

/** time | rail with a coloured dot | title and detail. */
@Composable
private fun TimelineRow(e: Event) {
    Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(IntrinsicSize.Min)) {
        Text(hhmm(e.ts), fontSize = 12.sp, color = C.muted, style = Num, modifier = Modifier.width(44.dp).padding(top = 6.dp))
        Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.width(1.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.08f)))
            Box(
                Modifier.padding(top = 4.dp).size(18.dp).clip(CircleShape).background(C.bg),
                contentAlignment = Alignment.Center,
            ) { ColorDot(e.color, 10.dp) }
        }
        Column(Modifier.weight(1f).padding(start = 4.dp, top = 3.dp, bottom = 18.dp)) {
            Text(e.title, fontSize = 14.sp, fontWeight = FontWeight.W500)
            e.text?.let { Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = C.muted, modifier = Modifier.padding(top = 2.dp)) }
        }
    }
}
