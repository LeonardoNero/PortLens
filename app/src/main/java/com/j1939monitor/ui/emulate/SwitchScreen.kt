package com.j1939monitor.ui.emulate

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.j1939monitor.emulate.EmuState
import com.j1939monitor.emulate.ReadState
import com.j1939monitor.emulate.Readback
import com.j1939monitor.emulate.SwitchDef
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.EmuKind
import com.j1939monitor.ui.EmuUi
import com.j1939monitor.ui.playground.HoldButton
import com.j1939monitor.ui.theme.Palette

private val Mono = FontFamily.Monospace
private val FaceOn = Brush.verticalGradient(listOf(Color(0xFF0F1318), Color(0xFF1F262E), Color(0xFF39424D), Color(0xFF4B5561)))
private val FaceOff = Brush.verticalGradient(listOf(Color(0xFF4B5561), Color(0xFF39424D), Color(0xFF1F262E), Color(0xFF0F1318)))
private val Ok = Color(0xFF7CF0B0)
private val Led = Color(0xFF3DDC84)
private val Warn = Color(0xFFFFB020)
private val Dim = Color(0xFF8794A1)

private val engineIds = listOf("regen_inhibit", "force_regen", "pto", "read_faults")
private val bodyIds = listOf("stop_arm", "crossing_arm", "entry_door")

internal fun bindText(d: SwitchDef): String = when {
    d.blocked -> "moving part\nblocked"
    d.requestPgn != null -> "Request 59904\nPGN ${d.requestPgn} · no confirm"
    d.learnedFrom != null -> "captured frame\nPGN ${d.learnedFrom.pgn}"
    d.tx != null -> "PGN ${d.tx.pgn}\nbits ${d.tx.startBit}–${d.tx.startBit + d.tx.len - 1}"
    else -> ""
}

/** Rocker packs (mockup SwitchA): readback above each rocker, LED on the rocker, long-press for its bindings. */
@Composable
fun SwitchScreen(vm: BusViewModel, emu: EmuUi, onStart: () -> Unit, modifier: Modifier = Modifier) {
    val armed by vm.armed.collectAsStateWithLifecycle()
    val gate by vm.gateStatus.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var bind by remember { mutableStateOf<SwitchDef?>(null) }
    var guarded by remember { mutableStateOf<SwitchDef?>(null) }
    val running = emu.kind == EmuKind.SWITCHES && (emu.state is EmuState.Running || emu.state is EmuState.Claiming)
    if (!running) {
        Column(modifier.fillMaxSize().padding(12.dp)) {
            EmuCard {
                Text("Switch panel isn't running", color = Palette.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (emu.kind == EmuKind.SWITCHES && emu.state is EmuState.Stopped) stateText(emu.state).let { (t, c) -> Text(t, color = Palette.Amber, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
                Text("Start it on the Module tab: pick Switch panel and an address (for example 33, the body controller), then hold Start.",
                    color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                OutlinedButton(onClick = onStart) { Text("Go to Module", color = Palette.Text) }
            }
        }
        return
    }
    val defs = emu.switches
    val groups = listOf(
        Triple("Engine and aftertreatment", "J1939 standard", defs.filter { it.id in engineIds }),
        Triple("Learned from the Library", "captured frames", defs.filter { it.learnedFrom != null }),
        Triple("School bus body", "watch only", defs.filter { it.id in bodyIds }),
    ).filter { it.third.isNotEmpty() }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column {
                Text("Switches · Rocker packs", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Emulating cab switch pack · SA ${emu.sa} · readback above each rocker", color = Palette.TextDim, fontSize = 12.sp)
            }
        }
        item {
            val c = gate.ccvs
            Row(Modifier.fillMaxWidth().background(Color(0xFF2A1D0A), RoundedCornerShape(12.dp)).border(1.dp, Color(0xFF6B4A12), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (armed || !settings.safety.armRequired) "TX ARMED this session" else "TX not armed", color = Warn, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("speed ${c?.speedKmh?.let { "%.0f".format(it) } ?: "?"} · park ${when (c?.parkBrakeSet) { true -> "set"; false -> "off"; null -> "?" }}",
                    color = Color(0xFFE6C48A), fontSize = 11.sp, fontFamily = Mono)
            }
        }
        groups.forEach { (title, note, list) ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                        Text(title, color = Color(0xFFC9D4DE), fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(note, color = Palette.TextDim, fontSize = 11.sp)
                    }
                    Column(Modifier.fillMaxWidth().background(Color(0xFF1A1F25), RoundedCornerShape(14.dp)).border(1.dp, Color(0xFF2B333D), RoundedCornerShape(14.dp))
                        .padding(horizontal = 8.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        list.chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { d ->
                                    Rocker(d, d.id in emu.on, emu.readback[d.id], Modifier.weight(1f),
                                        onTap = {
                                            val on = d.id in emu.on
                                            if (d.guard && !on) guarded = d else vm.setSwitch(d.id, !on)
                                        },
                                        onLong = { bind = d })
                                }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
        item { Text("Long-press a rocker for its bindings. Regen bit positions are unverified until the readback confirms them.", color = Palette.TextDim, fontSize = 12.sp) }
    }
    guarded?.let { d ->
        AlertDialog(onDismissRequest = { guarded = null }, title = { Text(d.name) },
            text = { Text("${d.name} is guarded. Hold to send it once.", color = Palette.TextDim) },
            confirmButton = { HoldButton("Hold 1 s to send", 1000, Palette.Red) { vm.setSwitch(d.id, true); guarded = null } },
            dismissButton = { TextButton(onClick = { guarded = null }) { Text("Cancel") } })
    }
    bind?.let { d -> BindSheet(d, emu, armed, settings.safety, gate, emu.readback[d.id]) { bind = null } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Rocker(d: SwitchDef, on: Boolean, rb: Readback?, modifier: Modifier, onTap: () -> Unit, onLong: () -> Unit) {
    val state = rb?.state ?: if (on) ReadState.UNKNOWN else ReadState.OFF
    val rbColor = when {
        d.blocked -> Dim
        state == ReadState.ON_OK && on -> Ok
        state == ReadState.MISMATCH || (on && state == ReadState.UNKNOWN) -> Warn
        else -> Dim
    }
    val rbText = when {
        d.blocked -> rb?.text?.uppercase() ?: "WATCH"
        state == ReadState.ON_OK && on -> "${rb?.text?.uppercase() ?: "ON"} ✓"
        state == ReadState.MISMATCH -> "${rb?.text?.uppercase()} ⚠"
        on -> rb?.text?.uppercase() ?: "SENT"
        else -> "OFF"
    }
    val led = when { !on -> Color(0xFF1C242D); state == ReadState.ON_OK || d.readback == null -> Led; else -> Warn }
    Column(modifier.alpha(if (d.blocked) 0.55f else 1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().height(20.dp).background(Color(0xFF05080B), RoundedCornerShape(5.dp)).border(1.dp, Palette.Divider, RoundedCornerShape(5.dp)),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(5.dp).background(rbColor, CircleShape))
            Text(" $rbText", color = rbColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, maxLines = 1)
        }
        Box(Modifier.fillMaxWidth().height(56.dp).background(Color(0xFF0A0D11), RoundedCornerShape(10.dp))
            .border(1.dp, if (d.guard) Color(0xFFB3392F) else Color(0xFF2B333D), RoundedCornerShape(10.dp))
            .semantics { contentDescription = d.name }
            .combinedClickable(enabled = true, onClick = { if (!d.blocked) onTap() }, onLongClick = onLong).padding(4.dp)) {
            Box(Modifier.fillMaxSize().background(if (on) FaceOn else FaceOff, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
                IsoIcon(d.icon, when { d.blocked -> Color(0xFF5A6672); on && led == Led -> Led; on -> Warn; else -> Color(0xFFC9D4DE) }, 26.dp)
            }
            Box(Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 4.dp).size(6.dp).background(led, CircleShape))
            val tag = when { d.blocked -> "BLOCKED"; d.guard -> "GUARD"; d.momentary -> "MOM"; else -> "" }
            if (tag.isNotEmpty()) Text(tag, color = if (d.guard && !d.blocked) Color(0xFFFF6B5E) else Palette.TextDim, fontSize = 8.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 2.dp))
        }
        Text(d.name, color = Palette.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(bindText(d), color = Dim, fontSize = 9.sp, fontFamily = Mono, textAlign = TextAlign.Center, lineHeight = 12.sp)
    }
}
