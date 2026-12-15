package com.kha333n.fronus.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kha333n.fronus.R
import com.kha333n.fronus.data.Reading
import java.time.LocalTime
import kotlin.math.roundToInt

/** Where the grid stands, as Home shows it. */
enum class GridState { Importing, Standby, Lost, RelayOff, Unknown }

/** [relayCutsGrid] false: the relay is not wired in, so no grid voltage is a real outage whatever it says. */
fun gridState(r: Reading?, relayCutsGrid: Boolean = true): GridState = when {
    r?.gridV == null -> GridState.Unknown
    !r.gridPresent && !r.gridConnected && relayCutsGrid -> GridState.RelayOff
    !r.gridPresent -> GridState.Lost
    r.mode == "L" -> GridState.Importing
    else -> GridState.Standby
}

const val FLOW_MIN_W = 20.0

/**
 * Routes and anchors of one house picture, in the design's 390×320 box. The day and night
 * renders differ slightly, so each has its own set.
 */
private class Scene(
    val solar: Path, val battDown: Path, val battUp: Path, val house: Path, val grid: Path,
    val gridX: Offset,
    val solarDot: Offset, val battDot: Offset, val inverterDot: Offset, val houseDot: Offset, val gridDot: Offset,
)

private fun path(build: Path.() -> Unit) = Path().apply(build)

private val daySceneDef = Scene(
    solar = path { moveTo(170f, 100f); lineTo(206f, 136f); lineTo(213f, 150f); lineTo(226f, 170f) },
    battDown = path { moveTo(233f, 188f); lineTo(233f, 220f) },
    battUp = path { moveTo(233f, 220f); lineTo(233f, 188f) },
    house = path { moveTo(224f, 180f); cubicTo(196f, 194f, 152f, 196f, 118f, 188f) },
    grid = path { moveTo(346f, 76f); cubicTo(338f, 96f, 326f, 108f, 312f, 116f); lineTo(242f, 168f) },
    gridX = Offset(325f, 101f),
    solarDot = Offset(170f, 100f), battDot = Offset(233f, 226f), inverterDot = Offset(233f, 178f),
    houseDot = Offset(116f, 188f), gridDot = Offset(346f, 75f),
)

private val nightSceneDef = Scene(
    solar = path { moveTo(174f, 99f); lineTo(210f, 136f); lineTo(217f, 150f); lineTo(229f, 170f) },
    battDown = path { moveTo(236f, 190f); lineTo(236f, 222f) },
    battUp = path { moveTo(236f, 222f); lineTo(236f, 190f) },
    house = path { moveTo(227f, 180f); cubicTo(200f, 194f, 158f, 198f, 125f, 192f) },
    grid = path { moveTo(352f, 78f); cubicTo(344f, 98f, 332f, 110f, 318f, 118f); lineTo(246f, 168f) },
    gridX = Offset(331f, 103f),
    solarDot = Offset(174f, 99f), battDot = Offset(236f, 227f), inverterDot = Offset(236f, 177f),
    houseDot = Offset(123f, 192f), gridDot = Offset(352f, 78f),
)

/**
 * The house with live energy flow. Day render when solar makes more than 20 W, night otherwise.
 * Dashes move only along routes that carry power; anchor dots of those routes pulse.
 */
@Composable
fun FlowHero(
    r: Reading?,
    gridLostSince: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    relayCutsGrid: Boolean = true,
    gridAlert: Boolean = false,   // grid off with a low battery: the one grid state worth red
) {
    val reduced = rememberReducedMotion()
    val pv = r?.pvW ?: 0.0
    val day = pv > FLOW_MIN_W
    val grid = gridState(r, relayCutsGrid)

    // One slow clock drives every dash (fast routes run it twice as fast) and one the halos.
    val transition = rememberInfiniteTransition(label = "flow")
    val dash: State<Float>? = if (reduced) null else transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "dash",
    )
    val pulse: State<Float>? = if (reduced) null else transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse",
    )

    Box(
        modifier.fillMaxWidth().aspectRatio(390f / 320f).clipToBounds()
            .semantics { contentDescription = "Live energy flow. Opens all readings." }
            .clickable(onClickLabel = "All readings", onClick = onClick),
    ) {
        Crossfade(day, animationSpec = tween(if (reduced) 0 else 800), label = "house") { isDay ->
            val image = ImageBitmap.imageResource(if (isDay) R.drawable.house_day else R.drawable.house_night)
            Canvas(Modifier.fillMaxSize()) {
                val k = size.width / 390f
                drawImage(
                    image, srcOffset = IntOffset.Zero, srcSize = IntSize(image.width, image.height),
                    dstOffset = IntOffset((-18 * k).roundToInt(), 0), dstSize = IntSize((427 * k).roundToInt(), (320 * k).roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val k = size.width / 390f
            val scene = if (day) daySceneDef else nightSceneDef
            val load = r?.loadW ?: 0.0
            val charge = r?.chargeW ?: 0.0
            val discharge = r?.dischargeW ?: 0.0
            val t = dash?.value
            val p = pulse?.value ?: 0.5f
            withTransform({ scale(k, k, pivot = Offset.Zero) }) {
                // Solar → inverter
                route(scene.solar, C.sun, pv > FLOW_MIN_W, t, pv, idleAlpha = 0.18f)
                // Battery: down while charging, up while it supplies
                when {
                    charge > FLOW_MIN_W -> route(scene.battDown, C.battery, true, t, charge)
                    discharge > FLOW_MIN_W -> route(scene.battUp, C.battery, true, t, discharge)
                    else -> route(scene.battDown, C.battery, false, t, 0.0, idleAlpha = 0.25f)
                }
                // Inverter → house
                route(scene.house, C.house, load > 0, t, load, width = 2f, idleAlpha = 0.25f)
                // Grid → inverter
                when (grid) {
                    GridState.Importing -> route(scene.grid, C.grid, true, t, r?.gridW ?: 0.0)
                    GridState.Lost -> {
                        val cutColor = if (gridAlert) C.alert else C.muted
                        route(scene.grid, cutColor, false, t, 0.0, idleAlpha = if (gridAlert) 0.45f else 0.3f)
                        val x = scene.gridX
                        val stroke = 2f
                        drawLine(cutColor, Offset(x.x - 5, x.y - 5), Offset(x.x + 5, x.y + 5), stroke, StrokeCap.Round)
                        drawLine(cutColor, Offset(x.x + 5, x.y - 5), Offset(x.x - 5, x.y + 5), stroke, StrokeCap.Round)
                    }
                    GridState.RelayOff -> route(scene.grid, C.muted, false, t, 0.0, idleAlpha = 0.35f)
                    else -> route(scene.grid, C.grid, false, t, 0.0, idleAlpha = 0.35f)
                }

                if (pv > FLOW_MIN_W) anchor(scene.solarDot, C.sun, halo = true, p)
                anchor(scene.battDot, C.battery, halo = charge > FLOW_MIN_W || discharge > FLOW_MIN_W, p)
                drawCircle(C.house, 3f, scene.inverterDot)
                anchor(scene.houseDot, C.house, halo = load > 0, p, haloAlpha = 0.25f)
                when (grid) {
                    GridState.Importing -> anchor(scene.gridDot, C.grid, halo = true, p)
                    GridState.Standby -> drawCircle(C.grid.copy(alpha = 0.7f), 3f, scene.gridDot)
                    else -> Unit
                }
            }
        }

        HeroChips(r, grid, day, gridLostSince, gridAlert)
    }
}

/** One flow route. Active: bright moving dashes (faster above 300 W). Idle: faint, still. */
private fun DrawScope.route(
    path: Path, color: Color, active: Boolean, t: Float?, watts: Double,
    width: Float = 2.2f, idleAlpha: Float = 0.3f,
) {
    if (active) {
        val speed = if (watts >= 300) 2f else 1f
        val phase = if (t == null) 0f else -((t * speed) % 1f) * 20f
        drawPath(
            path, color,
            style = Stroke(width = width, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 8f), phase)),
        )
    } else {
        drawPath(
            path, color.copy(alpha = idleAlpha),
            style = Stroke(width = 1.6f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 6f))),
        )
    }
}

/** Anchor dot, with a slowly pulsing halo while its route is active. */
private fun DrawScope.anchor(at: Offset, color: Color, halo: Boolean, pulse: Float, haloAlpha: Float = 0.35f) {
    if (halo) {
        val opacity = 0.25f + 0.65f * pulse
        drawCircle(color.copy(alpha = haloAlpha * opacity), 9f * (0.7f + 0.3f * pulse), at)
    }
    drawCircle(color, 3.5f, at)
}

@Composable
private fun HeroChips(r: Reading?, grid: GridState, day: Boolean, gridLostSince: Long?, gridAlert: Boolean) {
    val pv = r?.pvW
    val load = r?.loadW
    val charge = r?.chargeW ?: 0.0
    val discharge = r?.dischargeW ?: 0.0

    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 2.dp)) {
        // Solar
        val solarLabel = "Solar" + (r?.pvV?.takeIf { it > 1 }?.let { " · ${whole(it)} V" } ?: "")
        if (day) {
            val (n, u) = powerParts(pv)
            GlassChip(Icons.sun, C.sun, solarLabel, n, " $u", Modifier.align(Alignment.TopStart))
        } else {
            val night = LocalTime.now(ZONE).hour.let { it < 6 || it >= 18 }
            GlassChip(
                Icons.sun, C.sun, solarLabel, whole(pv ?: 0.0), if (night) " W night" else " W",
                Modifier.align(Alignment.TopStart), numberColor = C.muted,
            )
        }

        // Grid
        // A grid outage alone is fine (battery and sun carry the house): only the low-battery alert is red.
        val gridTint = if (gridAlert) C.alert else C.grid
        val volts = r?.gridV?.takeIf { it >= 1 }?.let { " · ${whole(it)} V" } ?: ""
        when (grid) {
            GridState.Lost -> {
                val since = gridLostSince
                val tint = if (gridAlert) C.alert else C.muted
                val border = if (gridAlert) C.alert.copy(alpha = 0.45f) else C.hairline2
                val label = if (gridAlert) "Grid off · battery low" else "Grid off since"
                if (since != null) {
                    val dur = (System.currentTimeMillis() / 1000 - since).coerceAtLeast(0)
                    GlassChip(
                        Icons.pylon, tint, label, hhmm(since), " · ${durationText(dur)}",
                        Modifier.align(Alignment.TopEnd), end = true, labelColor = tint, border = border,
                    )
                } else {
                    GlassChip(
                        Icons.pylon, tint, if (gridAlert) label else "Grid off", "0", " W",
                        Modifier.align(Alignment.TopEnd), end = true, labelColor = tint, border = border,
                    )
                }
            }
            GridState.Unknown -> GlassChip(Icons.pylon, gridTint, "Grid", "–", "", Modifier.align(Alignment.TopEnd), end = true)
            GridState.RelayOff -> GlassChip(
                Icons.pylon, C.muted, "Grid · relay off", "0", " W",
                Modifier.align(Alignment.TopEnd), end = true,
            )
            else -> {
                val (n, u) = powerParts(r?.gridW ?: 0.0)
                GlassChip(
                    Icons.pylon, gridTint, "Grid$volts", n, if (grid == GridState.Importing) " $u" else " $u standby",
                    Modifier.align(Alignment.TopEnd), end = true,
                    labelColor = C.muted,
                )
            }
        }

        // House
        if (r?.loadUnmeasured == true) {
            GlassChip(Icons.bulb, C.house, "Home", "<150", " W", Modifier.align(Alignment.BottomStart))
        } else {
            val (ln, lu) = powerParts(load)
            GlassChip(Icons.bulb, C.house, "Home", ln, " $lu", Modifier.align(Alignment.BottomStart))
        }

        // Battery
        when {
            charge > FLOW_MIN_W -> {
                val (n, u) = powerParts(charge)
                GlassChip(Icons.battery, C.battery, "Charging", "+$n", " $u", Modifier.align(Alignment.BottomEnd), end = true, numberColor = C.battery)
            }
            discharge > FLOW_MIN_W -> {
                val (n, u) = powerParts(discharge)
                GlassChip(Icons.battery, C.battery, "Supplying", n, " $u", Modifier.align(Alignment.BottomEnd), end = true, numberColor = C.battery)
            }
            else -> GlassChip(
                Icons.battery, C.battery, "Battery", if (r == null) "–" else "Idle", "",
                Modifier.align(Alignment.BottomEnd), end = true, numberColor = C.muted,
            )
        }
    }
}

/** Frosted chip over the picture: icon + label, then a number with a muted unit. */
@Composable
private fun GlassChip(
    icon: ImageVector,
    tint: Color,
    label: String,
    number: String,
    unit: String,
    modifier: Modifier,
    end: Boolean = false,
    numberColor: Color = C.text,
    labelColor: Color = C.muted,
    border: Color = C.hairline2,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.clip(shape).background(C.glass).hairline(shape, border).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = if (end) Alignment.End else Alignment.Start,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(14.dp))
            Text(label, fontSize = 12.sp, color = labelColor, maxLines = 1)
        }
        NumberUnit(
            number, unit, Modifier.padding(top = 2.dp), size = 20.sp, color = numberColor,
        )
    }
}
