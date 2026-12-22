package com.kha333n.fronus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/** Charts leave this much room on the left for the value labels and on the right as a margin. */
internal val PLOT_LEFT = 34.dp
internal val PLOT_RIGHT = 4.dp

/**
 * The visible part of a chart's x axis, as fractions of the whole: from [start] to
 * [start] + 1/[zoom]. 1× shows everything. Charts that share a time axis share one of these.
 */
@Stable
class ChartZoom {
    var zoom by mutableFloatStateOf(1f)
        private set
    var start by mutableFloatStateOf(0f)
        private set

    val span: Float get() = 1f / zoom
    val zoomed: Boolean get() = zoom > 1.01f

    /** Fraction of the whole axis under pixel [px] of a plot running from [left] to [right]. */
    fun fracAt(px: Float, left: Float, right: Float): Float = start + (px - left) / (right - left) * span

    /** Pixel of fraction [f] of the whole axis. */
    fun px(f: Float, left: Float, right: Float): Float = left + (f - start) * zoom * (right - left)

    /** Zooms by [factor], keeping what is under [focusPx] where it is. */
    fun zoomBy(factor: Float, focusPx: Float, left: Float, right: Float, maxZoom: Float) {
        val focus = fracAt(focusPx, left, right)
        val rel = ((focusPx - left) / (right - left)).coerceIn(0f, 1f)
        val z = (zoom * factor).coerceIn(1f, maxOf(1f, maxZoom))
        zoom = z
        start = (focus - rel / z).coerceIn(0f, 1f - 1f / z)
    }

    /** Moves the view by a finger movement of [dxPx] (positive = finger moved right = earlier). */
    fun panBy(dxPx: Float, left: Float, right: Float) {
        start = (start - dxPx / (right - left) * span).coerceIn(0f, 1f - span)
    }

    fun reset() {
        zoom = 1f
        start = 0f
    }
}

/**
 * Chart gestures, leaving vertical drags to the page:
 * - pinch zooms the x axis (and two fingers move it);
 * - a horizontal drag moves the view when zoomed in, or reads values ([onScrub]) at 1×;
 *   when zoomed in, touch and hold before dragging to read values instead;
 * - tap reads a value ([onTap]); double-tap zooms in 4× there, or back out.
 * The callbacks get the fraction of the whole x axis under the finger (0 = left end of all data).
 */
fun Modifier.zoomPan(
    zoom: ChartZoom,
    maxZoom: Float,
    key: Any?,
    onTap: (Float) -> Unit,
    onScrub: (Float) -> Unit,
): Modifier = this
    .pointerInput(zoom, maxZoom, key) {
        fun frac(x: Float) = zoom.fracAt(x, PLOT_LEFT.toPx(), size.width - PLOT_RIGHT.toPx())
        detectTapGestures(
            onTap = { onTap(frac(it.x)) },
            onLongPress = { onScrub(frac(it.x)) },
            onDoubleTap = { p ->
                val l = PLOT_LEFT.toPx()
                val r = size.width - PLOT_RIGHT.toPx()
                if (zoom.zoomed) zoom.reset() else zoom.zoomBy(4f, p.x, l, r, maxZoom)
            },
        )
    }
    .pointerInput(zoom, maxZoom, key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val slop = viewConfiguration.touchSlop
            val holdMs = viewConfiguration.longPressTimeoutMillis
            // 0 undecided, 1 pinch, 2 move the view, 3 read values, -1 the page scrolls
            var mode = 0
            var moved = Offset.Zero
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.none { it.pressed }) break
                if (mode == -1) continue
                val l = PLOT_LEFT.toPx()
                val r = size.width - PLOT_RIGHT.toPx()
                if (event.changes.count { it.pressed } >= 2) {
                    mode = 1
                    val factor = event.calculateZoom()
                    val pan = event.calculatePan()
                    if (factor != 1f) zoom.zoomBy(factor, event.calculateCentroid(useCurrent = true).x, l, r, maxZoom)
                    if (pan.x != 0f) zoom.panBy(pan.x, l, r)
                    event.changes.forEach { it.consume() }
                    continue
                }
                if (mode == 1) continue   // one finger left after a pinch: wait until it lifts
                val ch = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                if (mode == 0) {
                    moved += ch.positionChange()
                    if (abs(moved.x) > slop && abs(moved.x) > abs(moved.y)) {
                        val held = ch.uptimeMillis - down.uptimeMillis >= holdMs
                        mode = if (!zoom.zoomed || held) 3 else 2
                    } else if (abs(moved.y) > slop) {
                        mode = -1
                        continue
                    }
                }
                when (mode) {
                    2 -> { zoom.panBy(ch.positionChange().x, l, r); ch.consume() }
                    3 -> { onScrub(zoom.fracAt(ch.position.x, l, r)); ch.consume() }
                }
            }
        }
    }

/** Under a chart: how to zoom, or what is shown and a way back to the whole. */
@Composable
fun ZoomBar(zoom: ChartZoom, shown: String, canZoom: Boolean = true, modifier: Modifier = Modifier) {
    if (!canZoom) return
    Row(modifier.fillMaxWidth().heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (zoom.zoomed) "$shown · ${(zoom.zoom * 10).roundToInt() / 10.0}× · drag to move" else "Pinch or double-tap to zoom",
            fontSize = 12.sp, color = C.muted, style = Num, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (zoom.zoomed) {
            Text(
                "Show all", fontSize = 13.sp, fontWeight = FontWeight.W500, color = C.text,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { zoom.reset() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

/** Time-axis ticks for the seconds [from]..[to] of a day starting at [dayStart]: about 4 to 6 round times. */
internal fun timeTicks(from: Long, to: Long, dayStart: Long): List<Pair<Long, String>> {
    val spanMin = (to - from) / 60.0
    val stepMin = listOf(5, 10, 15, 30, 60, 120, 180, 360).firstOrNull { spanMin / it <= 6.5 } ?: 360
    val step = stepMin * 60L
    val out = mutableListOf<Pair<Long, String>>()
    var off = ((from - dayStart + step - 1) / step) * step
    while (dayStart + off <= to) {
        val h = off / 3600
        val m = (off % 3600) / 60
        out.add(dayStart + off to if (stepMin >= 60) "%02d".format(h) else "%02d:%02d".format(h, m))
        off += step
    }
    return out
}
