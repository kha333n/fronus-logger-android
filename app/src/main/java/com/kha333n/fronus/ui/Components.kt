package com.kha333n.fronus.ui

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** True when the system's animator duration scale is 0 ("remove animations"): then nothing moves. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

fun Modifier.hairline(shape: Shape, color: Color = C.hairline) = border(1.dp, color, shape)

val CardShape = RoundedCornerShape(22.dp)

/** The standard card: #141920, radius 22, hairline border. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: Dp = 16.dp,
    color: Color = C.card,
    border: Color = C.hairline,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(CardShape).background(color).hairline(CardShape, border).padding(padding),
        content = content,
    )
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier = modifier, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.W500,
        letterSpacing = (-0.02).em, color = C.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** Title on the left, something small (a pill, a switch) on the right. */
@Composable
fun Header(title: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        ScreenTitle(title, Modifier.weight(1f, fill = false))
        trailing()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, fontSize = 15.sp, fontWeight = FontWeight.W500, color = C.text)
}

/** A small dot that slowly blinks (unless animations are off). */
@Composable
fun BlinkDot(color: Color, blink: Boolean, size: Dp = 7.dp) {
    val reduced = rememberReducedMotion()
    val alpha = if (blink && !reduced) {
        rememberInfiniteTransition(label = "blink").animateFloat(
            1f, 0.35f, infiniteRepeatable(tween(1000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a",
        )
    } else null
    Box(
        Modifier.size(size).graphicsLayer { this.alpha = alpha?.value ?: 1f }.clip(CircleShape).background(color),
    )
}

/** Rounded status capsule: dot, text, optional icon. */
@Composable
fun StatusPill(
    text: String,
    dot: Color,
    blink: Boolean = false,
    icon: ImageVector? = null,
    iconDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier.clip(shape).background(C.card).hairline(shape, Color.White.copy(alpha = 0.07f))
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BlinkDot(dot, blink)
        Text(text, fontSize = 12.sp, color = C.text, maxLines = 1)
        if (icon != null) Icon(icon, iconDescription, tint = C.muted, modifier = Modifier.size(14.dp))
    }
}

/** A number with its unit smaller and muted: 640 W. */
@Composable
fun NumberUnit(
    number: String,
    unit: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 20.sp,
    unitSize: TextUnit = 13.sp,
    weight: FontWeight = FontWeight.W500,
    color: Color = C.text,
    unitColor: Color = C.muted,
    unitWeight: FontWeight = FontWeight.W400,
) {
    Text(
        buildAnnotatedString {
            append(number)
            withStyle(SpanStyle(fontSize = unitSize, color = unitColor, fontWeight = unitWeight)) { append(unit) }
        },
        modifier = modifier, style = Num, fontSize = size, fontWeight = weight, color = color, maxLines = 1,
    )
}

data class NavItem(val route: String, val label: String, val icon: ImageVector)

/** Floating pill navigation: the active item is a light capsule with icon and label, the others icon only. */
@Composable
fun PillNav(items: List<NavItem>, current: String, onSelect: (NavItem) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(32.dp)
    Row(
        modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 18.dp).fillMaxWidth().height(64.dp)
            .clip(shape).background(C.raised).hairline(shape, Color.White.copy(alpha = 0.07f)).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        items.forEach { item ->
            val on = item.route == current
            if (on) {
                Row(
                    Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(C.text)
                        .semantics { selected = true; role = Role.Tab }
                        .clickable { onSelect(item) }.padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(item.icon, null, tint = C.bg, modifier = Modifier.size(20.dp))
                    Text(item.label, color = C.bg, fontSize = 14.sp, fontWeight = FontWeight.W600)
                }
            } else {
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .semantics { contentDescription = item.label; selected = false; role = Role.Tab }
                        .clickable { onSelect(item) },
                    contentAlignment = Alignment.Center,
                ) { Icon(item.icon, null, tint = C.muted, modifier = Modifier.size(22.dp)) }
            }
        }
    }
}

/** Room under the last item so it can scroll above the floating navigation. */
@Composable
fun BottomClearance(extra: Dp = 0.dp) {
    Spacer(Modifier.navigationBarsPadding().height(100.dp + extra))
}

/** Pill segmented control; the selected option is a light pill with dark text. */
@Composable
fun Segmented(
    options: List<Pair<String, String>>,     // key to label
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp,
    fontSize: TextUnit = 14.sp,
    background: Color = C.card,
    bordered: Boolean = true,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier.fillMaxWidth().clip(shape).background(background)
            .then(if (bordered) Modifier.hairline(shape) else Modifier).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (key, label) ->
            val on = key == selected
            val bg by animateColorAsState(if (on) C.text else Color.Transparent, label = "seg")
            Box(
                Modifier.weight(1f).height(height).clip(shape).background(bg)
                    .semantics { role = Role.Tab; this.selected = on }
                    .clickable { onSelect(key) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, color = if (on) C.bg else C.muted, fontSize = fontSize,
                    fontWeight = if (on) FontWeight.W600 else FontWeight.W400, maxLines = 1,
                )
            }
        }
    }
}

/** A selectable chip (filters, setting values). */
@Composable
fun Chip(label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, background: Color = C.card) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.height(36.dp).clip(shape)
            .background(if (on) C.text else background)
            .then(if (on) Modifier else Modifier.hairline(shape, Color.White.copy(alpha = 0.07f)))
            .semantics { role = Role.RadioButton; selected = on }
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, fontSize = 13.sp, color = if (on) C.bg else C.muted,
            fontWeight = if (on) FontWeight.W600 else FontWeight.W400, maxLines = 1, style = Num,
        )
    }
}

/** − / + button of a stepper. */
@Composable
fun StepButton(symbol: String, description: String, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(C.raised)
            .semantics { contentDescription = description }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(symbol, fontSize = 20.sp, color = if (enabled) C.text else C.disabled) }
}

/** Boxed stepper with its label on top (relay limits). */
@Composable
fun BoxStepper(label: String, value: String, onDown: () -> Unit, onUp: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(C.bg).padding(10.dp)) {
        Text(label, fontSize = 12.sp, color = C.muted)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            StepButton("−", "Lower $label", onDown)
            Text(value, Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 18.sp, fontWeight = FontWeight.W500, style = Num)
            StepButton("+", "Raise $label", onUp)
        }
    }
}

/** Setting row: label and hint on the left, − value + on the right. */
@Composable
fun StepperRow(
    label: String,
    hint: String?,
    value: String,
    onDown: () -> Unit,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
    changed: Boolean = false,
    onValueClick: (() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RowLabel(label, hint, changed, Modifier.weight(1f).padding(end = 12.dp))
        StepButton("−", "Lower $label", onDown)
        Text(
            value,
            Modifier.widthIn(min = 60.dp).padding(horizontal = 4.dp)
                .then(if (onValueClick != null) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Choose $label", onClick = onValueClick) else Modifier)
                .padding(vertical = 6.dp),
            textAlign = TextAlign.Center, fontSize = 16.sp, fontWeight = FontWeight.W500, style = Num, maxLines = 1,
        )
        StepButton("+", "Raise $label", onUp)
    }
}

/** Label (14 medium) with a muted hint under it; a small light dot marks an unsaved change. */
@Composable
fun RowLabel(label: String, hint: String?, changed: Boolean = false, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (changed) Box(Modifier.size(6.dp).clip(CircleShape).background(C.text).semantics { contentDescription = "Changed" })
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.W500)
        }
        if (!hint.isNullOrBlank()) Text(hint, fontSize = 12.sp, lineHeight = 17.sp, color = C.muted, modifier = Modifier.padding(top = 2.dp))
    }
}

/** On/off switch from the design: mint track when on. With [onChange] null it only shows the state (the row handles taps). */
@Composable
fun Toggle(checked: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val knob by animateDpAsState(if (checked) 21.dp else 3.dp, label = "knob")
    val track by animateColorAsState(if (checked) C.battery else C.switchOff, label = "track")
    Box(
        modifier.width(46.dp).height(28.dp).clip(RoundedCornerShape(14.dp)).background(track)
            .then(if (onChange != null) Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange) else Modifier),
    ) {
        Box(Modifier.offset(x = knob, y = 3.dp).size(22.dp).clip(CircleShape).background(C.bg))
    }
}

/** Label left, value right (tabular), for lists of readings. */
@Composable
fun InfoRow(label: String, value: String, valueColor: Color = C.text, divider: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp)
            .then(if (divider) Modifier.drawHairlineBelow() else Modifier)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 14.sp, color = C.muted, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Text(
            value, fontSize = 14.sp, color = valueColor, style = Num, textAlign = TextAlign.End,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp),
        )
    }
}

fun Modifier.drawHairlineBelow(color: Color = C.hairline) = drawBehind {
    val y = size.height - 0.5f
    drawLine(color, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
}

/** Light pill button (Save, Continue). */
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.height(44.dp).clip(shape).background(if (enabled) C.text else C.raised)
            .semantics { role = Role.Button }
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (enabled) C.bg else C.disabled, fontSize = 14.sp, fontWeight = FontWeight.W600, maxLines = 1) }
}

/** Quiet outlined pill button (Cancel). */
@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = C.text) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.height(44.dp).clip(shape).hairline(shape, Color.White.copy(alpha = 0.14f))
            .semantics { role = Role.Button }
            .clickable(onClick = onClick).padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.W500, maxLines = 1) }
}

/** A problem (network, validation) in one coral-tinted line. */
@Composable
fun ErrorLine(text: String?, modifier: Modifier = Modifier) {
    if (text == null) return
    val shape = RoundedCornerShape(14.dp)
    Text(
        text, fontSize = 13.sp, color = C.text, lineHeight = 18.sp,
        modifier = modifier.fillMaxWidth().clip(shape).background(C.alert.copy(alpha = 0.1f))
            .hairline(shape, C.alert.copy(alpha = 0.35f)).padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

/** Small coloured dot (legends, priority chains). */
@Composable
fun ColorDot(color: Color, size: Dp = 10.dp, shape: Shape = CircleShape) {
    Box(Modifier.size(size).clip(shape).background(color))
}
