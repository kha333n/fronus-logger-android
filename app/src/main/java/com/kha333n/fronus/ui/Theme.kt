package com.kha333n.fronus.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale

object C {
    val bg = Color(0xFF0B1220)
    val card = Color(0xFF131C2E)
    val cardDeep = Color(0xFF0E1626)
    val line = Color(0xFF1C2840)
    val edge = Color(0xFF2A3954)
    val text = Color(0xFFE6ECF7)
    val muted = Color(0xFF93A4C3)
    val faint = Color(0xFF7F8FAD)
    val solar = Color(0xFFF5A524)
    val battery = Color(0xFF2DD4BF)
    val load = Color(0xFFC4B5FD)
    val grid = Color(0xFF7F8FAD)
    val gridBar = Color(0xFF5B6B8C)
    val good = Color(0xFF34D399)
    val goodBg = Color(0xFF13261F)
    val warnBg = Color(0xFF2A1C0C)
    val warnEdge = Color(0xFF5C3C12)
    val fault = Color(0xFFF87171)
}

@Composable
fun FronusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.solar, onPrimary = Color(0xFF1A1204),
            background = C.bg, onBackground = C.text,
            surface = C.card, onSurface = C.text, surfaceVariant = C.card, onSurfaceVariant = C.muted,
        ),
        content = content,
    )
}

/** Stroke icons from 24×24 SVG path data, like the design. */
fun icon(vararg paths: String): ImageVector = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).apply {
    paths.forEach {
        addPath(
            pathData = addPathNodes(it), stroke = SolidColor(Color.White), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }
}.build()

object Icons {
    val sun = icon("M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8z", "M12 2v3M12 19v3M2 12h3M19 12h3M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4")
    val chart = icon("M4 20V10M10 20V4M16 20v-7M22 20H2")
    val sliders = icon("M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12", "M16 4a2 2 0 1 0 0 4a2 2 0 1 0 0-4z", "M10 10a2 2 0 1 0 0 4a2 2 0 1 0 0-4z", "M18 16a2 2 0 1 0 0 4a2 2 0 1 0 0-4z")
    val bell = icon("M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9", "M10 21h4")
    val battery = icon("M5 7h12a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z", "M21 11v2")
    val home = icon("M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z")
    val pylon = icon("M12 2l-5 20M12 2l5 20M8 8h8M7 13h10M5.5 19h13")
    val inverter = icon("M5 6h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z", "M7 14l3-4 3 3 4-5")
    val left = icon("M15 6l-6 6 6 6")
    val right = icon("M9 6l6 6-6 6")
}

private val grouping = NumberFormat.getIntegerInstance(Locale.US)

fun watts(w: Double?): String = when {
    w == null -> "–"
    kotlin.math.abs(w) >= 10_000 -> "%.1f kW".format(w / 1000)
    else -> grouping.format(kotlin.math.round(w).toLong()) + " W"
}

fun kwh(v: Double?): String = when {
    v == null -> "–"
    v >= 1000 -> grouping.format(kotlin.math.round(v).toLong()) + " kWh"
    v >= 100 -> "%.0f kWh".format(v)
    else -> "%.1f kWh".format(v)
}

fun money(v: Double?, currency: String): String = when {
    v == null -> "Set price"
    currency == "PKR" -> "Rs " + grouping.format(kotlin.math.round(v).toLong())
    else -> "$currency " + grouping.format(kotlin.math.round(v).toLong())
}

fun modeName(mode: String?): String = when (mode) {
    "B" -> "Battery"
    "L" -> "Grid (line)"
    "S" -> "Standby"
    "F" -> "Fault"
    "H" -> "Power saving"
    "P" -> "Starting"
    "D" -> "Shut down"
    else -> "Unknown"
}
