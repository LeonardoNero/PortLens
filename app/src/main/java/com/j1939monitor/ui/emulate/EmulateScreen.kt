package com.j1939monitor.ui.emulate

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.j1939monitor.emulate.EmuState
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.EmuKind
import com.j1939monitor.ui.EmuUi
import com.j1939monitor.ui.playground.HoldButton
import com.j1939monitor.ui.theme.Palette

private enum class EmuTab(val title: String) { MODULE("Module"), CLUSTER("Cluster"), SWITCHES("Switches") }

/** Module emulation: stand in for a module, run the switch pack, or show the bus as a cluster. */
@Composable
fun EmulateScreen(vm: BusViewModel, onPlayground: () -> Unit, modifier: Modifier = Modifier) {
    var tab by rememberSaveable { mutableStateOf(EmuTab.MODULE) }
    val emu by vm.emuState.collectAsStateWithLifecycle()
    Column(modifier) {
        TabRow(selectedTabIndex = tab.ordinal, containerColor = Palette.Bg, contentColor = Palette.Text,
            indicator = { pos -> TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[tab.ordinal]), color = Palette.Accent) }) {
            EmuTab.entries.forEach { t ->
                Tab(selected = tab == t, onClick = { tab = t }, text = { Text(t.title, color = if (tab == t) Palette.Text else Palette.TextDim) })
            }
        }
        when (tab) {
            EmuTab.MODULE -> ModuleTab(vm, emu, onPlayground, Modifier.weight(1f))
            EmuTab.CLUSTER -> ClusterTab(vm, Modifier.weight(1f))
            EmuTab.SWITCHES -> SwitchesTab(vm, emu, onStart = { tab = EmuTab.MODULE }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
internal fun EmuCard(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(12.dp)).padding(12.dp)) { content() }
}

internal fun stateText(s: EmuState): Pair<String, androidx.compose.ui.graphics.Color> = when (s) {
    EmuState.Idle -> "Not emulating" to Palette.TextDim
    is EmuState.Claiming -> "Claiming the address…" to Palette.Amber
    is EmuState.Running -> "Sending · ${s.sent} frames${if (s.dropped > 0) " · ${s.dropped} blocked" else ""}" to Palette.Amber
    is EmuState.Stopped -> "Stopped: ${s.reason}" to Palette.TextDim
}

@Composable
private fun ModuleTab(vm: BusViewModel, emu: EmuUi, onPlayground: () -> Unit, modifier: Modifier) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val armed by vm.armed.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val recs by vm.recordings.collectAsStateWithLifecycle()
    val gate by vm.gateStatus.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf(EmuKind.PROFILE) }
    var saText by rememberSaveable { mutableStateOf("") }
    var pull by rememberSaveable { mutableStateOf(true) }
    var recName by rememberSaveable { mutableStateOf<String?>(null) }
    val running = emu.state is EmuState.Claiming || emu.state is EmuState.Running
    val needArm = settings.safety.armRequired && !armed
    val sa = saText.toIntOrNull()?.takeIf { it in 0..253 }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            EmuCard {
                val (text, color) = stateText(emu.state)
                Text(emu.label ?: "Emulation", color = Palette.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(text, color = color, fontSize = 13.sp)
                emu.message?.let { Text(it, color = Palette.Red, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
                if (running) {
                    Text("Live shows SA ${emu.sa} tagged PHONE." + if (emu.pulled) " The simulator's own SA ${emu.sa} is pulled." else "",
                        color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    OutlinedButton(onClick = { vm.stopEmulation() }, modifier = Modifier.padding(top = 8.dp)) { Text("Stop", color = Palette.Text) }
                }
            }
        }
        if (!running) {
            if (!gate.canSend) item {
                EmuCard { Text("Nothing can send right now. Connect the adapter (Health shows the link), or use the simulator.", color = Palette.Amber, fontSize = 13.sp) }
            }
            if (needArm) item {
                EmuCard {
                    Text("Transmit isn't armed.", color = Palette.Text, fontSize = 14.sp)
                    Text("Arm it in the Playground ›", color = Palette.Accent, fontSize = 14.sp, modifier = Modifier.clickable(onClick = onPlayground).padding(top = 4.dp))
                }
            }
            item {
                EmuCard {
                    Text("What to send", color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    EmuKind.entries.forEach { k ->
                        Row(Modifier.fillMaxWidth().clickable { kind = k }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = kind == k, onClick = { kind = k }, colors = RadioButtonDefaults.colors(selectedColor = Palette.Accent))
                            Text(k.label, color = Palette.Text, fontSize = 14.sp)
                        }
                    }
                    if (kind == EmuKind.RECORDING) {
                        if (recs.isEmpty()) Text("No recordings yet. Record one on the Recordings screen.", color = Palette.TextDim, fontSize = 13.sp)
                        recs.forEach { r ->
                            Row(Modifier.fillMaxWidth().clickable { recName = r.file.name }, verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = recName == r.file.name, onClick = { recName = r.file.name }, colors = RadioButtonDefaults.colors(selectedColor = Palette.Accent))
                                Text(r.file.name, color = Palette.Text, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            item {
                EmuCard {
                    Text("Source address", color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(saText, { saText = it.filter(Char::isDigit).take(3) }, singleLine = true,
                        placeholder = { Text("0–253", color = Palette.TextDim) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Palette.Accent, unfocusedBorderColor = Palette.Divider,
                            focusedTextColor = Palette.Text, unfocusedTextColor = Palette.Text),
                        modifier = Modifier.padding(vertical = 6.dp))
                    val mods = live?.modules.orEmpty()
                    if (mods.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        mods.forEach { m ->
                            Text("${m.sa} ${m.name}", color = if (saText == m.sa.toString()) Palette.Bg else Palette.Text, fontSize = 12.sp,
                                modifier = Modifier.background(if (saText == m.sa.toString()) Palette.Accent else Palette.Bg, RoundedCornerShape(8.dp))
                                    .clickable { saText = m.sa.toString() }.padding(horizontal = 8.dp, vertical = 6.dp))
                        }
                    }
                    if (gate.realBus) Text("On the truck: unplug the module you're standing in for. If it is still on the bus, the phone gives way to it.",
                        color = Palette.Amber, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    else Row(Modifier.fillMaxWidth().clickable { pull = !pull }.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(pull, { pull = it }, colors = CheckboxDefaults.colors(checkedColor = Palette.Accent))
                        Column {
                            Text("Pull it from the simulator", color = Palette.Text, fontSize = 14.sp)
                            Text("Takes the simulated module off the bus, as if it were missing", color = Palette.TextDim, fontSize = 12.sp)
                        }
                    }
                }
            }
            item {
                val ok = sa != null && gate.canSend && !needArm && (kind != EmuKind.RECORDING || recName != null)
                HoldButton("Hold 1 s to start", 1000, Palette.Red, enabled = ok) {
                    vm.startEmulation(kind, sa!!, recs.firstOrNull { it.file.name == recName }?.file, pull && !gate.realBus)
                }
                Text("The phone claims the address first and backs off if a module answers. It stops if the truck moves, the parking brake is released, or Transmit is disarmed.",
                    color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun ClusterTab(vm: BusViewModel, modifier: Modifier) {
    val view by vm.cluster.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var full by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Text("⛶  Open phone cluster (portrait or landscape)", color = Palette.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth().clickable { full = true }.padding(horizontal = 16.dp, vertical = 12.dp))
        ClusterB(view, settings.usUnits, Modifier.weight(1f))
    }
    if (full) PhoneCluster(vm) { full = false }
}

@Composable
private fun SwitchesTab(vm: BusViewModel, emu: EmuUi, onStart: () -> Unit, modifier: Modifier) {
    SwitchScreen(vm, emu, onStart = onStart, modifier = modifier)
}
