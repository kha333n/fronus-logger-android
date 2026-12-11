package com.kha333n.fronus.ui

import android.app.Application
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.data.SettingsResponse
import com.kha333n.fronus.data.Stats
import com.kha333n.fronus.data.Totals
import com.kha333n.fronus.data.canonical
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private val RANGES = listOf("day" to "Day", "month" to "Month", "year" to "Year", "total" to "Total")

/** Five-minute points are placed at the middle of their slot; more than 10 minutes apart breaks a line. */
private const val SLOT_MID = 150L
private const val GAP_SEC = 600L

data class ChartsState(
    val range: String = "day",
    val date: LocalDate = LocalDate.now(ZONE),
    val stats: Stats? = null,
    val settings: SettingsResponse? = null,   // relay and alert levels for the battery strip
    val loading: Boolean = false,
    val error: String? = null,
    val shownAt: Int = 0,                     // bumps when a new period is shown (charts grow in again)
)

class ChartsViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as FronusApp).container
    val state = MutableStateFlow(ChartsState())

    /** True when the shown day/month/year contains today, so it is still filling in. */
    fun showsNow(): Boolean {
        val s = state.value
        val today = LocalDate.now(ZONE)
        return when (s.range) {
            "day" -> s.date == today
            "month" -> s.date.withDayOfMonth(1) == today.withDayOfMonth(1)
            "year" -> s.date.year == today.year
            else -> true
        }
    }

    fun load(quiet: Boolean = false) = viewModelScope.launch {
        val s = state.value
        if (!quiet) state.update { it.copy(loading = true, error = null) }
        runCatching { c.api.stats(c.deviceName(), s.range, s.date.toString()) }
            .onSuccess { st ->
                state.update {
                    if (it.range != s.range || it.date != s.date) it   // the user moved on meanwhile
                    else it.copy(stats = st, loading = false, error = null, shownAt = if (quiet) it.shownAt else it.shownAt + 1)
                }
            }
            .onFailure { e -> state.update { it.copy(loading = false, error = e.message) } }
        if (state.value.settings == null || !quiet) {
            runCatching { c.api.settings(c.deviceName()) }.onSuccess { r -> state.update { it.copy(settings = r) } }
        }
    }

    fun setRange(r: String) {
        if (r == state.value.range) return
        state.update { it.copy(range = r, stats = null) }
        load()
    }

    fun step(dir: Long) {
        state.update {
            val d = when (it.range) {
                "day" -> it.date.plusDays(dir)
                "month" -> it.date.plusMonths(dir)
                "year" -> it.date.plusYears(dir)
                else -> it.date
            }
            it.copy(date = minOf(d, LocalDate.now(ZONE)), stats = null)
        }
        load()
    }
}

private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
private fun JsonObject.t(): Long = num("t")?.toLong() ?: 0

/** Where the house's power came from at one time (W for day points, kWh for buckets). */
private class Split(val t: Long, val sun: Double?, val batt: Double?, val grid: Double?, val pv: Double?, val soc: Double?) {
    val house: Double? get() = if (sun == null || batt == null || grid == null) null else sun + batt + grid
}

/**
 * The server's split (house_sun/house_batt/house_grid). Older servers do not send it: then
 * sun covers what it can, grid import covers the rest it can, and the battery the remainder.
 */
private fun split(p: JsonObject, unit: String): Split {
    val sun = p.num("house_sun_$unit")
    val batt = p.num("house_batt_$unit")
    val grid = p.num("house_grid_$unit")
    val pv = p.num("pv_$unit")
    if (sun != null && batt != null && grid != null) return Split(p.t(), sun, batt, grid, pv, p.num("soc"))
    val load = p.num("load_$unit") ?: return Split(p.t(), null, null, null, pv, p.num("soc"))
    val s = minOf(load, maxOf(0.0, pv ?: 0.0))
    val g = minOf(load - s, maxOf(0.0, p.num("grid_$unit") ?: 0.0))
    return Split(p.t(), s, load - s - g, g, pv, p.num("soc"))
}

@Composable
fun ChartsScreen(vm: ChartsViewModel = viewModel()) {
    LaunchedEffect(Unit) {
        vm.load()
        while (true) {
            delay(60_000)
            if (vm.showsNow()) vm.load(quiet = true)
        }
    }
    val s by vm.state.collectAsStateWithLifecycle()
    val today = LocalDate.now(ZONE)
    val title = when (s.range) {
        "day" -> if (s.date == today) "Today, ${shortDate(s.date)}" else dayName(s.date)
        "month" -> s.date.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))
        "year" -> s.date.year.toString()
        else -> "All time"
    }
    val atEnd = when (s.range) {
        "day" -> s.date >= today
        "month" -> s.date.withDayOfMonth(1) >= today.withDayOfMonth(1)
        "year" -> s.date.year >= today.year
        else -> true
    }
    val unitName = when (s.range) { "day" -> "day"; "month" -> "month"; else -> "year" }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header("Charts")
        Segmented(RANGES, s.range, vm::setRange, Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp))

        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val canBack = s.range != "total"
            IconButton(onClick = { vm.step(-1) }, enabled = canBack, modifier = Modifier.size(44.dp)) {
                Icon(Icons.left, "Previous $unitName", tint = if (canBack) C.text else C.disabled, modifier = Modifier.size(20.dp))
            }
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.W500, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            IconButton(onClick = { vm.step(1) }, enabled = !atEnd, modifier = Modifier.size(44.dp)) {
                Icon(Icons.right, "Next $unitName", tint = if (!atEnd) C.text else C.disabled, modifier = Modifier.size(20.dp))
            }
        }

        val stats = s.stats
        Text(
            finding(s.range, s.date, stats, s.loading),
            fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.W500, letterSpacing = (-0.02).em,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp),
        )
        if (s.error != null) ErrorLine(s.error, Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp))

        Panel(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
            val series = stats?.series.orEmpty()
            Legend(withSolarLine = s.range == "day")
            if (s.range == "day") DayCharts(series, s.date, s.settings, s.shownAt, s.loading)
            else BarChart(series, s.range, s.date, s.shownAt, s.loading)
        }

        stats?.totals?.let { BalanceCard(it, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) }
        BottomClearance()
    }
}

/** One line computed from the data, e.g. "65% of the house ran on sun and battery today". */
private fun finding(range: String, date: LocalDate, stats: Stats?, loading: Boolean): String {
    val today = LocalDate.now(ZONE)
    val period = when (range) {
        "day" -> when (date) {
            today -> "today"
            today.minusDays(1) -> "yesterday"
            else -> "on ${shortDate(date)}"
        }
        "month" -> if (date.withDayOfMonth(1) == today.withDayOfMonth(1)) "this month"
        else "in " + date.format(DateTimeFormatter.ofPattern(if (date.year == today.year) "MMMM" else "MMMM yyyy", Locale.US))
        "year" -> if (date.year == today.year) "this year" else "in ${date.year}"
        else -> "since logging began"
    }
    if (stats == null) return if (loading) "Loading…" else "No readings $period"
    val t = stats.totals
    val pct = t.selfPowered
    return when {
        t.loadKwh <= 0 || pct == null -> "No readings $period"
        pct >= 99.5 -> "Sun and battery ran the whole house $period"
        pct <= 0.5 -> "The grid ran the whole house $period"
        else -> "${pct.roundToInt()}% of the house ran on sun and battery $period"
    }
}

@Composable
private fun Legend(withSolarLine: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(C.sun to "Sun", C.battery to "Battery", C.grid to "Grid").forEach { (c, label) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ColorDot(c, 10.dp, RoundedCornerShape(3.dp))
                Text(label, fontSize = 12.sp, color = C.muted)
            }
        }
        if (withSolarLine) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.width(14.dp).height(2.dp).background(C.sun))
            Text("Solar made", fontSize = 12.sp, color = C.muted)
        }
    }
}

/** Chart grows in when a new period is shown (not on the quiet one-minute refresh). */
@Composable
private fun rememberGrow(key: Int): Animatable<Float, *> {
    val reduced = rememberReducedMotion()
    val grow = remember { Animatable(1f) }
    LaunchedEffect(key) {
        if (reduced || key == 0) return@LaunchedEffect
        grow.snapTo(0f)
        grow.animateTo(1f, tween(700, easing = CubicBezierEasing(0.2f, 0.7f, 0.2f, 1f)))
    }
    return grow
}

private fun axisStyle(color: Color = C.muted) = TextStyle(color = color, fontSize = 11.sp, fontFamily = Geist, fontFeatureSettings = "tnum")

/** 0.5, 1, 2, 2.5, 5 × 10ⁿ at or above [v]. */
private fun niceCeil(v: Double): Double {
    if (v <= 0) return 1.0
    val mag = 10.0.pow(floor(log10(v)))
    return listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it >= v - 1e-9 }
}


/** Day: house power by source (stacked areas), solar made as a line, and the battery % strip under it. */
@Composable
private fun DayCharts(series: List<JsonObject>, date: LocalDate, settings: SettingsResponse?, shownAt: Int, loading: Boolean) {
    val points = remember(series) { series.map { split(it, "w") }.sortedBy { it.t } }
    var picked by remember(series) { mutableStateOf<Int?>(null) }
    val grow = rememberGrow(shownAt)
    val tm = rememberTextMeasurer()
    val dayStart = date.atStartOfDay(ZONE).toEpochSecond()
    val maxW = points.maxOfOrNull { maxOf(it.house ?: 0.0, it.pv ?: 0.0) } ?: 0.0
    val topW = niceCeil(maxOf(maxW, 400.0) / 1000) * 1000

    fun pickAt(x: Float, width: Float, left: Float, right: Float) {
        if (points.isEmpty()) return
        val sec = dayStart + ((x - left) / (right - left) * 86_400).toLong() - SLOT_MID
        val i = points.indices.minBy { abs(points[it].t - sec) }
        picked = if (abs(points[i].t - sec) <= GAP_SEC) i else null
    }

    Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(196.dp)
                .semantics { contentDescription = "Home power by source through the day, with solar production above it. Tap or drag to read a time." }
                .pointerInput(points) {
                    detectTapGestures { pickAt(it.x, size.width.toFloat(), 30.dp.toPx(), size.width - 4.dp.toPx()) }
                }
                .pointerInput(points) {
                    detectHorizontalDragGestures { change, _ ->
                        pickAt(change.position.x, size.width.toFloat(), 30.dp.toPx(), size.width - 4.dp.toPx())
                    }
                },
        ) {
            val left = 30.dp.toPx()
            val right = size.width - 4.dp.toPx()
            val top = 10.dp.toPx()
            val base = 170.dp.toPx()
            val g = grow.value
            fun x(t: Long) = left + ((t + SLOT_MID - dayStart).toFloat() / 86_400f) * (right - left)
            fun y(w: Double) = base - (w / topW).toFloat().coerceIn(0f, 1.05f) * (base - top) * g

            drawLine(C.hairline, Offset(left, top), Offset(right, top), 1f)
            drawLine(C.hairline, Offset(left, (top + base) / 2), Offset(right, (top + base) / 2), 1f)
            drawLine(Color.White.copy(alpha = 0.14f), Offset(left, base), Offset(right, base), 1f)
            drawText(tm, "${plainNumber(topW / 1000)} kW", Offset(0f, top - 7.dp.toPx()), axisStyle())
            drawText(tm, plainNumber(topW / 2000), Offset(0f, (top + base) / 2 - 7.dp.toPx()), axisStyle())
            listOf("00", "06", "12", "18", "24").forEachIndexed { i, label ->
                val layout = tm.measure(label, axisStyle())
                val cx = left + (right - left) * i / 4f
                val lx = when (i) { 0 -> cx; 4 -> cx - layout.size.width; else -> cx - layout.size.width / 2f }
                drawText(layout, topLeft = Offset(lx, base + 6.dp.toPx()))
            }

            // Runs of points without a gap; areas and the solar line break between runs.
            runs(points) { it.house != null }.forEach { run ->
                val xs = run.map { x(it.t) }
                val s1 = run.map { it.sun!! }
                val s2 = run.mapIndexed { i, p -> s1[i] + p.batt!! }
                val s3 = run.mapIndexed { i, p -> s2[i] + p.grid!! }
                val excess = run.mapIndexed { i, p -> maxOf(p.pv ?: 0.0, s1[i]) }
                band(xs, s1, excess, ::y, C.sun.copy(alpha = 0.14f))
                band(xs, null, s1, ::y, C.sun)
                band(xs, s1, s2, ::y, C.battery)
                band(xs, s2, s3, ::y, C.grid)
            }
            runs(points) { it.pv != null }.forEach { run ->
                val line = Path()
                run.forEachIndexed { i, p -> if (i == 0) line.moveTo(x(p.t), y(p.pv!!)) else line.lineTo(x(p.t), y(p.pv!!)) }
                drawPath(line, C.sun, style = Stroke(1.6.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round))
            }

            picked?.let { i ->
                val p = points[i]
                val px = x(p.t)
                drawLine(
                    C.text.copy(alpha = 0.5f), Offset(px, top + 20.dp.toPx()), Offset(px, base), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())),
                )
                p.pv?.let { pv ->
                    drawCircle(C.card, 5.dp.toPx(), Offset(px, y(pv)))
                    drawCircle(C.sun, 3.5.dp.toPx(), Offset(px, y(pv)))
                }
            }
            if (points.isEmpty()) {
                val msg = tm.measure(if (loading) "Loading…" else "No data for this day", axisStyle())
                drawText(msg, topLeft = Offset((size.width - msg.size.width) / 2f, (top + base) / 2 - msg.size.height / 2f))
            }
        }
        picked?.let { i -> DayReadout(points[i], Modifier.padding(start = 36.dp, top = 12.dp)) }
    }

    // Battery strip on the same time axis.
    val alertSoc = settings?.gridLostAlertSoc ?: 30
    val relayOn = if (settings?.value("grid_mode")?.let { canonical(it) } == "auto")
        settings.value("grid_on_soc")?.let { canonical(it).toDoubleOrNull() } else null
    val socs = points.mapNotNull { p -> p.soc?.let { p.t to it } }
    val summary = picked?.let { i -> points[i].soc?.let { "at ${hhmm(points[i].t + SLOT_MID)}: ${pct(it)}" } } ?: run {
        if (socs.isEmpty()) "–"
        else {
            val lo = socs.minBy { it.second }
            val hi = socs.maxBy { it.second }
            val (a, b) = if (lo.first <= hi.first) lo to hi else hi to lo
            "${pct(a.second)} → ${pct(b.second)} → ${pct(socs.last().second)}"
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
        Text("Battery charge", fontSize = 12.sp, color = C.muted, modifier = Modifier.weight(1f))
        Text(summary, fontSize = 12.sp, color = C.muted, style = Num)
    }
    Canvas(
        Modifier.fillMaxWidth().height(64.dp).padding(top = 4.dp)
            .semantics { contentDescription = "Battery percent through the day: $summary" },
    ) {
        val left = 30.dp.toPx()
        val right = size.width - 4.dp.toPx()
        val top = 4.dp.toPx()
        val base = size.height - 4.dp.toPx()
        fun x(t: Long) = left + ((t + SLOT_MID - dayStart).toFloat() / 86_400f) * (right - left)
        fun y(v: Double) = base - (v / 100.0).toFloat().coerceIn(0f, 1f) * (base - top)
        drawLine(C.hairline, Offset(left, top), Offset(right, top), 1f)
        drawLine(Color.White.copy(alpha = 0.14f), Offset(left, base), Offset(right, base), 1f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
        drawLine(C.alert.copy(alpha = 0.6f), Offset(left, y(alertSoc.toDouble())), Offset(right, y(alertSoc.toDouble())), 1.dp.toPx(), pathEffect = dash)
        relayOn?.let { drawLine(C.grid.copy(alpha = 0.6f), Offset(left, y(it)), Offset(right, y(it)), 1.dp.toPx(), pathEffect = dash) }
        drawText(tm, "100", Offset(0f, top - 4.dp.toPx()), axisStyle())
        drawText(tm, "$alertSoc", Offset(0f, y(alertSoc.toDouble()) - 7.dp.toPx()), axisStyle(C.alert))
        runs(points) { it.soc != null }.forEach { run ->
            val line = Path()
            run.forEachIndexed { i, p -> if (i == 0) line.moveTo(x(p.t), y(p.soc!!)) else line.lineTo(x(p.t), y(p.soc!!)) }
            drawPath(line, C.battery, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round))
        }
        picked?.let { i ->
            val px = x(points[i].t)
            drawLine(C.text.copy(alpha = 0.5f), Offset(px, top), Offset(px, base), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
        }
    }
}

/** Splits points into runs: a missing value or more than 10 minutes without data starts a new run. */
private fun runs(points: List<Split>, has: (Split) -> Boolean): List<List<Split>> {
    val out = mutableListOf<MutableList<Split>>()
    var last: Split? = null
    points.forEach { p ->
        if (!has(p)) { last = null; return@forEach }
        val prev = last
        if (prev == null || p.t - prev.t > GAP_SEC) out.add(mutableListOf(p)) else out.last().add(p)
        last = p
    }
    return out
}

/** Area between two value lines (bottom null = the axis). A single point draws a thin sliver. */
private fun DrawScope.band(xs: List<Float>, bottom: List<Double>?, top: List<Double>, y: (Double) -> Float, color: Color) {
    if (xs.isEmpty()) return
    val half = if (xs.size == 1) 1.dp.toPx() else 0f
    val path = Path()
    xs.forEachIndexed { i, x -> if (i == 0) path.moveTo(x - half, y(top[i])) else path.lineTo(x, y(top[i])) }
    if (half > 0) path.lineTo(xs[0] + half, y(top[0]))
    for (i in xs.indices.reversed()) {
        val v = bottom?.get(i) ?: 0.0
        path.lineTo(if (half > 0 && i == 0) xs[0] + half else xs[i], y(v))
        if (half > 0 && i == 0) path.lineTo(xs[0] - half, y(v))
    }
    path.close()
    drawPath(path, color)
}

@Composable
private fun DayReadout(p: Split, modifier: Modifier) {
    val house = p.house
    val parts = listOf("sun" to p.sun, "battery" to p.batt, "grid" to p.grid).filter { (it.second ?: 0.0) > 5 }
    val houseLine = when {
        house == null -> "House –"
        parts.size == 1 -> "House ${kw(house)}, all from ${parts[0].first}"
        parts.isEmpty() -> "House ${kw(house)}"
        else -> "House ${kw(house)}: " + parts.joinToString(", ") { "${it.first} ${String.format(Locale.US, "%.2f", it.second!! / 1000)}" }
    }
    val spare = (p.pv ?: 0.0) - (p.sun ?: 0.0)
    Column(modifier.clip(RoundedCornerShape(6.dp)).background(C.card.copy(alpha = 0.85f)).padding(horizontal = 4.dp, vertical = 2.dp)) {
        Text("${hhmm(p.t + SLOT_MID)} · made ${kw(p.pv)}", fontSize = 11.sp, color = C.text, style = Num)
        Text(houseLine, fontSize = 11.sp, color = C.muted, style = Num)
        if (spare > 20) Text("${kw(spare)} into battery", fontSize = 11.sp, color = C.muted, style = Num)
    }
}

/** Month / year / total: house energy by source per day, month or year, as stacked bars. */
@Composable
private fun BarChart(series: List<JsonObject>, range: String, date: LocalDate, shownAt: Int, loading: Boolean) {
    val points = remember(series) { series.map { split(it, "kwh") }.sortedBy { it.t } }
    var picked by remember(series) { mutableStateOf<Int?>(null) }
    val grow = rememberGrow(shownAt)
    val tm = rememberTextMeasurer()

    // Slots: every day of the month, every month of the year, or one per year with data.
    val slots = when (range) {
        "month" -> date.lengthOfMonth()
        "year" -> 12
        else -> maxOf(points.size, 1)
    }
    fun slotOf(i: Int, p: Split): Int {
        val d = dateOf(p.t)
        return when (range) {
            "month" -> d.dayOfMonth - 1
            "year" -> d.monthValue - 1
            else -> i
        }.coerceIn(0, slots - 1)
    }
    val maxKwh = points.maxOfOrNull { it.house ?: 0.0 } ?: 0.0
    val topKwh = niceCeil(maxOf(maxKwh, 1.0))

    Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(196.dp)
                .semantics { contentDescription = "House energy by source per ${if (range == "month") "day" else if (range == "year") "month" else "year"}. Tap a bar to read it." }
                .pointerInput(points, slots) {
                    detectTapGestures { pos ->
                        val left = 30.dp.toPx()
                        val right = size.width - 4.dp.toPx()
                        val slot = floor((pos.x - left) / (right - left) * slots).toInt()
                        picked = points.indices.firstOrNull { slotOf(it, points[it]) == slot }
                    }
                },
        ) {
            val left = 30.dp.toPx()
            val right = size.width - 4.dp.toPx()
            val top = 10.dp.toPx()
            val base = 170.dp.toPx()
            val g = grow.value
            val slotW = (right - left) / slots
            val barW = minOf(slotW * 0.62f, 22.dp.toPx())
            fun h(v: Double) = (v / topKwh).toFloat().coerceIn(0f, 1.05f) * (base - top) * g

            drawLine(C.hairline, Offset(left, top), Offset(right, top), 1f)
            drawLine(C.hairline, Offset(left, (top + base) / 2), Offset(right, (top + base) / 2), 1f)
            drawLine(Color.White.copy(alpha = 0.14f), Offset(left, base), Offset(right, base), 1f)
            drawText(tm, "${plainNumber(topKwh)} kWh", Offset(0f, top - 7.dp.toPx()), axisStyle())
            drawText(tm, plainNumber(topKwh / 2), Offset(0f, (top + base) / 2 - 7.dp.toPx()), axisStyle())

            points.forEachIndexed { i, p ->
                val house = p.house ?: return@forEachIndexed
                if (house <= 0) return@forEachIndexed
                val alpha = if (picked == null || picked == i) 1f else 0.4f
                val bx = left + slotOf(i, p) * slotW + (slotW - barW) / 2
                var yTop = base
                listOf(p.sun!! to C.sun, p.batt!! to C.battery, p.grid!! to C.grid).forEach { (v, c) ->
                    val hh = h(v)
                    if (hh <= 0.5f) return@forEach
                    drawRoundRect(c.copy(alpha = alpha), Offset(bx, yTop - hh), Size(barW, hh - 1f), CornerRadius(2.dp.toPx()))
                    yTop -= hh
                }
            }

            // Axis labels under the slots.
            val labels: List<Pair<Int, String>> = when (range) {
                "month" -> listOf(1, 8, 15, 22, slots).distinct().map { (it - 1) to "$it" }
                "year" -> (0 until 12).map { it to "JFMAMJJASOND"[it].toString() }
                else -> points.mapIndexed { i, p -> i to dateOf(p.t).year.toString() }
                    .let { all -> if (all.size <= 6) all else listOf(all.first(), all.last()) }
            }
            labels.forEach { (slot, label) ->
                val layout = tm.measure(label, axisStyle())
                val cx = left + slot * slotW + slotW / 2
                drawText(layout, topLeft = Offset((cx - layout.size.width / 2f).coerceIn(left - 4.dp.toPx(), right - layout.size.width), base + 6.dp.toPx()))
            }
            if (points.isEmpty()) {
                val msg = tm.measure(if (loading) "Loading…" else "No data for this period", axisStyle())
                drawText(msg, topLeft = Offset((size.width - msg.size.width) / 2f, (top + base) / 2 - msg.size.height / 2f))
            }
        }
        picked?.let { i ->
            val p = points[i]
            val d = dateOf(p.t)
            val name = when (range) {
                "month" -> shortDate(d)
                "year" -> d.format(DateTimeFormatter.ofPattern("MMMM", Locale.US))
                else -> d.year.toString()
            }
            Column(
                Modifier.padding(start = 36.dp, top = 12.dp).clip(RoundedCornerShape(6.dp))
                    .background(C.card.copy(alpha = 0.85f)).padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text("$name · used ${kwh(p.house)}", fontSize = 11.sp, color = C.text, style = Num)
                Text("sun ${kwhNum(p.sun)} · battery ${kwhNum(p.batt)} · grid ${kwhNum(p.grid)}", fontSize = 11.sp, color = C.muted, style = Num)
            }
        }
    }
}

/** In = solar + grid + battery out; Out = house + into battery + own use and losses. Then Saved and Wasted with their sums. */
@Composable
private fun BalanceCard(t: Totals, modifier: Modifier) {
    val losses = t.lossesKwh
    val inTotal = t.pvKwh + t.gridKwh + t.battDischargeKwh
    val outTotal = t.loadKwh + t.battChargeKwh + (losses ?: 0.0)
    val scale = maxOf(inTotal, outTotal, 1e-9)

    Panel(modifier) {
        Text("Where it came from, where it went", fontSize = 15.sp, fontWeight = FontWeight.W500)
        Text("In · ${kwh(inTotal)}", fontSize = 12.sp, color = C.muted, style = Num, modifier = Modifier.padding(top = 12.dp))
        ScaledBar(listOf(t.pvKwh to C.sun, t.gridKwh to C.grid, t.battDischargeKwh to C.battery), inTotal / scale, Modifier.padding(top = 6.dp))
        Text("Out · ${kwh(outTotal)}", fontSize = 12.sp, color = C.muted, style = Num, modifier = Modifier.padding(top = 10.dp))
        ScaledBar(
            listOf(t.loadKwh to C.house, t.battChargeKwh to C.battery.copy(alpha = 0.55f), (losses ?: 0.0) to C.info),
            outTotal / scale, Modifier.padding(top = 6.dp),
        )

        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Figure("Solar made", t.pvKwh, C.sun)
                Figure("From grid", t.gridKwh, C.grid)
                Figure("From battery", t.battDischargeKwh, C.battery)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Figure("House used", t.loadKwh, C.house)
                Figure("Into battery", t.battChargeKwh, C.battery.copy(alpha = 0.55f))
                Figure("Own use + losses", losses, C.info)
            }
        }

        Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.07f)))
        val saved = t.savedOrOld
        val wasted = t.wasted
        val notBought = if (t.houseSunKwh != null && t.houseBattKwh != null) t.houseSunKwh + t.houseBattKwh else null
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val noPrice = saved == null && wasted == null && t.priceNow == null
            MoneyFigure("Saved", saved, C.battery, t.currency, notBought, "not bought", t.priceNow, noPrice, Modifier.weight(1f))
            MoneyFigure("Wasted", wasted, C.alert, t.currency, t.gridKwh, "grid", t.priceNow, noPrice, Modifier.weight(1f))
        }
    }
}

/** A bar split by value whose total length is [fraction] of the card width. */
@Composable
private fun ScaledBar(parts: List<Pair<Double, Color>>, fraction: Double, modifier: Modifier) {
    Box(modifier.fillMaxWidth().height(14.dp)) {
        SplitBar(
            parts.map { it.first to it.second }, Modifier.fillMaxWidth(fraction.toFloat().coerceIn(0.02f, 1f)).height(14.dp),
            radius = 4, gap = 2,
        )
    }
}

@Composable
private fun Figure(label: String, v: Double?, color: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(end = 7.dp).size(8.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Text(label, fontSize = 13.sp, color = C.muted, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(kwhNum(v), fontSize = 13.sp, style = Num)
    }
}

/** Saved / Wasted with its worked sum: kWh × price (the average price when it changed in the period). */
@Composable
private fun MoneyFigure(
    label: String, amount: Double?, color: Color, currency: String, kwhValue: Double?, what: String, priceNow: Double?,
    noPrice: Boolean, modifier: Modifier,
) {
    Column(modifier) {
        Text(label, fontSize = 13.sp, color = C.muted)
        Text(
            if (amount == null) "–" else money(amount, currency), fontSize = 24.sp, fontWeight = FontWeight.W400, color = color,
            style = Num, modifier = Modifier.padding(top = 2.dp),
        )
        val sum = when {
            amount == null -> if (noPrice) "Set a price in Control" else null
            kwhValue == null || kwhValue <= 0 -> null
            else -> {
                val effective = amount / kwhValue
                val p = if (priceNow != null && abs(effective - priceNow) < 0.5) priceNow else effective
                val avg = if (priceNow != null && abs(effective - priceNow) < 0.5) "" else " avg"
                "${kwhNum(kwhValue)} kWh $what × ${price(p, currency)}$avg"
            }
        }
        if (sum != null) Text(sum, fontSize = 12.sp, color = C.muted, style = Num, modifier = Modifier.padding(top = 2.dp))
    }
}
