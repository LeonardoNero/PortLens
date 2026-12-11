package com.j1939monitor.ui.emulate

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.saveable.rememberSaveable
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
    val learn by vm.learnState.collectAsStateWithLifecycle()
    var bind by remember { mutableStateOf<SwitchDef?>(null) }
    var guarded by remember { mutableStateOf<SwitchDef?>(null) }
    var learnMode by rememberSaveable { mutableStateOf(false) }
    var confirming by remember { mutableStateOf<String?>(null) }
    val learnCard: @Composable () -> Unit = { LearnCard(learn, vm::learnStart, vm::learnCancel, vm::learnSave) }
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
            Spacer(Modifier.height(10.dp))
            learnCard()
        }
        return
    }
    val defs = emu.switches
    val groups = listOf(
        Triple("Engine and aftertreatment", "J1939 standard", defs.filter { it.id in engineIds }),
        Triple("Learned from the truck", "captured frames", defs.filter { it.learnedFrom != null }),
        Triple("School bus body", "watch only", defs.filter { it.id in bodyIds }),
    ).filter { it.third.isNotEmpty() || (learnMode && it.first.startsWith("Learned")) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column {
                Text("Switches · Rocker packs", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Emulating cab switch pack · SA ${emu.sa} · readback above each rocker", color = Palette.TextDim, fontSize = 12.sp)
                Row(Modifier.padding(top = 8.dp).fillMaxWidth().background(Color(0xFF0E1217), RoundedCornerShape(10.dp)).padding(3.dp)) {
                    listOf(false to "Use", true to "Learn & confirm").forEach { (m, label) ->
                        Box(Modifier.weight(1f).background(if (learnMode == m) (if (m) Color(0xFF3A2E12) else Color(0xFF26303A)) else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { learnMode = m }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = if (learnMode == m) (if (m) LearnAmber else Palette.Text) else Palette.TextDim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        if (learnMode) item {
            Text("Tap a rocker to test it and mark it confirmed. A thin grey X means it hasn't been confirmed on this make yet.",
                color = Color(0xFFE6C48A), fontSize = 12.sp)
        }
        if (learnMode) item { learnCard() }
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
                    val pack = Modifier.fillMaxWidth().background(if (learnMode) Color(0xFF1C1B16) else Color(0xFF1A1F25), RoundedCornerShape(14.dp))
                    Column((if (learnMode) pack.dashedBorder(LearnAmber.copy(alpha = 0.6f)) else pack.border(1.dp, Color(0xFF2B333D), RoundedCornerShape(14.dp)))
                        .padding(horizontal = 8.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (list.isEmpty()) Text("Nothing learned yet. Use \"+ Learn a switch\" above.", color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(6.dp))
                        list.chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { d ->
                                    Rocker(d, d.id in emu.on, emu.readback[d.id], Modifier.weight(1f), confirmed = d.blocked || vm.isConfirmed(d, settings),
                                        onTap = {
                                            val on = d.id in emu.on
                                            if (learnMode && !d.blocked) confirming = d.id
                                            else if (d.guard && !on) guarded = d else vm.setSwitch(d.id, !on)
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
        item { Text("Long-press a rocker for its bindings.", color = Palette.TextDim, fontSize = 12.sp) }
    }
    guarded?.let { d ->
        AlertDialog(onDismissRequest = { guarded = null }, title = { Text(d.name) },
            text = { Text("${d.name} is guarded. Hold to send it once.", color = Palette.TextDim) },
            confirmButton = { HoldButton("Hold 1 s to send", 1000, Palette.Red) { vm.setSwitch(d.id, true); guarded = null } },
            dismissButton = { TextButton(onClick = { guarded = null }) { Text("Cancel") } })
    }
    confirming?.let { id -> emu.switches.firstOrNull { it.id == id } }?.let { d ->
        val on = d.id in emu.on
        val rb = emu.readback[d.id]
        val ok = vm.isConfirmed(d, settings)
        AlertDialog(onDismissRequest = { confirming = null }, title = { Text("Confirm ${d.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (ok) "Confirmed on ${vm.currentMake()}." else "Not confirmed on ${vm.currentMake()} yet.", color = if (ok) Ok else Palette.TextDim)
                    Text("Send it, check the truck (or the readback), then mark it.", color = Palette.TextDim, fontSize = 13.sp)
                    Text("Now: ${if (on) "ON" else "OFF"}${rb?.let { " · readback ${it.text}" } ?: ""}", color = Palette.Text, fontFamily = Mono, fontSize = 13.sp)
                    if (d.guard && !on) HoldButton("Hold 1 s to send ${d.name}", 1000, Palette.Red) { vm.setSwitch(d.id, true) }
                    else OutlinedButton(onClick = { vm.setSwitch(d.id, !on) }) { Text(if (on) "Send OFF" else "Send ON", color = Palette.Text) }
                    if (d.learnedFrom != null) TextButton(onClick = { vm.forgetLearned(d); confirming = null }) { Text("Forget this learned switch", color = Palette.Red) }
                }
            },
            confirmButton = { TextButton(onClick = { vm.setConfirmed(d, true); confirming = null }) { Text("It worked ✓", color = Ok) } },
            dismissButton = { TextButton(onClick = { if (ok) vm.setConfirmed(d, false); confirming = null }) { Text(if (ok) "Mark not confirmed" else "Close") } })
    }
    bind?.let { d -> BindSheet(d, emu, armed, settings.safety, gate, emu.readback[d.id]) { bind = null } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Rocker(d: SwitchDef, on: Boolean, rb: Readback?, modifier: Modifier, confirmed: Boolean, onTap: () -> Unit, onLong: () -> Unit) {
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
            Box(Modifier.fillMaxSize().background(if (on) FaceOn else FaceOff, RoundedCornerShape(7.dp)).let { if (confirmed) it else it.unconfirmedMark() }, contentAlignment = Alignment.Center) {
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
