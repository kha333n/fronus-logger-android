package com.kha333n.fronus.ui

import android.Manifest
import android.app.Application
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.data.Alert
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
}

@Composable
fun AlertsScreen(vm: AlertsViewModel = viewModel()) {
    LaunchedEffect(Unit) { vm.run() }
    val s by vm.state.collectAsStateWithLifecycle()
    val notify by vm.c.prefs.notify.collectAsStateWithLifecycle(true)
    val showInfo by vm.c.prefs.showInfo.collectAsStateWithLifecycle(false)
    val scope = rememberCoroutineScope()
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scope.launch { vm.c.prefs.setNotify(granted) }
    }
    LaunchedEffect(notify) {
        if (notify && Build.VERSION.SDK_INT >= 33) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val visible = s.alerts.filter { showInfo || it.severity != "info" }
    val active = visible.filter { it.active }
    val past = visible.filter { !it.active }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle("Alerts", Modifier.weight(1f))
                Text("Notify", color = C.muted, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp))
                Switch(notify, { on -> scope.launch { vm.c.prefs.setNotify(on) } }, colors = switchColors())
            }
        }
        item { ErrorLine(s.error) }
        item { Text("Active now", color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        if (active.isEmpty()) item {
            Card { Text(if (s.loaded) "All clear" else "Loading…", color = C.good, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }
        items(active, key = { "a${it.id}" }) { a ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.warnBg)
                    .border(1.dp, C.warnEdge, RoundedCornerShape(16.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(a.title, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Since ${whenText(a.startedAt)}", color = Color(0xFFD9C29A), fontSize = 12.sp)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("History", color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("Show info", color = C.muted, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp))
                Switch(showInfo, { on -> scope.launch { vm.c.prefs.setShowInfo(on) } }, colors = switchColors())
            }
        }
        items(past, key = { "p${it.id}" }) { a ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.card).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(dotColor(a)))
                Column(Modifier.weight(1f)) {
                    Text(a.title, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(whenText(a.startedAt), color = C.muted, fontSize = 12.sp)
                }
                Text(duration((a.endedAt ?: a.startedAt) - a.startedAt), color = C.faint, fontSize = 12.sp)
            }
        }
        item { Box(Modifier.height(16.dp)) }
    }
}

@Composable
private fun switchColors() = SwitchDefaults.colors(checkedTrackColor = C.solar, checkedThumbColor = Color(0xFF1A1204))

private fun dotColor(a: Alert) = when {
    a.severity == "fault" -> C.fault
    a.code == "line_fail" -> Color(0xFF60A5FA)
    a.code == "logger_offline" -> C.muted
    else -> C.solar
}

private val zone = ZoneId.of("Asia/Karachi")

private fun whenText(ts: Long): String {
    val t = Instant.ofEpochSecond(ts).atZone(zone)
    val today = LocalDate.now(zone)
    val time = t.format(DateTimeFormatter.ofPattern("HH:mm"))
    return when (t.toLocalDate()) {
        today -> "Today, $time"
        today.minusDays(1) -> "Yesterday, $time"
        else -> t.format(DateTimeFormatter.ofPattern("d MMM, HH:mm"))
    }
}

private fun duration(sec: Long): String = when {
    sec < 60 -> "<1 min"
    sec < 3600 -> "${sec / 60} min"
    else -> "${sec / 3600} h ${(sec % 3600) / 60} min"
}
