package com.kha333n.fronus.ui

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.data.SettingOption
import com.kha333n.fronus.data.SettingsResponse
import com.kha333n.fronus.data.TariffEntry
import com.kha333n.fronus.data.canonical
import com.kha333n.fronus.data.settingOptions
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ControlValues(
    val gridMode: String = "on",
    val onSoc: Int = 30,
    val solarMargin: Int = 20,
    val switchMin: Int = 10,
    val tariff: String = "",
    val gridLostSoc: Int = 30,     // alert when the grid is lost at or below this battery %
    val lossW: Int = 100,          // the inverter's own draw from the grid
    val inverter: Map<String, String> = emptyMap(),   // inverter setting key → value ("" = not reported yet)
)

/** One unsaved change, as the save bar and the review sheet show it. */
data class Change(val label: String, val from: String, val to: String, val inverter: Boolean)

data class ControlState(
    val saved: ControlValues? = null,
    val edit: ControlValues = ControlValues(),
    val options: List<SettingOption> = emptyList(),
    val currency: String = "PKR",
    val tariffHistory: List<TariffEntry> = emptyList(),
    val tariffFrom: LocalDate? = null,  // start of a new price; null = from now
    val pending: Boolean = false,       // the logger has not confirmed the last change yet
    val sentByMe: Boolean = false,      // this phone sent it: "Sent to the logger"
    val syncedAtMs: Long = 0,
    val busy: Boolean = false,
    val error: String? = null,
) {
    fun changes(): List<Change> {
        val old = saved ?: return emptyList()
        val e = edit
        return buildList {
            if (e.gridMode != old.gridMode) add(Change("Relay", relayName(old.gridMode), relayName(e.gridMode), false))
            if (e.onSoc != old.onSoc) add(Change("Battery reserve", "${old.onSoc}%", "${e.onSoc}%", false))
            if (e.solarMargin != old.solarMargin) add(Change("Solar margin", "${old.solarMargin}%", "${e.solarMargin}%", false))
            if (e.switchMin != old.switchMin) add(Change("Wait between switches", "${old.switchMin} min", "${e.switchMin} min", false))
            if (e.gridLostSoc != old.gridLostSoc) add(Change("Alert at", "${old.gridLostSoc}%", "${e.gridLostSoc}%", false))
            if (e.lossW != old.lossW) add(Change("Own use", "${old.lossW} W", "${e.lossW} W", false))
            if (e.tariff != old.tariff) add(Change("Price", priceText(old.tariff), priceText(e.tariff), false))
            options.forEach { o ->
                val a = old.inverter[o.key].orEmpty()
                val b = e.inverter[o.key].orEmpty()
                if (a != b) add(Change(o.label, o.display(a), o.display(b), true))
            }
        }
    }

    private fun priceText(t: String) = if (t.isBlank()) "–" else "${currencySymbol(currency)} $t"
}

private fun relayName(mode: String) = when (mode) {
    "auto" -> "Auto"
    "on" -> "Grid on"
    "off" -> "Grid off"
    else -> mode
}

class ControlViewModel(app: Application) : AndroidViewModel(app) {
    val c = (app as FronusApp).container
    val state = MutableStateFlow(ControlState())
    val live = c.live.state
    private val poke = Channel<Unit>(Channel.CONFLATED)

    private fun values(r: SettingsResponse, options: List<SettingOption>): ControlValues {
        fun str(k: String) = r.value(k)?.let { canonical(it) }?.takeIf { it.isNotEmpty() }
        fun int(k: String) = str(k)?.toDoubleOrNull()?.toInt()
        return ControlValues(
            gridMode = str("grid_mode") ?: "on",
            onSoc = int("grid_on_soc") ?: 30,
            solarMargin = int("grid_solar_margin") ?: 20,
            switchMin = int("grid_switch_min") ?: 10,
            tariff = r.tariffPerKwh?.let { plainNumber(it) } ?: "",
            gridLostSoc = r.gridLostAlertSoc ?: 30,
            lossW = r.inverterLossW,
            inverter = options.associate { it.key to canonical(r.value(it.key)) },
        )
    }

    /** Loads now and every minute, every 10 s while a change is waiting for the logger. */
    suspend fun run() {
        while (true) {
            load()
            withTimeoutOrNull(if (state.value.pending) 10_000L else 60_000L) { poke.receive() }
        }
    }

    private suspend fun load() {
        runCatching { c.api.settings(c.deviceName()) }
            .onSuccess { r ->
                val options = r.settingOptions()
                val v = values(r, options)
                state.update { s ->
                    s.copy(
                        saved = v, edit = rebase(s.saved, s.edit, v), options = options, currency = r.currency,
                        tariffHistory = r.tariffHistory, pending = r.pending, sentByMe = s.sentByMe && r.pending,
                        syncedAtMs = System.currentTimeMillis(), error = null,
                    )
                }
            }
            .onFailure { e -> state.update { it.copy(error = e.message) } }
    }

    fun edit(f: (ControlValues) -> ControlValues) = state.update { it.copy(edit = f(it.edit)) }

    fun setInverter(key: String, value: String) = edit { it.copy(inverter = it.inverter + (key to value)) }

    fun setTariffFrom(d: LocalDate?) = state.update { it.copy(tariffFrom = d) }

    /**
     * New values from the server while the user may be editing: keep only the
     * fields the user changed, take every other field from the server. Otherwise
     * a stale value would be sent back along with an unrelated change.
     */
    private fun rebase(oldSaved: ControlValues?, edit: ControlValues, fresh: ControlValues): ControlValues {
        if (oldSaved == null) return fresh
        fun <T> pick(mine: T, before: T, server: T) = if (mine != before) mine else server
        return ControlValues(
            gridMode = pick(edit.gridMode, oldSaved.gridMode, fresh.gridMode),
            onSoc = pick(edit.onSoc, oldSaved.onSoc, fresh.onSoc),
            solarMargin = pick(edit.solarMargin, oldSaved.solarMargin, fresh.solarMargin),
            switchMin = pick(edit.switchMin, oldSaved.switchMin, fresh.switchMin),
            tariff = pick(edit.tariff, oldSaved.tariff, fresh.tariff),
            gridLostSoc = pick(edit.gridLostSoc, oldSaved.gridLostSoc, fresh.gridLostSoc),
            lossW = pick(edit.lossW, oldSaved.lossW, fresh.lossW),
            inverter = fresh.inverter.mapValues { (k, server) ->
                pick(edit.inverter[k].orEmpty(), oldSaved.inverter[k].orEmpty(), server)
            },
        )
    }

    /** Sends ONLY the fields the user changed. */
    fun save() = viewModelScope.launch {
        val s = state.value
        val old = s.saved ?: return@launch
        val e = s.edit
        if (e.tariff != old.tariff && e.tariff.toDoubleOrNull() == null) {
            state.update { it.copy(error = "Enter the price as a number") }
            return@launch
        }
        val changes = buildJsonObject {
            if (e.gridMode != old.gridMode) put("grid_mode", e.gridMode)
            if (e.onSoc != old.onSoc) put("grid_on_soc", e.onSoc)
            if (e.solarMargin != old.solarMargin) put("grid_solar_margin", e.solarMargin)
            if (e.switchMin != old.switchMin) put("grid_switch_min", e.switchMin)
            if (e.gridLostSoc != old.gridLostSoc) put("grid_lost_alert_soc", e.gridLostSoc)
            if (e.lossW != old.lossW) put("inverter_loss_w", e.lossW)
            if (e.tariff != old.tariff) {
                put("tariff_per_kwh", e.tariff.toDouble())
                s.tariffFrom?.let { put("tariff_from", it.toString()) }
            }
            s.options.forEach { o ->
                val v = e.inverter[o.key].orEmpty()
                if (v.isNotEmpty() && v != old.inverter[o.key].orEmpty()) {
                    // Send the value exactly as the server listed it (number or text).
                    put(o.key, o.values.firstOrNull { canonical(it) == v } ?: JsonPrimitive(v))
                }
            }
        }
        if (changes.isEmpty()) return@launch
        state.update { it.copy(busy = true, error = null) }
        runCatching { c.api.saveSettings(c.deviceName(), changes) }
            .onSuccess { r ->
                val options = r.settingOptions().ifEmpty { s.options }
                val v = values(r, options)
                state.update {
                    it.copy(
                        saved = v, edit = v, options = options, tariffHistory = r.tariffHistory.ifEmpty { it.tariffHistory },
                        tariffFrom = null, pending = r.pending, sentByMe = r.pending, busy = false,
                        syncedAtMs = System.currentTimeMillis(),
                    )
                }
                poke.trySend(Unit)
            }
            .onFailure { err -> state.update { it.copy(busy = false, error = err.message) } }
    }
}

private enum class Confirm { None, Review, Final }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ControlScreen(vm: ControlViewModel = viewModel()) {
    LaunchedEffect(Unit) { vm.run() }
    val s by vm.state.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val session by vm.c.prefs.session.collectAsStateWithLifecycle(null)
    val e = s.edit
    val changes = s.changes()
    val inverterChanges = changes.filter { it.inverter }
    var confirm by remember { mutableStateOf(Confirm.None) }
    var listFor by remember { mutableStateOf<SettingOption?>(null) }
    var pickDate by remember { mutableStateOf(false) }
    var askSignOut by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Header("Control") {
                when {
                    s.saved == null -> StatusPill("Loading…", C.muted)
                    s.pending -> StatusPill("Waiting for logger", C.muted, blink = true)
                    else -> StatusPill("In sync · ${hhmm(s.syncedAtMs / 1000)}", C.battery)
                }
            }
            if (s.error != null) ErrorLine(s.error, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))

            PRIORITY_KEYS.mapNotNull { k -> s.options.firstOrNull { it.key == k } }.forEach { o ->
                val v = e.inverter[o.key].orEmpty()
                PrioritySection(
                    o, v, changed = v != s.saved?.inverter?.get(o.key).orEmpty(),
                    onPick = { vm.setInverter(o.key, it) }, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp),
                )
            }

            RelayCard(e, live.reading?.soc, live.device?.relayCutsGrid ?: true, live.device?.logger?.relay, vm, Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp))
            MoreCard(s, vm, onPickDate = { pickDate = true }, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))

            // Other inverter settings are set on the inverter itself; this section only
            // appears if the server ever offers more than the two priorities.
            val others = s.options.filter { it.key !in PRIORITY_KEYS }
            if (others.isNotEmpty()) {
                SectionTitle("Inverter settings", Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp))
                Text(
                    "Written to the inverter's memory. Saving asks you twice.",
                    fontSize = 12.sp, color = C.muted, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 10.dp),
                )
                InverterGroups(
                    others, e.inverter, s.saved?.inverter.orEmpty(), vm::setInverter, { listFor = it },
                    Modifier.padding(horizontal = 16.dp),
                )
            }

            Panel(Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Signed in", fontSize = 14.sp, fontWeight = FontWeight.W500)
                        Text(
                            session?.server?.removePrefix("https://")?.removePrefix("http://").orEmpty(),
                            fontSize = 12.sp, color = C.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GhostButton("Sign out", { askSignOut = true })
                }
            }
            BottomClearance(extra = 84.dp)
        }

        // Only while there is something to save or confirm; otherwise it would cover the page.
        if (changes.isNotEmpty() || s.busy || s.pending) {
            SaveBar(
                s, changes,
                onSave = { if (inverterChanges.isNotEmpty()) confirm = Confirm.Review else vm.save() },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    when (confirm) {
        Confirm.Review -> ReviewSheet(
            inverterChanges, changes.filterNot { it.inverter },
            onCancel = { confirm = Confirm.None }, onContinue = { confirm = Confirm.Final },
        )
        Confirm.Final -> FinalConfirm(
            inverterChanges.size, onCancel = { confirm = Confirm.None },
            onApply = { confirm = Confirm.None; vm.save() },
        )
        Confirm.None -> Unit
    }

    listFor?.let { o ->
        ValueListSheet(o, e.inverter[o.key].orEmpty(), onPick = { vm.setInverter(o.key, it); listFor = null }, onDismiss = { listFor = null })
    }

    if (pickDate) {
        val today = LocalDate.now(ZONE)
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = (s.tariffFrom ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(today)
                override fun isSelectableYear(year: Int) = year <= today.year
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                PillButton("Use this date", {
                    val d = picker.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    vm.setTariffFrom(d?.takeIf { it != today })
                    pickDate = false
                }, Modifier.padding(end = 8.dp, bottom = 8.dp))
            },
            dismissButton = { GhostButton("Cancel", { pickDate = false }, Modifier.padding(end = 8.dp, bottom = 8.dp)) },
            colors = DatePickerDefaults.colors(containerColor = C.raised),
        ) { DatePicker(picker, showModeToggle = false) }
    }

    if (askSignOut) {
        AlertDialog(
            onDismissRequest = { askSignOut = false },
            containerColor = C.raised,
            title = { Text("Sign out?", fontSize = 20.sp, fontWeight = FontWeight.W500) },
            text = { Text("Push alerts stop on this phone until you sign in again.", fontSize = 14.sp, color = C.soft) },
            confirmButton = { PillButton("Sign out", { askSignOut = false; vm.c.scope.launch { vm.c.signOut() } }) },
            dismissButton = { GhostButton("Cancel", { askSignOut = false }) },
        )
    }
}

@Composable
private fun RelayCard(e: ControlValues, soc: Double?, wired: Boolean, why: String?, vm: ControlViewModel, modifier: Modifier) {
    Panel(modifier) {
        SectionTitle("Grid relay on the logger")
        Text(
            "Switches the grid wire into the inverter. It does not change the inverter's mode.",
            fontSize = 12.sp, lineHeight = 17.sp, color = C.muted, modifier = Modifier.padding(top = 4.dp),
        )
        if (!wired) Text(
            "Not wired in yet: grid voltage stays when the relay opens, so these settings only switch the logger's output.",
            fontSize = 12.sp, lineHeight = 17.sp, color = C.sun, modifier = Modifier.padding(top = 6.dp),
        )
        Segmented(
            listOf("auto" to "Auto", "on" to "Grid on", "off" to "Grid off"), e.gridMode,
            { m -> vm.edit { it.copy(gridMode = m) } },
            Modifier.padding(top = 12.dp), height = 36.dp, fontSize = 13.sp, background = C.bg, bordered = false,
        )
        if (e.gridMode == "auto") {
            Text(
                "The grid comes in only when the battery is at or below the reserve and solar is below what the house " +
                    "uses. It goes off again once solar is ${e.solarMargin}% above the house, even on a low battery. " +
                    "At least ${e.switchMin} min between switches.",
                fontSize = 12.sp, lineHeight = 17.sp, color = C.soft, modifier = Modifier.padding(top = 12.dp),
            )
            RelayBar(soc, e.onSoc, Modifier.padding(top = 14.dp))
            BoxWithConstraints(Modifier.fillMaxWidth().height(18.dp).padding(top = 4.dp)) {
                Text(
                    "${e.onSoc}", fontSize = 11.sp, color = C.muted, style = Num, textAlign = TextAlign.Center,
                    modifier = Modifier.offset(x = maxWidth * (e.onSoc / 100f) - 12.dp).width(24.dp),
                )
                if (soc != null) Text("now ${pct(soc)}", fontSize = 11.sp, color = C.muted, style = Num, modifier = Modifier.align(Alignment.TopEnd))
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BoxStepper(
                    "Battery reserve", "${e.onSoc}%",
                    { vm.edit { it.copy(onSoc = (it.onSoc - 5).coerceIn(5, 95)) } },
                    { vm.edit { it.copy(onSoc = (it.onSoc + 5).coerceIn(5, 95)) } },
                    Modifier.weight(1f),
                )
                BoxStepper(
                    "Solar margin", "${e.solarMargin}%",
                    { vm.edit { it.copy(solarMargin = (it.solarMargin - 5).coerceIn(0, 200)) } },
                    { vm.edit { it.copy(solarMargin = (it.solarMargin + 5).coerceIn(0, 200)) } },
                    Modifier.weight(1f),
                )
            }
            BoxStepper(
                "Wait between switches", "${e.switchMin} min",
                { vm.edit { it.copy(switchMin = (if (it.switchMin <= 5) it.switchMin - 1 else it.switchMin - 5).coerceIn(1, 60)) } },
                { vm.edit { it.copy(switchMin = (if (it.switchMin < 5) it.switchMin + 1 else it.switchMin + 5).coerceIn(1, 60)) } },
                Modifier.fillMaxWidth().padding(top = 10.dp),
            )
        }
        if (why != null) Text(
            "Now: $why", fontSize = 12.sp, lineHeight = 17.sp, color = C.muted, style = Num, modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/** Battery bar with the reserve (where the grid may come in) striped and the current charge filled in. */
@Composable
private fun RelayBar(soc: Double?, reserve: Int, modifier: Modifier) {
    Canvas(
        modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(8.dp))
            .semantics { contentDescription = "Battery now ${soc?.let { pct(it) } ?: "unknown"}; grid only at or below $reserve%" },
    ) {
        drawRect(C.track)
        if (soc != null) drawRect(C.battery.copy(alpha = 0.85f), size = Size(size.width * (soc / 100f).toFloat().coerceIn(0f, 1f), size.height))
        val l = 0f
        val r = size.width * reserve / 100f
        clipRect(left = l, right = r) {
            drawRect(C.grid.copy(alpha = 0.2f), Offset(l, 0f), Size(r - l, size.height))
            // 45° stripes, 4 dp thick every 8 dp across (like the design's 135° repeating gradient).
            val step = 8.dp.toPx() * 1.414f
            var x = l - size.height
            while (x < r) {
                drawLine(C.grid.copy(alpha = 0.55f), Offset(x, size.height), Offset(x + size.height, 0f), 4.dp.toPx())
                x += step
            }
        }
    }
}

@Composable
private fun MoreCard(s: ControlState, vm: ControlViewModel, onPickDate: () -> Unit, modifier: Modifier) {
    val e = s.edit
    Panel(modifier, padding = 16.dp) {
        StepperRow(
            "Grid-loss alert", "Grid off, battery at or below this, and solar short of the house", "${e.gridLostSoc}%",
            { vm.edit { it.copy(gridLostSoc = (it.gridLostSoc - 5).coerceIn(5, 95)) } },
            { vm.edit { it.copy(gridLostSoc = (it.gridLostSoc + 5).coerceIn(5, 95)) } },
            Modifier.drawHairlineBelow(), changed = e.gridLostSoc != s.saved?.gridLostSoc,
        )
        StepperRow(
            "Inverter own use", "Its own draw while on grid, counted as grid use", "${e.lossW} W",
            { vm.edit { it.copy(lossW = (it.lossW - 10).coerceIn(0, 500)) } },
            { vm.edit { it.copy(lossW = (it.lossW + 10).coerceIn(0, 500)) } },
            Modifier.drawHairlineBelow(), changed = e.lossW != s.saved?.lossW,
        )
        val priceChanged = s.saved != null && e.tariff != s.saved.tariff
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RowLabel("Electricity price", "Past days keep their old price", priceChanged, Modifier.weight(1f).padding(end = 12.dp))
            val shape = RoundedCornerShape(12.dp)
            Row(
                Modifier.height(44.dp).clip(shape).background(C.bg).border(1.dp, Color.White.copy(alpha = 0.12f), shape).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(currencySymbol(s.currency), fontSize = 14.sp, color = C.muted)
                BasicTextField(
                    e.tariff, { v -> vm.edit { it.copy(tariff = v.filter { ch -> ch.isDigit() || ch == '.' }.take(7)) } },
                    singleLine = true,
                    textStyle = TextStyle(color = C.text, fontSize = 16.sp, fontWeight = FontWeight.W500, fontFamily = Geist, fontFeatureSettings = "tnum"),
                    cursorBrush = SolidColor(C.text),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.width(52.dp).semantics { contentDescription = "Price per kWh" },
                )
                Text("/kWh", fontSize = 12.sp, color = C.muted)
            }
        }
        if (priceChanged) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("New price applies from", fontSize = 13.sp, color = C.muted, modifier = Modifier.weight(1f))
                Chip(
                    s.tariffFrom?.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)) ?: "Today",
                    on = false, onClick = onPickDate, background = C.bg,
                )
                if (s.tariffFrom != null) {
                    Box(
                        Modifier.padding(start = 6.dp).size(36.dp).clip(RoundedCornerShape(18.dp)).clickable { vm.setTariffFrom(null) }
                            .semantics { contentDescription = "Apply from today" },
                        contentAlignment = Alignment.Center,
                    ) { Text("×", fontSize = 18.sp, color = C.muted) }
                }
            }
        }
        if (s.tariffHistory.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).drawHairlineAbove().padding(top = 10.dp)) {
                Text("Price history", fontSize = 12.sp, color = C.muted)
                val history = s.tariffHistory.sortedByDescending { it.fromDate() ?: LocalDate.MIN }
                history.take(4).forEach { t ->
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(price(t.ratePerKwh, t.currency ?: s.currency) + " /kWh", fontSize = 13.sp, style = Num, modifier = Modifier.weight(1f))
                        val from = t.fromDate()
                        val fromText = when {
                            from == null -> ""
                            from.year < 2000 -> "from the start"   // the first price, entered before any history
                            else -> "from " + from.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US))
                        }
                        Text(fromText, fontSize = 13.sp, color = C.muted, style = Num)
                    }
                }
                if (history.size > 4) Text("and ${history.size - 4} earlier", fontSize = 12.sp, color = C.muted, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

private fun Modifier.drawHairlineAbove() = drawBehind {
    drawLine(C.hairline, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
}

/** Unix seconds, "YYYY-MM-DD" or an ISO date-time, whichever the server sends. */
private fun TariffEntry.fromDate(): LocalDate? {
    val p = effectiveFrom as? JsonPrimitive ?: return null
    p.longOrNull?.let { return dateOf(it) }
    val text = p.contentOrNull ?: return null
    return runCatching { LocalDate.parse(text.take(10)) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(text).atZoneSameInstant(ZONE).toLocalDate() }.getOrNull()
}

@Composable
private fun SaveBar(s: ControlState, changes: List<Change>, onSave: () -> Unit, modifier: Modifier) {
    val dirty = changes.isNotEmpty()
    val shape = RoundedCornerShape(22.dp)
    val title = when {
        s.busy -> "Saving…"
        dirty -> if (changes.size == 1) "1 change" else "${changes.size} changes"
        s.pending && s.sentByMe -> "Sent to the logger"
        s.pending -> "Waiting for the logger"
        else -> "No changes"
    }
    val text = when {
        dirty -> changes.joinToString(", ") { "${it.label} ${it.from} → ${it.to}" }
        s.pending -> "Applies with its next upload, within 10 s"
        else -> "Only what you change is sent"
    }
    Row(
        modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 94.dp).fillMaxWidth()
            .clip(shape).background(C.raised)
            .border(1.dp, if (dirty) C.text.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.07f), shape)
            .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f).padding(vertical = if (dirty) 0.dp else 3.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.W500)
            Text(text, fontSize = 12.sp, color = C.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp), style = Num)
        }
        if (dirty) PillButton(if (s.busy) "Saving…" else "Save", onSave, enabled = !s.busy)
    }
}

/** First step for inverter changes: every change listed, with what writing them means. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewSheet(inverter: List<Change>, others: List<Change>, onCancel: () -> Unit, onContinue: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onCancel, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.card) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            Text("Check the inverter changes", fontSize = 20.sp, fontWeight = FontWeight.W500)
            val shape = RoundedCornerShape(14.dp)
            Row(
                Modifier.padding(top = 12.dp).fillMaxWidth().clip(shape).background(C.alert.copy(alpha = 0.1f))
                    .border(1.dp, C.alert.copy(alpha = 0.35f), shape).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.warning, null, tint = C.alert, modifier = Modifier.size(18.dp))
                Text(
                    "These are written to the inverter's memory. They change how it charges the battery and powers the house, and stay until changed again.",
                    fontSize = 13.sp, lineHeight = 18.sp, color = C.soft,
                )
            }
            Column(Modifier.padding(top = 14.dp)) {
                inverter.forEachIndexed { i, ch ->
                    Row(
                        Modifier.fillMaxWidth().then(if (i < inverter.lastIndex) Modifier.drawHairlineBelow() else Modifier).padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(ch.label, fontSize = 13.sp, color = C.muted, modifier = Modifier.weight(1f).padding(end = 12.dp))
                        Text("${ch.from} → ${ch.to}", fontSize = 14.sp, fontWeight = FontWeight.W500, style = Num, textAlign = TextAlign.End)
                    }
                }
            }
            if (others.isNotEmpty()) {
                Text(
                    "Also saved: " + others.joinToString(", ") { "${it.label} ${it.from} → ${it.to}" },
                    fontSize = 12.sp, color = C.muted, modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("Cancel", onCancel, Modifier.weight(1f))
                PillButton("Continue", onContinue, Modifier.weight(1f))
            }
        }
    }
}

/** Second, separate step: Apply stays disabled until "I understand" is ticked. */
@Composable
private fun FinalConfirm(count: Int, onCancel: () -> Unit, onApply: () -> Unit) {
    var understood by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = C.raised,
        title = { Text(if (count == 1) "Apply 1 change to the inverter?" else "Apply $count changes to the inverter?", fontSize = 20.sp, fontWeight = FontWeight.W500) },
        text = {
            Column {
                Text("The logger sends them to the inverter with its next upload, within about 10 seconds.", fontSize = 14.sp, lineHeight = 20.sp, color = C.soft)
                Row(
                    Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Checkbox) { understood = !understood }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val box = RoundedCornerShape(6.dp)
                    Box(
                        Modifier.size(22.dp).clip(box).background(if (understood) C.text else Color.Transparent)
                            .border(2.dp, if (understood) C.text else C.radioOff, box),
                        contentAlignment = Alignment.Center,
                    ) { if (understood) Icon(Icons.check, null, tint = C.bg, modifier = Modifier.size(16.dp)) }
                    Text("I understand this changes the inverter's settings", fontSize = 14.sp)
                }
            }
        },
        confirmButton = { PillButton("Apply", onApply, enabled = understood) },
        dismissButton = { GhostButton("Cancel", onCancel) },
    )
}
