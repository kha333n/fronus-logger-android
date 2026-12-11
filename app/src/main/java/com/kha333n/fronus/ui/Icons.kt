package com.kha333n.fronus.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** 24×24 stroke icons, path data taken from the design. Tint them with Icon(tint = …). */
private fun icon(vararg paths: String): ImageVector = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).apply {
    paths.forEach {
        addPath(
            pathData = addPathNodes(it), stroke = SolidColor(Color.White), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }
}.build()

private fun circle(cx: Float, cy: Float, r: Float) =
    "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

private fun roundRect(x: Float, y: Float, w: Float, h: Float, r: Float) =
    "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 ${-r} ${r}h${-(w - 2 * r)}a$r $r 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a$r $r 0 0 1 $r ${-r}z"

object Icons {
    val home = icon("M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z")
    val charts = icon("M3 3v18h18", "M7 15l4-4 3 3 5-6")
    val control = icon("M4 6h9M17 6h3M4 12h3M11 12h9M4 18h11M19 18h1", circle(15f, 6f, 2f), circle(9f, 12f, 2f), circle(17f, 18f, 2f))
    val bell = icon("M6 16v-5a6 6 0 1 1 12 0v5l2 2H4z", "M10 20a2 2 0 0 0 4 0")
    val wifi = icon("M2 8.5a15 15 0 0 1 20 0M5 12a10 10 0 0 1 14 0M8.5 15.5a5 5 0 0 1 7 0", circle(12f, 19f, 1f))
    val cloud = icon("M7 18a4.5 4.5 0 0 1-.4-9 6 6 0 0 1 11.3 1.6A3.8 3.8 0 0 1 17.5 18z")
    val sun = icon(circle(12f, 12f, 4f), "M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4")
    val pylon = icon("M8 21 12 3l4 18M6 8h12M5 13h14")
    val bulb = icon("M9 18h6M10 21h4", "M12 3a6 6 0 0 0-3.5 10.9c.6.5 1 1.2 1 2.1h5c0-.9.4-1.6 1-2.1A6 6 0 0 0 12 3z")
    val battery = icon(roundRect(2f, 7f, 18f, 10f, 2f), "M22 11v2M6 10v4M10 10v4")
    val batteryLow = icon(roundRect(2f, 7f, 18f, 10f, 2f), "M22 11v2M6 10v4")
    val warning = icon("M12 3 2 20h20z", "M12 10v4M12 17h.01")
    val left = icon("M15 5l-7 7 7 7")
    val right = icon("M9 5l7 7-7 7")
    val check = icon("M5 12l5 5 9-10")
}
