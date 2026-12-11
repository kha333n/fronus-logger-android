package com.kha333n.fronus.ui

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.data.Stats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val ZONE: ZoneId = ZoneId.of("Asia/Karachi")

data class ChartsState(
    val range: String = "Day",
    val date: LocalDate = LocalDate.now(ZONE),
    val stats: Stats? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

class ChartsViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as FronusApp).container
    val state = MutableStateFlow(ChartsState())

    /** True when the shown day/month/year contains today, so it is still filling in. */
    fun showsNow(): Boolean {
        val s = state.value
        val today = LocalDate.now(ZONE)
        return when (s.range) {
            "Day" -> s.date == today
            "Month" -> s.date.withDayOfMonth(1) == today.withDayOfMonth(1)
            "Year" -> s.date.year == today.year
            else -> true
        }
    }

    fun load(quiet: Boolean = false) = viewModelScope.launch {
        val s = state.value
        if (!quiet) state.update { it.copy(loading = true, error = null) }
        runCatching { c.api.stats(c.deviceName(), s.range.lowercase(), s.date.toString()) }
            .onSuccess { st -> state.update { it.copy(stats = st, loading = false) } }
            .onFailure { e -> state.update { it.copy(loading = false, error = e.message) } }
    }

    fun setRange(r: String) {
        state.update { it.copy(range = r, stats = null) }
        load()
    }

    fun step(dir: Long) {
        state.update {
            val d = when (it.range) {
                "Day" -> it.date.plusDays(dir)
                "Month" -> it.date.plusMonths(dir)
                "Year" -> it.date.plusYears(dir)
                else -> it.date
            }
            it.copy(date = minOf(d, LocalDate.now(ZONE)), stats = null)
        }
        load()
    }
}

private fun JsonObject.num(key: String): Double? = this[key]?.jsonPrimitive?.doubleOrNull
private fun JsonObject.t(): Long = this["t"]?.jsonPrimitive?.longOrNull ?: 0

@Composable
fun ChartsScreen(vm: ChartsViewModel = viewModel()) {
    LaunchedEffect(Unit) {
        vm.load()
        while (true) {
            kotlinx.coroutines.delay(60_000)
            if (vm.showsNow()) vm.load(quiet = true)
        }
    }
    val s by vm.state.collectAsStateWithLifecycle()
    val today = LocalDate.now(ZONE)
    val title = when (s.range) {
        "Day" -> if (s.date == today) "Today, ${s.date.format(DateTimeFormatter.ofPattern("d MMM"))}" else s.date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy"))
        "Month" -> s.date.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        "Year" -> s.date.year.toString()
        else -> "All time"
    }
    val atEnd = s.range == "Total" || when (s.range) {
        "Day" -> s.date >= today
        "Month" -> s.date.withDayOfMonth(1) >= today.withDayOfMonth(1)
        else -> s.date.year >= today.year
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Charts", Modifier.padding(top = 20.dp))
        Segmented(listOf("Day", "Month", "Year", "Total"), s.range, vm::setRange, Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.step(-1) }, enabled = s.range != "Total") {
                Icon(Icons.left, "Previous", tint = if (s.range != "Total") C.text else C.edge)
            }
            Text(title, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            IconButton(onClick = { vm.step(1) }, enabled = !atEnd) {
                Icon(Icons.right, "Next", tint = if (!atEnd) C.text else C.edge)
            }
        }
        ErrorLine(s.error)

        Card {
            val series = s.stats?.series.orEmpty()
            if (s.range == "Day") DayChart(series) else BarChart(series, s.range)
            if (series.isEmpty()) Text(if (s.loading) "Loading…" else "No data for this period", color = C.muted, fontSize = 13.sp)
        }

        val t = s.stats?.totals
        if ((t?.loadUnknownHours ?: 0.0) >= 0.1) {
            Text(
                "Load not measured for %.1f h: the inverter reads 0 W while it passes grid power straight through. Those hours are left out of home use.".format(t!!.loadUnknownHours),
                color = C.muted, fontSize = 12.sp, lineHeight = 17.sp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Solar", kwh(t?.pvKwh), C.solar, Modifier.weight(1f))
            StatCard("Home use", kwh(t?.loadKwh), C.load, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Self-powered", t?.selfPoweredPct?.let { "%.0f%%".format(it) } ?: "–", C.text, Modifier.weight(1f))
            StatCard("Saved", money(t?.savings, t?.currency ?: "PKR"), C.good, Modifier.weight(1f), bg = C.goodBg, labelColor = Color(0xFFA7DCC4))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("From grid (est.)", kwh(t?.gridKwh), C.text, Modifier.weight(1f))
            StatCard("Battery in / out", "${kwh(t?.battChargeKwh)} / ${kwh(t?.battDischargeKwh)}", C.battery, Modifier.weight(1f))
        }
        Box(Modifier.height(12.dp))
    }
}

@Composable
private fun Legend(color: Color, label: String, dashed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.width(12.dp).height(if (dashed) 2.dp else 3.dp).background(color))
        Text(label, color = C.muted, fontSize = 12.sp)
    }
}

/** Day: solar (filled) and load curves in watts, battery % dashed on its own 0–100 scale. */
@Composable
private fun DayChart(series: List<JsonObject>) {
    var picked by remember(series) { mutableStateOf<Int?>(null) }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Legend(C.solar, "Solar W")
        Legend(C.load, "Load W")
        Legend(C.battery, "Battery %", dashed = true)
    }
    if (series.isEmpty()) return
    val maxW = maxOf(500.0, series.maxOf { maxOf(it.num("pv_w") ?: 0.0, it.num("load_w") ?: 0.0) }) * 1.1
    val dayStart = series.first().t().let { Instant.ofEpochSecond(it).atZone(ZONE).toLocalDate().atStartOfDay(ZONE).toEpochSecond() }

    Canvas(
        Modifier.fillMaxWidth().height(210.dp)
            .pointerInput(series) {
                fun pick(x: Float) {
                    val sec = dayStart + (x / size.width * 86_400).toLong()
                    picked = series.indices.minByOrNull { kotlin.math.abs(series[it].t() - sec) }
                }
                detectTapGestures { pick(it.x) }
            }
            .pointerInput(series) {
                detectDragGestures { change, _ ->
                    val sec = dayStart + (change.position.x / size.width * 86_400).toLong()
                    picked = series.indices.minByOrNull { kotlin.math.abs(series[it].t() - sec) }
                }
            },
    ) {
        val h = size.height
        fun x(t: Long) = ((t - dayStart).toFloat() / 86_400f) * size.width
        fun yW(v: Double) = h - (v / maxW).toFloat() * h
        fun yPct(v: Double) = h - (v / 100.0).toFloat() * h
        listOf(0.25f, 0.5f, 0.75f).forEach { drawLine(C.line, Offset(0f, h * it), Offset(size.width, h * it), 1f) }
        drawLine(C.edge, Offset(0f, h), Offset(size.width, h), 1f)

        // A missing value, or more than 10 minutes without data, breaks the line: a gap means "no data".
        fun curve(key: String, y: (Double) -> Float): Path = Path().apply {
            var lastT: Long? = null
            series.forEach { p ->
                val v = p.num(key)
                if (v == null) { lastT = null; return@forEach }
                val t = p.t()
                if (lastT == null || t - lastT!! > 600) moveTo(x(t), y(v)) else lineTo(x(t), y(v))
                lastT = t
            }
        }
        val pv = curve("pv_w", ::yW)
        val fill = Path().apply {
            var runStart: Float? = null
            var lastT: Long? = null
            var lastX = 0f
            series.forEach { p ->
                val v = p.num("pv_w")
                val t = p.t()
                val gap = v == null || (lastT != null && t - lastT!! > 600)
                if (gap && runStart != null) { lineTo(lastX, h); lineTo(runStart!!, h); close(); runStart = null }
                if (v == null) { lastT = null; return@forEach }
                if (runStart == null) { moveTo(x(t), h); lineTo(x(t), yW(v)); runStart = x(t) } else lineTo(x(t), yW(v))
                lastX = x(t); lastT = t
            }
            if (runStart != null) { lineTo(lastX, h); lineTo(runStart!!, h); close() }
        }
        drawPath(fill, C.solar.copy(alpha = 0.18f))
        drawPath(pv, C.solar, style = Stroke(2.5.dp.toPx()))
        drawPath(curve("load_w", ::yW), C.load, style = Stroke(2.dp.toPx()))
        drawPath(curve("soc", ::yPct), C.battery, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))

        picked?.let { i ->
            val px = x(series[i].t())
            drawLine(C.text.copy(alpha = 0.35f), Offset(px, 0f), Offset(px, h), 1.dp.toPx())
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("00:00", "06:00", "12:00", "18:00", "24:00").forEach { Text(it, color = C.faint, fontSize = 11.sp) }
    }
    picked?.let { i ->
        val p = series[i]
        val time = Instant.ofEpochSecond(p.t()).atZone(ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))
        Text(
            "$time · Solar ${watts(p.num("pv_w"))} · Load ${watts(p.num("load_w"))} · Battery ${p.num("soc")?.let { "%.0f%%".format(it) } ?: "–"}",
            color = Color(0xFFBAC6DC), fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.bg).padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

/** Month / year / total: solar kWh bars with estimated grid kWh stacked on top. */
@Composable
private fun BarChart(series: List<JsonObject>, range: String) {
    var picked by remember(series) { mutableStateOf<Int?>(null) }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(C.solar)); Text("Solar kWh", color = C.muted, fontSize = 12.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(C.gridBar)); Text("Grid kWh (est.)", color = C.muted, fontSize = 12.sp)
        }
    }
    if (series.isEmpty()) return
    val max = maxOf(1.0, series.maxOf { (it.num("pv_kwh") ?: 0.0) + (it.num("grid_kwh") ?: 0.0) })
    Canvas(
        Modifier.fillMaxWidth().height(210.dp).pointerInput(series) {
            detectTapGestures { picked = (it.x / size.width * series.size).toInt().coerceIn(series.indices) }
        },
    ) {
        val n = series.size
        val slot = size.width / n
        val bw = (slot * 0.7f).coerceAtMost(28.dp.toPx())
        drawLine(C.edge, Offset(0f, size.height), Offset(size.width, size.height), 1f)
        series.forEachIndexed { i, p ->
            val solarH = ((p.num("pv_kwh") ?: 0.0) / max).toFloat() * (size.height - 4)
            val gridH = ((p.num("grid_kwh") ?: 0.0) / max).toFloat() * (size.height - 4)
            val left = i * slot + (slot - bw) / 2
            val alpha = if (picked == null || picked == i) 1f else 0.45f
            drawRoundRect(C.solar.copy(alpha = alpha), Offset(left, size.height - solarH), Size(bw, solarH), CornerRadius(4f, 4f))
            if (gridH > 0) drawRoundRect(C.gridBar.copy(alpha = alpha), Offset(left, size.height - solarH - gridH - 2), Size(bw, gridH), CornerRadius(4f, 4f))
        }
    }
    val fmt = when (range) {
        "Month" -> DateTimeFormatter.ofPattern("d MMM")
        "Year" -> DateTimeFormatter.ofPattern("MMM")
        else -> DateTimeFormatter.ofPattern("yyyy")
    }
    fun label(p: JsonObject) = Instant.ofEpochSecond(p.t()).atZone(ZONE).format(fmt)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label(series.first()), color = C.faint, fontSize = 11.sp)
        if (series.size > 1) Text(label(series.last()), color = C.faint, fontSize = 11.sp)
    }
    picked?.let { i ->
        val p = series[i]
        Text(
            "${label(p)} · Solar ${kwh(p.num("pv_kwh"))} · Used ${kwh(p.num("load_kwh"))} · Grid ${kwh(p.num("grid_kwh"))}",
            color = Color(0xFFBAC6DC), fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.bg).padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}
