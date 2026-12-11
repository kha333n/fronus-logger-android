package com.kha333n.fronus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kha333n.fronus.data.SettingOption
import com.kha333n.fronus.data.canonical
import java.util.Locale
import kotlin.math.abs

/** These two get the designed option cards with priority chains; every other option is drawn generically. */
val PRIORITY_KEYS = listOf("output_priority", "charger_priority")

/** App-side names from the contract, used only when the server sends no `labels`. */
private val FALLBACK_NAMES = mapOf(
    "output_priority:sbu" to "Solar, battery, then grid",
    "output_priority:solar_first" to "Solar, then grid",
    "output_priority:utility_first" to "Grid first",
    "charger_priority:solar_only" to "Solar only",
    "charger_priority:solar_first" to "Solar first",
    "charger_priority:solar_and_grid" to "Solar and grid",
    "agm" to "AGM", "flooded" to "Flooded", "user" to "User defined",
    "on" to "On", "off" to "Off", "appliance" to "Appliance", "ups" to "UPS",
)

private class PriorityInfo(val desc: String, val chain: List<Color>)

/** What each priority means, and the order energy sources are used in. */
private val PRIORITY_INFO = mapOf(
    "output_priority:sbu" to PriorityInfo("Runs on the battery at night, grid only when it runs low", listOf(C.sun, C.battery, C.grid)),
    "output_priority:solar_first" to PriorityInfo("Keeps the battery full for outages", listOf(C.sun, C.grid, C.battery)),
    "output_priority:utility_first" to PriorityInfo("Solar and battery only when the grid is down", listOf(C.grid, C.sun, C.battery)),
    "charger_priority:solar_only" to PriorityInfo("Never charges from the grid", listOf(C.sun)),
    "charger_priority:solar_first" to PriorityInfo("Grid charges only when there is no sun", listOf(C.sun, C.grid)),
    "charger_priority:solar_and_grid" to PriorityInfo("Fastest, but buys grid power", listOf(C.sun, C.grid)),
)

/** How a setting value reads: the server's label, else the number with its unit, else a name. */
fun SettingOption.display(value: String): String {
    if (value.isEmpty()) return "–"
    labels[value]?.let { return it }
    if (type == "number") {
        val d = value.toDoubleOrNull() ?: return value
        val n = if (unit == "V") String.format(Locale.US, "%.1f", d) else plainNumber(d)
        return if (unit.isNullOrEmpty()) n else "$n $unit"
    }
    return FALLBACK_NAMES["$key:$value"] ?: FALLBACK_NAMES[value]
        ?: value.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.US) }
}

private fun SettingOption.keys(): List<String> = values.map { canonical(it) }

/** Index of [value] in the allowed list, or of the nearest number when it is not in it. */
private fun SettingOption.indexOf(value: String): Int {
    val keys = keys()
    keys.indexOf(value).takeIf { it >= 0 }?.let { return it }
    val d = value.toDoubleOrNull() ?: return -1
    return keys.indices.minByOrNull { abs((keys[it].toDoubleOrNull() ?: Double.MAX_VALUE) - d) } ?: -1
}

/** "Power the house from" / "Charge the battery from": one card per choice with its priority chain. */
@Composable
fun PrioritySection(option: SettingOption, value: String, changed: Boolean, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (changed) Box(Modifier.padding(end = 6.dp).size(6.dp).clip(CircleShape).background(C.text))
            SectionTitle(option.label)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            option.keys().forEach { v ->
                val on = v == value
                val info = PRIORITY_INFO["${option.key}:$v"]
                val shape = RoundedCornerShape(18.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(if (on) C.raised else C.card)
                        .border(1.5.dp, if (on) C.text else C.hairline, shape)
                        .semantics { role = Role.RadioButton; selected = on }
                        .clickable { onPick(v) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Radio(on)
                    Column(Modifier.weight(1f)) {
                        Text(option.display(v), fontSize = 15.sp, fontWeight = FontWeight.W500)
                        info?.let { Text(it.desc, fontSize = 12.sp, lineHeight = 17.sp, color = C.muted, modifier = Modifier.padding(top = 2.dp)) }
                    }
                    info?.let { Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { it.chain.forEach { c -> ColorDot(c) } } }
                }
            }
        }
        option.help?.let { Text(it, fontSize = 12.sp, color = C.muted, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) }
    }
}

@Composable
private fun Radio(on: Boolean) {
    Box(
        Modifier.size(18.dp).clip(CircleShape)
            .border(if (on) 6.dp else 2.dp, if (on) C.text else C.radioOff, CircleShape),
    )
}

/**
 * Every other inverter setting, drawn from `options` alone: grouped by `group` in the order groups
 * first appear, one card per group. On/off choices are switches, other choices and short number
 * lists are chips, long number lists a stepper with a scrollable list.
 */
@Composable
fun InverterGroups(
    options: List<SettingOption>,
    values: Map<String, String>,
    saved: Map<String, String>,
    onSet: (String, String) -> Unit,
    onOpenList: (SettingOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    val groups = options.filter { it.key !in PRIORITY_KEYS }.groupBy { it.group }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        groups.forEach { (group, items) ->
            Panel(padding = 16.dp) {
                Text(group, fontSize = 13.sp, fontWeight = FontWeight.W500, color = C.muted)
                items.forEachIndexed { i, o ->
                    val v = values[o.key].orEmpty()
                    val changed = v != saved[o.key].orEmpty()
                    Box(Modifier.fillMaxWidth().then(if (i < items.lastIndex) Modifier.drawHairlineBelow() else Modifier)) {
                        SettingRow(o, v, changed, onSet, onOpenList)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(o: SettingOption, v: String, changed: Boolean, onSet: (String, String) -> Unit, onOpenList: (SettingOption) -> Unit) {
    val keys = o.keys()
    when {
        o.isOnOff -> Row(
            Modifier.fillMaxWidth().toggleable(v == "on", role = Role.Switch) { on -> onSet(o.key, if (on) "on" else "off") }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowLabel(o.label, o.help, changed, Modifier.weight(1f).padding(end = 12.dp))
            Toggle(v == "on", onChange = null)
        }
        o.type == "number" && keys.size > 12 -> {
            val i = o.indexOf(v)
            StepperRow(
                o.label, o.help, o.display(v),
                onDown = { if (keys.isNotEmpty()) onSet(o.key, keys[(if (i < 0) 0 else i - 1).coerceIn(keys.indices)]) },
                onUp = { if (keys.isNotEmpty()) onSet(o.key, keys[(if (i < 0) 0 else i + 1).coerceIn(keys.indices)]) },
                changed = changed,
                onValueClick = { onOpenList(o) },
            )
        }
        else -> Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            RowLabel(o.label, o.help, changed)
            FlowRow(
                Modifier.padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                keys.forEach { k -> Chip(o.display(k), on = k == v, onClick = { onSet(o.key, k) }, background = C.bg) }
            }
        }
    }
}

/** Scrollable list of every allowed value, for long number lists. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ValueListSheet(option: SettingOption, current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val keys = option.keys()
    val selected = keys.indexOf(current)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (selected - 3).coerceAtLeast(0))
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.card) {
        Text(option.label, fontSize = 17.sp, fontWeight = FontWeight.W500, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), state = list) {
            itemsIndexed(keys) { _, k ->
                val on = k == current
                Row(
                    Modifier.fillMaxWidth().height(48.dp).clickable { onPick(k) }.padding(horizontal = 20.dp)
                        .semantics { role = Role.RadioButton; this.selected = on },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        option.display(k), fontSize = 16.sp, style = Num, modifier = Modifier.weight(1f),
                        color = if (on) C.text else C.muted, fontWeight = if (on) FontWeight.W600 else FontWeight.W400,
                    )
                    if (on) Icon(Icons.check, null, tint = C.text, modifier = Modifier.size(18.dp))
                }
            }
        }
        Box(Modifier.height(24.dp))
    }
}
