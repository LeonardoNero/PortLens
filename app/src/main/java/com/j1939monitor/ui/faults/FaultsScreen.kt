package com.j1939monitor.ui.faults

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.bus.RequestResult
import com.j1939monitor.model.CodeCard
import com.j1939monitor.model.FaultState
import com.j1939monitor.model.ModuleCodes
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.Placeholder
import com.j1939monitor.ui.theme.Palette

private val Mono = FontFamily.Monospace

@Composable
fun FaultsScreen(state: FaultState?, message: String?, vm: BusViewModel, modifier: Modifier = Modifier) {
    var note by rememberSaveable { mutableStateOf<String?>(null) }
    if (state == null) {
        Placeholder(message ?: "Connecting…", if (message == null) "Waiting for the first frames" else "Choose Simulated vehicle in Settings to see data now.", modifier)
        return
    }
    fun ask(pgn: Int, what: String) {
        note = when (vm.request(pgn)) {
            RequestResult.SENT -> "Asked every module for $what"
            RequestResult.DISABLED -> "Diagnostic requests are off in Settings"
            RequestResult.NO_SOURCE -> "Not connected"
        }
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
        item { LampRow(state.lamps) }
        item {
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { ask(65227, "previous codes") }) { Text("Read previous codes") }
                OutlinedButton(onClick = { ask(65229, "freeze frames") }) { Text("Read freeze frames") }
            }
            note?.let { Text(it, color = Palette.TextDim, fontSize = 12.sp) }
        }
        item { Section("Active · ${state.activeCount}") }
        if (state.active.isEmpty()) item { Empty("No active codes") }
        items(state.active, key = { "a${it.sa}" }) { ModuleBlock(it) }
        item { Section("Previous · ${state.previousCount}") }
        if (state.previous.isEmpty()) item { Empty("None read yet. Tap Read previous codes.") }
        items(state.previous, key = { "p${it.sa}" }) { ModuleBlock(it) }
    }
}

@Composable
private fun LampRow(lamps: Set<String>) {
    Row(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(12.dp)).padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("MIL" to Palette.Amber, "RedStop" to Palette.Red, "Amber" to Palette.Amber, "Protect" to Palette.Amber).forEach { (name, color) ->
            val on = name in lamps
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(12.dp).background(if (on) color else Palette.Divider, CircleShape))
                Text(if (name == "RedStop") "Red stop" else name, color = if (on) Palette.Text else Palette.TextDim, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable private fun Section(t: String) =
    Text(t.uppercase(), color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))

@Composable private fun Empty(t: String) = Text(t, color = Palette.TextDim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 6.dp))

@Composable
private fun ModuleBlock(m: ModuleCodes) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).background(Palette.Surface, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Text("${m.name}  ·  SA ${m.sa}", color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        m.codes.forEach { CodeRow(it) }
    }
}

@Composable
private fun CodeRow(c: CodeCard) {
    var open by rememberSaveable { mutableStateOf(false) }
    val color = when { c.red -> Palette.Red; c.lamp == "none" -> Palette.TextDim; else -> Palette.Amber }
    Column(Modifier.fillMaxWidth().clickable(enabled = c.freeze.isNotEmpty()) { open = !open }.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(8.dp).background(color, CircleShape))
            Text("SPN ${c.spn}  FMI ${c.fmi}", color = Palette.Accent, fontFamily = Mono, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
            Spacer(Modifier.weight(1f))
            Text("count ${c.oc}", color = Palette.TextDim, fontFamily = Mono, fontSize = 12.sp)
        }
        Text(c.desc, color = Palette.Text, fontSize = 14.sp, modifier = Modifier.padding(start = 16.dp, top = 2.dp))
        Text(c.seen + if (c.freeze.isNotEmpty()) (if (open) "  ▲" else "  · freeze frame ▼") else "", color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp))
        if (open) c.freeze.forEach { (k, v) ->
            Row(Modifier.padding(start = 16.dp, top = 2.dp)) {
                Text(k, color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.width(120.dp))
                Text(v, color = Palette.Text, fontFamily = Mono, fontSize = 13.sp)
            }
        }
    }
}
