package com.kha333n.fronus.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kha333n.fronus.FronusApp
import com.kha333n.fronus.data.SettingsResponse
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class ControlValues(
    val gridMode: String = "on",
    val onSoc: Int = 30,
    val offSoc: Int = 80,
    val outputPriority: Int = 2,
    val chargerPriority: Int = 2,
    val tariff: String = "",
    val gridLostSoc: Int = 30,     // alert when the grid is lost at or below this battery %
    val lossW: Int = 100,          // the inverter's own draw from the grid
)

data class ControlState(
    val saved: ControlValues? = null,
    val edit: ControlValues = ControlValues(),
    val pending: Boolean = false,       // the logger has not confirmed the last change yet
    val busy: Boolean = false,
    val error: String? = null,
)

class ControlViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as FronusApp).container
    val state = MutableStateFlow(ControlState())

    private fun JsonObject?.int(k: String) = this?.get(k)?.jsonPrimitive?.intOrNull
    private fun JsonObject?.str(k: String) = this?.get(k)?.jsonPrimitive?.contentOrNull

    private fun values(r: SettingsResponse): ControlValues {
        val d = r.desired ?: r.reported
        return ControlValues(
            gridMode = d.str("grid_mode") ?: "on",
            onSoc = d.int("grid_on_soc") ?: 30,
            offSoc = d.int("grid_off_soc") ?: 80,
            outputPriority = d.int("output_priority") ?: 2,
            chargerPriority = d.int("charger_priority") ?: 2,
            tariff = r.tariffPerKwh?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "",
            gridLostSoc = r.gridLostAlertSoc ?: 30,
            lossW = r.inverterLossW,
        )
    }

    /** Loads now, then re-checks every 10 s while a change is waiting for the logger. */
    suspend fun run() {
        while (true) {
            runCatching { c.api.settings(c.deviceName()) }
                .onSuccess { r ->
                    val v = values(r)
                    state.update { s -> s.copy(saved = v, edit = rebase(s.saved, s.edit, v), pending = r.pending, error = null) }
                }
                .onFailure { e -> state.update { it.copy(error = e.message) } }
            delay(if (state.value.pending) 10_000 else 60_000)
        }
    }

    fun edit(f: (ControlValues) -> ControlValues) = state.update { it.copy(edit = f(it.edit)) }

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
            offSoc = pick(edit.offSoc, oldSaved.offSoc, fresh.offSoc),
            outputPriority = pick(edit.outputPriority, oldSaved.outputPriority, fresh.outputPriority),
            chargerPriority = pick(edit.chargerPriority, oldSaved.chargerPriority, fresh.chargerPriority),
            tariff = pick(edit.tariff, oldSaved.tariff, fresh.tariff),
            gridLostSoc = pick(edit.gridLostSoc, oldSaved.gridLostSoc, fresh.gridLostSoc),
            lossW = pick(edit.lossW, oldSaved.lossW, fresh.lossW),
        )
    }

    fun save() = viewModelScope.launch {
        val s = state.value
        val old = s.saved ?: return@launch
        val e = s.edit
        val changes = buildJsonObject {
            if (e.gridMode != old.gridMode) put("grid_mode", e.gridMode)
            if (e.onSoc != old.onSoc) put("grid_on_soc", e.onSoc)
            if (e.offSoc != old.offSoc) put("grid_off_soc", e.offSoc)
            if (e.outputPriority != old.outputPriority) put("output_priority", e.outputPriority)
            if (e.chargerPriority != old.chargerPriority) put("charger_priority", e.chargerPriority)
            if (e.tariff != old.tariff) e.tariff.toDoubleOrNull()?.let { put("tariff_per_kwh", it) }
            if (e.gridLostSoc != old.gridLostSoc) put("grid_lost_alert_soc", e.gridLostSoc)
            if (e.lossW != old.lossW) put("inverter_loss_w", e.lossW)
        }
        if (changes.isEmpty()) return@launch
        state.update { it.copy(busy = true, error = null) }
        runCatching { c.api.saveSettings(c.deviceName(), changes) }
            .onSuccess { r -> state.update { it.copy(saved = values(r), edit = values(r), pending = r.pending, busy = false) } }
            .onFailure { err -> state.update { it.copy(busy = false, error = err.message) } }
    }
}

@Composable
fun ControlScreen(vm: ControlViewModel = viewModel()) {
    LaunchedEffect(Unit) { vm.run() }
    val s by vm.state.collectAsStateWithLifecycle()
    val e = s.edit
    val dirty = s.saved != null && s.edit != s.saved

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle("Control", Modifier.weight(1f))
            Text(
                when {
                    dirty -> "Not saved yet"
                    s.pending -> "Sending to logger…"
                    s.saved != null -> "Synced with logger"
                    else -> "Loading…"
                },
                color = if (dirty || s.pending) C.solar else C.muted, fontSize = 12.sp,
            )
        }
        ErrorLine(s.error)

        Card {
            Text("Grid relay", color = C.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Switches the logger's relay on the grid input. It does not change the inverter's own mode.",
                color = C.muted, fontSize = 12.sp, lineHeight = 17.sp,
            )
            val modes = mapOf("auto" to "Auto (%)", "on" to "Grid on", "off" to "Grid off")
            Segmented(modes.values.toList(), modes[e.gridMode] ?: "Grid on", { label ->
                vm.edit { it.copy(gridMode = modes.entries.first { m -> m.value == label }.key) }
            }, Modifier.fillMaxWidth(), bg = C.bg)
            if (e.gridMode == "auto") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Stepper("Grid on at or below", e.onSoc, Modifier.weight(1f),
                        { vm.edit { it.copy(onSoc = (it.onSoc - 5).coerceIn(5, it.offSoc - 5)) } },
                        { vm.edit { it.copy(onSoc = (it.onSoc + 5).coerceIn(5, it.offSoc - 5)) } })
                    Stepper("Grid off at or above", e.offSoc, Modifier.weight(1f),
                        { vm.edit { it.copy(offSoc = (it.offSoc - 5).coerceIn(it.onSoc + 5, 100)) } },
                        { vm.edit { it.copy(offSoc = (it.offSoc + 5).coerceIn(it.onSoc + 5, 100)) } })
                }
            }
        }

        Card {
            Text("Inverter", color = C.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("Output priority", color = C.muted, fontSize = 12.sp)
            Choice(listOf("Utility first", "Solar first", "SBU"), e.outputPriority) { i -> vm.edit { it.copy(outputPriority = i) } }
            Text("Charger priority", color = C.muted, fontSize = 12.sp)
            Choice(listOf("Utility", "Solar", "Solar + utility", "Solar only"), e.chargerPriority) { i -> vm.edit { it.copy(chargerPriority = i) } }
            Text("Saved in the inverter's memory: change only when needed.", color = C.faint, fontSize = 11.sp)
        }

        Card {
            Text("Grid loss alert", color = C.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "A grid cut alone is only logged. You get an alert when the grid is lost and the battery is at or below:",
                color = C.muted, fontSize = 12.sp, lineHeight = 17.sp,
            )
            Stepper("Battery at or below", e.gridLostSoc, Modifier.fillMaxWidth(),
                { vm.edit { it.copy(gridLostSoc = (it.gridLostSoc - 5).coerceIn(5, 95)) } },
                { vm.edit { it.copy(gridLostSoc = (it.gridLostSoc + 5).coerceIn(5, 95)) } })
        }

        Card {
            Text("Inverter own use", color = C.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "What the inverter draws from the grid for itself while the grid is connected. Added to the grid estimate and savings.",
                color = C.muted, fontSize = 12.sp, lineHeight = 17.sp,
            )
            Stepper("Watts", e.lossW, Modifier.fillMaxWidth(),
                { vm.edit { it.copy(lossW = (it.lossW - 10).coerceIn(0, 500)) } },
                { vm.edit { it.copy(lossW = (it.lossW + 10).coerceIn(0, 500)) } }, unit = " W")
        }

        Card {
            Text("Electricity price", color = C.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                e.tariff, { v -> vm.edit { it.copy(tariff = v.filter { ch -> ch.isDigit() || ch == '.' }.take(7)) } },
                label = { Text("Rs per unit (kWh)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = C.solar, unfocusedBorderColor = C.edge, focusedLabelColor = C.solar,
                    unfocusedLabelColor = C.muted, cursorColor = C.solar, focusedTextColor = C.text, unfocusedTextColor = C.text,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Button(
            onClick = { vm.save() }, enabled = dirty && !s.busy,
            shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = C.solar),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (s.busy) "Saving…" else "Save settings", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        Box(Modifier.height(12.dp))
    }
}

@Composable
private fun Stepper(label: String, value: Int, modifier: Modifier, onDown: () -> Unit, onUp: () -> Unit, unit: String = "%") {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(C.bg).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = C.muted, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepButton("−", "Lower $label", onDown)
            Text("$value$unit", color = C.text, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            StepButton("+", "Raise $label", onUp)
        }
    }
}

@Composable
private fun StepButton(text: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(C.line)
            .clickable(onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = C.text, fontSize = 20.sp) }
}

/** A row of options, one selected (index). */
@Composable
private fun Choice(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pair.forEachIndexed { col, label ->
                    val i = row * 2 + col
                    val on = i == selected
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (on) C.solar else C.bg).clickable { onSelect(i) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = if (on) Color(0xFF1A1204) else C.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}
