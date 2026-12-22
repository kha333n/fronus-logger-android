package com.kha333n.fronus.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextMeasurer
import kotlin.math.ceil
import android.app.Application
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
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
private class Split(
    val t: Long, val sun: Double?, val batt: Double?, val grid: Double?, val pv: Double?, val soc: Double?,
    val gridOn: Double? = null, val est: Double? = null,
) {
    val house: Double? get() = if (sun == null || batt == null || grid == null) null else sun + batt + grid
    val gridOff: Boolean get() = gridOn != null && gridOn < 0.5
    val estimated: Boolean get() = (est ?: 0.0) > 1.0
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
    if (sun != null && batt != null && grid != null) {
        return Split(p.t(), sun, batt, grid, pv, p.num("soc"), p.num("grid_on"), p.num("load_est_w"))
    }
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
private fun Legend(gridOff: Boolean = false, estimated: Boolean = false) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable
        fun key(label: String, swatch: @Composable () -> Unit) =
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                swatch()
                Text(label, fontSize = 12.sp, color = C.muted)
            }
        listOf(C.sun to "Sun", C.battery to "Battery", C.grid to "Grid").forEach { (c, label) ->
            key(label) { ColorDot(c, 10.dp, RoundedCornerShape(3.dp)) }
        }
        key("Solar made") { Box(Modifier.width(14.dp).height(2.dp).background(C.sun)) }
        if (estimated) key("Estimated") { ColorDot(C.grid.copy(alpha = 0.4f), 10.dp, RoundedCornerShape(3.dp)) }
        if (gridOff) key("Grid off") { ColorDot(C.alert.copy(alpha = 0.55f), 10.dp, RoundedCornerShape(3.dp)) }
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

/** A round tick step (1, 2, 2.5 or 5 × 10ⁿ) and the axis top it gives, with at most [maxTicks] steps. */
private fun axisSteps(max: Double, maxTicks: Int = 4): Pair<Double, Double> {
    val m = if (max > 0) max else 1.0
    val mag = 10.0.pow(floor(log10(m / maxTicks)))
    listOf(1.0, 2.0, 2.5, 5.0, 10.0).forEach { k ->
        val step = k * mag
        val n = ceil(m / step - 1e-9)
        if (n <= maxTicks) return step to n * step
    }
    return 10 * mag to ceil(m / (10 * mag)) * 10 * mag
}

/** Horizontal gridlines with labels on the left; the unit goes on the top one. */
private fun DrawScope.yAxis(tm: TextMeasurer, step: Double, top: Double, unit: String, left: Float, topY: Float, base: Float, scale: Double = 1.0) {
    var v = 0.0
    while (v <= top + 1e-9) {
        val yy = base - (v / top).toFloat() * (base - topY)
        drawLine(if (v == 0.0) Color.White.copy(alpha = 0.14f) else C.hairline, Offset(left, yy), Offset(size.width - 4.dp.toPx(), yy), 1f)
        if (v > 0) {
            val label = plainNumber(v / scale) + if (v + step > top + 1e-9) " $unit" else ""
            drawText(tm, label, Offset(0f, yy - 7.dp.toPx()), axisStyle())
        }
        v += step
    }
}

/** Time spans (start, end) where consecutive 5-minute points match [test]. */
private fun spans(points: List<Split>, test: (Split) -> Boolean): List<Pair<Long, Long>> {
    val out = mutableListOf<Pair<Long, Long>>()
    var start: Long? = null
    var last: Long? = null
    points.forEach { p ->
        val on = test(p)
        if (on && start != null && last != null && p.t - last!! <= GAP_SEC) last = p.t
        else {
            if (start != null) out.add(start!! to last!! + 2 * SLOT_MID)
            start = if (on) p.t else null
            last = if (on) p.t else null
        }
    }
    if (start != null) out.add(start!! to last!! + 2 * SLOT_MID)
    return out
}

/** Two fixed lines above a chart, so reading a point never covers the chart. */
@Composable
private fun Readout(title: AnnotatedString, detail: AnnotatedString, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().heightIn(min = 40.dp)) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.W500, style = Num, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, fontSize = 12.sp, color = C.muted, style = Num, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}

private fun AnnotatedString.Builder.part(label: String, value: String, color: Color, first: Boolean = false) {
    if (!first) append("  ")
    withStyle(SpanStyle(color = color)) { append("● ") }
    append("$label $value")
}


/** Day: house power by source (stacked areas), solar made as a line, grid-off spans shaded, and the battery % under it. */
@Composable
private fun DayCharts(series: List<JsonObject>, date: LocalDate, settings: SettingsResponse?, shownAt: Int, loading: Boolean) {
    val points = remember(series) { series.map { split(it, "w") }.sortedBy { it.t } }
    var picked by remember(series) { mutableStateOf<Int?>(null) }
    val zoom = remember(date) { ChartZoom() }   // shared by the power and battery charts
    val grow = rememberGrow(shownAt)
    val tm = rememberTextMeasurer()
    val dayStart = date.atStartOfDay(ZONE).toEpochSecond()
    val now by tickingNow()
    val nowSec = now / 1000
    val isToday = nowSec in dayStart until dayStart + 86_400
    // What is on screen; the power scale fits it, so zooming into the night shows small loads properly.
    val visFrom = dayStart + (zoom.start * 86_400).toLong()
    val visTo = minOf(dayStart + 86_400, visFrom + (zoom.span * 86_400).toLong())
    val maxW = points.filter { it.t + 2 * SLOT_MID >= visFrom && it.t <= visTo }
        .maxOfOrNull { maxOf(it.house ?: 0.0, it.pv ?: 0.0) } ?: 0.0
    val (stepW, topW) = remember(maxW, zoom.zoomed) { axisSteps(maxOf(maxW, if (zoom.zoomed) 100.0 else 400.0)) }
    val gridOff = remember(points) { spans(points) { it.gridOff } }
    val hasEstimate = points.any { it.estimated }
    val ticks = timeTicks(visFrom, visTo, dayStart)

    fun pickAt(frac: Float) {
        if (points.isEmpty()) return
        val sec = dayStart + (frac * 86_400).toLong() - SLOT_MID
        val i = points.indices.minBy { abs(points[it].t - sec) }
        picked = if (abs(points[i].t - sec) <= GAP_SEC) i else null
    }
    val gestures = Modifier.zoomPan(zoom, maxZoom = 24f, key = points, onTap = ::pickAt, onScrub = ::pickAt)

    Legend(gridOff = gridOff.isNotEmpty(), estimated = hasEstimate)
    DayReadout(points, picked, Modifier.padding(top = 12.dp))
    Canvas(
        Modifier.fillMaxWidth().height(220.dp).padding(top = 6.dp)
            .semantics { contentDescription = "Home power by source through the day, solar production as a line, grid-off times shaded. Tap or drag to read a time, pinch to zoom." }
            .then(gestures),
    ) {
        val left = PLOT_LEFT.toPx()
        val right = size.width - PLOT_RIGHT.toPx()
        val top = 8.dp.toPx()
        val base = size.height - 20.dp.toPx()
        val g = grow.value
        fun x(t: Long) = zoom.px((t - dayStart).toFloat() / 86_400f, left, right)
        fun xm(t: Long) = x(t + SLOT_MID)
        fun y(w: Double) = base - (w / topW).toFloat().coerceIn(0f, 1.05f) * (base - top) * g

        yAxis(tm, stepW, topW, "kW", left, top, base, scale = 1000.0)
        clipRect(left = left, top = 0f, right = right, bottom = size.height) {
            // Grid off: a pale wash over the plot and a solid mark on the time axis.
            gridOff.forEach { (a, b) ->
                val x0 = x(a).coerceAtLeast(left)
                val x1 = x(b).coerceAtMost(right)
                if (x1 > x0) {
                    drawRect(C.alert.copy(alpha = 0.07f), Offset(x0, top), Size(x1 - x0, base - top))
                    drawRect(C.alert.copy(alpha = 0.6f), Offset(x0, base + 1.dp.toPx()), Size(x1 - x0, 3.dp.toPx()))
                }
            }
            ticks.forEach { (t, _) ->
                val hx = x(t)
                if (hx > left + 1 && hx < right - 1) drawLine(Color.White.copy(alpha = 0.04f), Offset(hx, top), Offset(hx, base), 1f)
            }

            runs(points) { it.house != null }.forEach { run ->
                val xs = run.map { xm(it.t) }
                // solar made: a soft glow behind the house areas
                run.filter { it.pv != null }.takeIf { it.size > 1 }?.let { pvRun ->
                    val fill = Path()
                    pvRun.forEachIndexed { i, p -> if (i == 0) fill.moveTo(xm(p.t), y(p.pv!!)) else fill.lineTo(xm(p.t), y(p.pv!!)) }
                    fill.lineTo(xm(pvRun.last().t), base); fill.lineTo(xm(pvRun.first().t), base); fill.close()
                    drawPath(fill, Brush.verticalGradient(listOf(C.sun.copy(alpha = 0.13f), C.sun.copy(alpha = 0.0f)), startY = top, endY = base))
                }
                val s1 = run.map { it.sun!! }
                val s2 = run.mapIndexed { i, p -> s1[i] + p.batt!! }
                val s3 = run.mapIndexed { i, p -> s2[i] + p.grid!! }
                band(xs, null, s1, ::y, C.sun)
                band(xs, s1, s2, ::y, C.battery)
                band(xs, s2, s3, ::y, C.grid)
            }
            // Estimated load (the inverter cannot measure small loads on grid): dimmed.
            runs(points) { it.house != null && it.estimated }.forEach { run ->
                band(run.map { xm(it.t) }, null, run.map { it.house!! }, ::y, C.card.copy(alpha = 0.6f))
            }
            runs(points) { it.pv != null }.forEach { run ->
                val line = Path()
                run.forEachIndexed { i, p -> if (i == 0) line.moveTo(xm(p.t), y(p.pv!!)) else line.lineTo(xm(p.t), y(p.pv!!)) }
                drawPath(line, C.sun, style = Stroke(1.8.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round))
            }

            if (isToday) {
                val nx = x(nowSec)
                drawLine(C.text.copy(alpha = 0.35f), Offset(nx, top), Offset(nx, base), 1.dp.toPx())
            }
            picked?.let { i ->
                val p = points[i]
                val px = xm(p.t)
                drawLine(C.text.copy(alpha = 0.6f), Offset(px, top), Offset(px, base), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
                p.house?.let { drawCircle(C.card, 5.dp.toPx(), Offset(px, y(it))); drawCircle(C.text, 3.5.dp.toPx(), Offset(px, y(it))) }
                p.pv?.let { drawCircle(C.card, 5.dp.toPx(), Offset(px, y(it))); drawCircle(C.sun, 3.5.dp.toPx(), Offset(px, y(it))) }
            }
        }
        ticks.forEach { (t, label) ->
            val layout = tm.measure(label, axisStyle())
            val lx = (x(t) - layout.size.width / 2f).coerceIn(left - 2.dp.toPx(), right - layout.size.width)
            drawText(layout, topLeft = Offset(lx, base + 6.dp.toPx()))
        }
        if (points.isEmpty()) {
            val msg = tm.measure(if (loading) "Loading…" else "No data for this day", axisStyle())
            drawText(msg, topLeft = Offset((size.width - msg.size.width) / 2f, (top + base) / 2 - msg.size.height / 2f))
        }
    }
    ZoomBar(zoom, "${hhmm(visFrom)}–${if (visTo >= dayStart + 86_400) "24:00" else hhmm(visTo)}", modifier = Modifier.padding(top = 2.dp))

    // Battery % on the same time axis.
    val alertSoc = settings?.gridLostAlertSoc ?: 30
    val relayOn = if (settings?.value("grid_mode")?.let { canonical(it) } == "auto")
        settings.value("grid_on_soc")?.let { canonical(it).toDoubleOrNull() } else null
    val socs = points.mapNotNull { p -> p.soc?.let { p.t to it } }
    val summary = picked?.let { i -> points[i].soc?.let { "${pct(it)} at ${hhmm(points[i].t + SLOT_MID)}" } } ?: run {
        if (socs.isEmpty()) "–"
        else "low ${pct(socs.minOf { it.second })} · high ${pct(socs.maxOf { it.second })} · ${if (isToday) "now" else "end"} ${pct(socs.last().second)}"
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
        Text("Battery", fontSize = 13.sp, fontWeight = FontWeight.W500, modifier = Modifier.weight(1f))
        Text(summary, fontSize = 12.sp, color = C.muted, style = Num)
    }
    Canvas(
        Modifier.fillMaxWidth().height(100.dp).padding(top = 6.dp)
            .semantics { contentDescription = "Battery percent through the day: $summary" }
            .then(gestures),
    ) {
        val left = PLOT_LEFT.toPx()
        val right = size.width - PLOT_RIGHT.toPx()
        val top = 6.dp.toPx()
        val base = size.height - 4.dp.toPx()
        fun x(t: Long) = zoom.px((t - dayStart).toFloat() / 86_400f, left, right)
        fun xm(t: Long) = x(t + SLOT_MID)
        fun y(v: Double) = base - (v / 100.0).toFloat().coerceIn(0f, 1f) * (base - top)
        listOf(0.0, 50.0, 100.0).forEach { v ->
            drawLine(if (v == 0.0) Color.White.copy(alpha = 0.14f) else C.hairline, Offset(left, y(v)), Offset(right, y(v)), 1f)
            if (v > 0) drawText(tm, if (v == 100.0) "100%" else "50", Offset(0f, y(v) - 7.dp.toPx()), axisStyle())
        }
        clipRect(left = left, top = 0f, right = right, bottom = size.height) {
            gridOff.forEach { (a, b) ->
                val x0 = x(a).coerceAtLeast(left)
                val x1 = x(b).coerceAtMost(right)
                if (x1 > x0) drawRect(C.alert.copy(alpha = 0.07f), Offset(x0, top), Size(x1 - x0, base - top))
            }
            runs(points) { it.soc != null }.forEach { run ->
                val line = Path()
                run.forEachIndexed { i, p -> if (i == 0) line.moveTo(xm(p.t), y(p.soc!!)) else line.lineTo(xm(p.t), y(p.soc!!)) }
                val fill = Path().apply { addPath(line); lineTo(xm(run.last().t), base); lineTo(xm(run.first().t), base); close() }
                drawPath(fill, Brush.verticalGradient(listOf(C.battery.copy(alpha = 0.3f), C.battery.copy(alpha = 0.03f)), startY = top, endY = base))
                drawPath(line, C.battery, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round))
            }
            if (isToday) {
                val nx = x(nowSec)
                drawLine(C.text.copy(alpha = 0.35f), Offset(nx, top), Offset(nx, base), 1.dp.toPx())
            }
            picked?.let { i ->
                val px = xm(points[i].t)
                drawLine(C.text.copy(alpha = 0.6f), Offset(px, top), Offset(px, base), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
                points[i].soc?.let { drawCircle(C.card, 5.dp.toPx(), Offset(px, y(it))); drawCircle(C.battery, 3.5.dp.toPx(), Offset(px, y(it))) }
            }
        }
        // Levels the logger and the alerts act on, labelled at the right end.
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
        val levels = buildList {
            add(Triple(alertSoc.toDouble(), C.alert, "alert"))
            relayOn?.let { add(Triple(it, C.grid, "grid on")) }
        }.groupBy { it.first }
        levels.forEach { (v, list) ->
            drawLine(list.first().second.copy(alpha = 0.7f), Offset(left, y(v)), Offset(right, y(v)), 1.dp.toPx(), pathEffect = dash)
            val label = tm.measure(list.joinToString(" · ") { it.third } + " ${v.roundToInt()}%", axisStyle(list.first().second))
            drawText(label, topLeft = Offset(right - label.size.width, y(v) - label.size.height - 1.dp.toPx()))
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

/** The picked time, or the day's peaks and a hint. */
@Composable
private fun DayReadout(points: List<Split>, picked: Int?, modifier: Modifier) {
    val p = picked?.let { points.getOrNull(it) }
    if (p == null) {
        val peakPv = points.filter { it.pv != null }.maxByOrNull { it.pv!! }
        val peakHouse = points.filter { it.house != null }.maxByOrNull { it.house!! }
        Readout(
            buildAnnotatedString {
                if (peakPv == null) append("No readings yet")
                else part("Solar peak", "${kw(peakPv.pv)} at ${hhmm(peakPv.t + SLOT_MID)}", C.sun, first = true)
            },
            buildAnnotatedString {
                peakHouse?.let { part("House peak", "${kw(it.house)} at ${hhmm(it.t + SLOT_MID)}", C.house, first = true) }
                append(if (peakHouse == null) "Tap the chart to read a time" else " · tap to read")
            },
            modifier,
        )
        return
    }
    Readout(
        buildAnnotatedString {
            append(hhmm(p.t + SLOT_MID))
            if (p.gridOff) withStyle(SpanStyle(color = C.alert)) { append("  grid off") }
            part("Solar", kw(p.pv), C.sun)
            part("House", kw(p.house) + if (p.estimated) " est." else "", C.house)
        },
        buildAnnotatedString {
            val parts = listOf(Triple("sun", p.sun, C.sun), Triple("battery", p.batt, C.battery), Triple("grid", p.grid, C.grid))
                .filter { (it.second ?: 0.0) > 5 }
            if (parts.isEmpty()) append("House from: –")
            parts.forEachIndexed { i, (label, v, c) -> part(label, kw(v), c, first = i == 0) }
            if (p.estimated) append("  · under 150 W, estimated")
        },
        modifier,
    )
}

/** Month / year / total: house energy by source per day, month or year, with solar made marked on each. */
@Composable
private fun BarChart(series: List<JsonObject>, range: String, date: LocalDate, shownAt: Int, loading: Boolean) {
    val points = remember(series) { series.map { split(it, "kwh") }.sortedBy { it.t } }
    var picked by remember(series) { mutableStateOf<Int?>(null) }
    val zoom = remember(range, date) { ChartZoom() }
    val grow = rememberGrow(shownAt)
    val tm = rememberTextMeasurer()
    val today = LocalDate.now(ZONE)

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
    fun isCurrent(p: Split): Boolean {
        val d = dateOf(p.t)
        return when (range) {
            "month" -> d == today
            "year" -> d.year == today.year && d.monthValue == today.monthValue
            else -> d.year == today.year
        }
    }
    // Zooming keeps at least about 5 bars on screen; the scale fits the bars shown.
    val maxZoom = maxOf(1f, slots / 5f)
    val firstSlot = floor((zoom.start * slots).toDouble() + 1e-4).toInt().coerceIn(0, slots - 1)
    val lastSlot = (ceil(((zoom.start + zoom.span) * slots).toDouble() - 1e-4).toInt() - 1).coerceIn(firstSlot, slots - 1)
    val shownPoints = points.filterIndexed { i, p -> slotOf(i, p) in firstSlot..lastSlot }
    val maxKwh = shownPoints.maxOfOrNull { maxOf(it.house ?: 0.0, it.pv ?: 0.0) } ?: 0.0
    val (step, topKwh) = remember(maxKwh) { axisSteps(maxOf(maxKwh, 1.0)) }
    // Average of whole periods only (the one still running would pull it down), and only from two.
    val whole = points.filter { (it.house ?: 0.0) > 0 && !isCurrent(it) }
    val avgHouse = whole.takeIf { it.size >= 2 }?.map { it.house!! }?.average()
    val per = when (range) { "month" -> "a day"; "year" -> "a month"; else -> "a year" }
    val totalHouse = points.sumOf { it.house ?: 0.0 }
    val totalPv = points.sumOf { it.pv ?: 0.0 }
    fun hitAt(frac: Float): Int? {
        val slot = floor((frac * slots).toDouble()).toInt()
        return points.indices.firstOrNull { slotOf(it, points[it]) == slot }
    }

    Legend()
    val p = picked?.let { points.getOrNull(it) }
    if (p == null) {
        Readout(
            buildAnnotatedString {
                if (points.isEmpty()) append("No readings yet")
                else {
                    part("House", kwh(totalHouse), C.house, first = true)
                    part("Solar made", kwh(totalPv), C.sun)
                }
            },
            AnnotatedString(
                when {
                    points.isEmpty() -> ""
                    avgHouse != null -> "House ${kwh(avgHouse)} $per on average · tap a bar to read it"
                    else -> "Tap a bar to read it"
                },
            ),
            Modifier.padding(top = 12.dp),
        )
    } else {
        val d = dateOf(p.t)
        val name = when (range) {
            "month" -> shortDate(d)
            "year" -> d.format(DateTimeFormatter.ofPattern("MMMM", Locale.US))
            else -> d.year.toString()
        }
        Readout(
            buildAnnotatedString {
                append(name)
                part("House", kwh(p.house), C.house)
                part("Solar", kwh(p.pv), C.sun)
            },
            buildAnnotatedString {
                part("sun", kwhNum(p.sun), C.sun, first = true)
                part("battery", kwhNum(p.batt), C.battery)
                part("grid", kwhNum(p.grid), C.grid)
            },
            Modifier.padding(top = 12.dp),
        )
    }

    Canvas(
        Modifier.fillMaxWidth().height(220.dp).padding(top = 6.dp)
            .semantics { contentDescription = "House energy by source per ${if (range == "month") "day" else if (range == "year") "month" else "year"}, with solar made marked. Tap a bar to read it, pinch to zoom." }
            .zoomPan(
                zoom, maxZoom, key = points,
                onTap = { f -> val hit = hitAt(f); picked = if (hit == picked) null else hit },
                onScrub = { f -> hitAt(f)?.let { picked = it } },
            ),
    ) {
        val left = PLOT_LEFT.toPx()
        val right = size.width - PLOT_RIGHT.toPx()
        val top = 8.dp.toPx()
        val base = size.height - 20.dp.toPx()
        val g = grow.value
        val slotW = (right - left) / slots * zoom.zoom
        val barW = minOf(slotW * 0.62f, 40.dp.toPx())
        fun slotX(slot: Int) = zoom.px(slot.toFloat() / slots, left, right)
        fun h(v: Double) = (v / topKwh).toFloat().coerceIn(0f, 1.05f) * (base - top) * g

        yAxis(tm, step, topKwh, "kWh", left, top, base)
        clipRect(left = left, top = 0f, right = right, bottom = size.height) {
            points.forEachIndexed { i, pt ->
                val house = pt.house ?: return@forEachIndexed
                val alpha = if (picked == null || picked == i) 1f else 0.35f
                val bx = slotX(slotOf(i, pt)) + (slotW - barW) / 2
                if (house > 0) {
                    var yTop = base
                    listOf(pt.sun!! to C.sun, pt.batt!! to C.battery, pt.grid!! to C.grid).forEach { (v, c) ->
                        val hh = h(v)
                        if (hh <= 0.5f) return@forEach
                        drawRoundRect(c.copy(alpha = alpha), Offset(bx, yTop - hh), Size(barW, hh - 1f), CornerRadius(2.dp.toPx()))
                        yTop -= hh
                    }
                }
                // Solar made that day: a short bar-wide tick.
                pt.pv?.takeIf { it > 0 }?.let { pv ->
                    val py = base - h(pv)
                    drawLine(C.sun.copy(alpha = alpha), Offset(bx - 2.dp.toPx(), py), Offset(bx + barW + 2.dp.toPx(), py), 2.dp.toPx(), cap = StrokeCap.Round)
                }
            }
        }
        avgHouse?.let { a ->
            val ay = base - h(a)
            if (ay >= top) {
                drawLine(C.text.copy(alpha = 0.4f), Offset(left, ay), Offset(right, ay), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                val label = tm.measure("avg ${kwhNum(a)}", axisStyle(C.text.copy(alpha = 0.7f)))
                drawRect(C.card, Offset(right - label.size.width - 4.dp.toPx(), ay - label.size.height - 2.dp.toPx()), Size(label.size.width + 4.dp.toPx(), label.size.height.toFloat()))
                drawText(label, topLeft = Offset(right - label.size.width - 2.dp.toPx(), ay - label.size.height - 2.dp.toPx()))
            }
        }

        // Labels thin out to fit; zoomed in, every day (or full month names) fit.
        val shown = slots / zoom.zoom
        val labels: List<Pair<Int, String>> = when (range) {
            "month" -> when {
                shown <= 10 -> (1..slots).map { (it - 1) to "$it" }
                shown <= 18 -> (1..slots).filter { it % 2 == 1 }.map { (it - 1) to "$it" }
                else -> listOf(1, 8, 15, 22, slots).distinct().map { (it - 1) to "$it" }
            }
            "year" -> (0 until 12).map { it to if (shown <= 7) monthShort(it + 1) else "JFMAMJJASOND"[it].toString() }
            else -> points.mapIndexed { i, pt -> i to dateOf(pt.t).year.toString() }
                .let { all -> if (all.size <= 6) all else listOf(all.first(), all.last()) }
        }
        labels.filter { it.first in firstSlot..lastSlot }.forEach { (slot, label) ->
            val layout = tm.measure(label, axisStyle())
            val cx = slotX(slot) + slotW / 2
            drawText(layout, topLeft = Offset((cx - layout.size.width / 2f).coerceIn(left - 4.dp.toPx(), right - layout.size.width), base + 6.dp.toPx()))
        }
        if (points.isEmpty()) {
            val msg = tm.measure(if (loading) "Loading…" else "No data for this period", axisStyle())
            drawText(msg, topLeft = Offset((size.width - msg.size.width) / 2f, (top + base) / 2 - msg.size.height / 2f))
        }
    }
    val shownRange = when (range) {
        "month" -> "${firstSlot + 1}–${lastSlot + 1} ${monthShort(date.monthValue)}"
        "year" -> "${monthShort(firstSlot + 1)}–${monthShort(lastSlot + 1)}"
        else -> points.getOrNull(firstSlot)?.let { a -> points.getOrNull(lastSlot)?.let { b -> "${dateOf(a.t).year}–${dateOf(b.t).year}" } } ?: ""
    }
    ZoomBar(zoom, shownRange, canZoom = maxZoom > 1.2f, modifier = Modifier.padding(top = 2.dp))
}

private fun monthShort(m: Int): String = LocalDate.of(2000, m, 1).format(DateTimeFormatter.ofPattern("MMM", Locale.US))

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
