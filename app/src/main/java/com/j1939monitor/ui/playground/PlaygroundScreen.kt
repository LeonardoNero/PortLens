package com.j1939monitor.ui.playground

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.j1939monitor.decode.SaNames
import com.j1939monitor.decode.SpnTable
import com.j1939monitor.playground.CaptureEvent
import com.j1939monitor.playground.LibEntry
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.theme.Palette
import kotlinx.coroutines.launch

private val Mono = FontFamily.Monospace
private fun pgnName(p: Int) = SpnTable.info(p).let { (a, n) -> if (a == "?") "PGN $p" else "$a ($p)" + if (n.isNotEmpty() && a != "PDU1") "" else "" }

/** What a sheet is open on: a captured event or a library entry. */
private sealed interface Target { data class Ev(val e: CaptureEvent) : Target; data class Lib(val e: LibEntry) : Target }

@Composable
fun PlaygroundScreen(vm: BusViewModel, onOpenSafety: () -> Unit, onEmulate: () -> Unit = {}, modifier: Modifier = Modifier) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val armed by vm.armed.collectAsStateWithLifecycle()
    val cap by vm.captureState.collectAsStateWithLifecycle()
    val gate by vm.gateStatus.collectAsStateWithLifecycle()
    val replay by vm.replay.collectAsStateWithLifecycle()
    val lib by vm.libraryEntries.collectAsStateWithLifecycle()
    val libMsg by vm.libMessage.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<Target?>(null) }
    var onlySa by rememberSaveable { mutableStateOf<Int?>(null) }
    var pgnFilter by rememberSaveable { mutableStateOf("") }
    var frozen by remember { mutableStateOf<List<CaptureEvent>?>(null) }
    val shown = (frozen ?: cap.events).filter { e ->
        e.mark != null || ((onlySa == null || e.sa == onlySa) &&
            (pgnFilter.isBlank() || pgnName(e.pgn).contains(pgnFilter.trim(), ignoreCase = true) || e.pgn.toString().contains(pgnFilter.trim())))
    }
    val hits = if (cap.autoFind) com.j1939monitor.playground.ToggleFinder.find(cap.events) else emptyList()
    var confirmReal by remember { mutableStateOf(false) }
    if (confirmReal) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmReal = false },
        title = { Text("Transmit to the real vehicle?") },
        text = { Text("Frames you fire and modules you emulate go onto the truck's bus through the adapter. The parking brake, zero speed, blocklist and hold-to-send still apply.", color = Palette.TextDim) },
        confirmButton = { TextButton(onClick = { vm.setArmed(true); confirmReal = false }) { Text("Arm for this session", color = Palette.Red) } },
        dismissButton = { TextButton(onClick = { confirmReal = false }) { Text("Cancel") } },
    )
    var marks by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { vm.loadLibrary() }
    val make = vm.currentMake()
    val safety = settings.safety
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importLibrary(uri) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { SafetyBanner(safety) }
        item {
            Column(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(12.dp)).clickable(onClick = onEmulate).padding(12.dp)) {
                Text("Emulate a module ›", color = Palette.Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Stand in for a module, run the switch pack, or watch the cluster", color = Palette.TextDim, fontSize = 13.sp)
            }
        }
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Transmit", color = Palette.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                replay != null -> "Off during a replay"
                                armed && gate.realBus -> "Armed: sending to the REAL vehicle"
                                !safety.armRequired -> "Arming not required (lock off)"
                                armed -> "Armed for this session"
                                else -> "Off. Arm to send captured frames"
                            },
                            color = if (armed || !safety.armRequired) Palette.Amber else Palette.TextDim, fontSize = 13.sp,
                        )
                    }
                    if (safety.armRequired) Switch(checked = armed, onCheckedChange = { on -> if (on && gate.realBus) confirmReal = true else vm.setArmed(on) },
                        enabled = replay == null && gate.canSend,
                        colors = SwitchDefaults.colors(checkedTrackColor = Palette.Red))
                }
                val c = gate.ccvs
                Text(
                    buildAnnotatedString {
                        fun part(label: String, ok: Boolean?, need: Boolean) {
                            withStyle(SpanStyle(color = when { !need -> Palette.TextDim; ok == true -> Palette.Green; else -> Palette.Red })) {
                                append(label); append(if (!need) " (off)" else if (ok == true) " ✓" else " ✗")
                            }
                            append("   ")
                        }
                        part("Speed ${c?.speedKmh?.let { "%.0f km/h".format(it) } ?: "unknown"}", c?.speedKmh?.let { it < 1.0 }, safety.needSpeedZero)
                        part("Parking brake ${when (c?.parkBrakeSet) { true -> "set"; false -> "off"; null -> "unknown" }}", c?.parkBrakeSet, safety.needParkBrake)
                        part("1 per second", true, safety.rateLimit)
                    },
                    fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                )
                if (!gate.canSend && replay == null) Text("This data source can't send.", color = Palette.TextDim, fontSize = 12.sp)
                TextButton(onClick = onOpenSafety) { Text("Safety settings") }
            }
        }
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { if (cap.running) vm.stopCapture() else { marks = 0; frozen = null; vm.startCapture() } },
                        colors = ButtonDefaults.buttonColors(containerColor = if (cap.running) Palette.Red else Palette.Accent)) { Text(if (cap.running) "Stop" else "Capture") }
                    if (cap.running && !cap.autoFind) OutlinedButton(onClick = { marks++; vm.markCapture("Mark $marks") }, modifier = Modifier.padding(start = 8.dp)) { Text("Mark") }
                    if (!cap.running) OutlinedButton(onClick = { frozen = null; vm.startCapture(autoFind = true) }, modifier = Modifier.padding(start = 8.dp)) { Text("Auto-find a switch") }
                }
                Text(
                    when {
                        cap.learning -> "Learning the steady traffic… keep everything still for 3 s."
                        cap.autoFind && cap.running -> if (hits.isEmpty()) "Now flip the switch on and off 2 or 3 times." else "Found it. Tap the match to label and save it, or keep flipping to be sure."
                        cap.running -> "Watching for changes. Work a switch or control, then tap Mark."
                        cap.events.isNotEmpty() -> "Capture stopped."
                        else -> "Capture hides steady traffic and lists new messages and changed bytes."
                    },
                    color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        if (cap.autoFind && hits.isNotEmpty()) items(hits.take(3), key = { "h${it.sa}-${it.pgn}-${it.byteIndex}" }) { h ->
            Column(Modifier.fillMaxWidth().background(if (h === hits.first()) Color(0xFF16301F) else Palette.Surface, RoundedCornerShape(10.dp))
                .border(1.dp, if (h === hits.first()) Palette.Green else Palette.Divider, RoundedCornerShape(10.dp))
                .clickable { open = Target.Ev(h.last) }.padding(10.dp)) {
                Text("${if (h === hits.first()) "Best match · " else ""}${SaNames.name(h.sa)} (${h.sa}) · ${pgnName(h.pgn)}", color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("byte ${h.byteIndex + 1} flipped ${h.toggles} times between ${h.values.joinToString(" and ") { "%02X".format(it) }}", color = Palette.TextDim, fontSize = 12.sp, fontFamily = Mono)
            }
        }
        if (cap.events.isNotEmpty() && !cap.autoFind) item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val sas = cap.events.filter { it.mark == null }.map { it.sa }.distinct().sorted()
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(onlySa == null, { onlySa = null }, label = { Text("All modules") })
                    sas.forEach { sa -> FilterChip(onlySa == sa, { onlySa = if (onlySa == sa) null else sa }, label = { Text("${SaNames.name(sa)} ($sa)") }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(pgnFilter, { pgnFilter = it }, label = { Text("PGN filter") }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(onClick = { frozen = if (frozen == null) cap.events else null }) { Text(if (frozen == null) "Pause list" else "Resume (${cap.events.size - (frozen?.size ?: 0)} new)") }
                }
            }
        }
        items(if (cap.autoFind) emptyList() else shown, key = { "e${it.id}" }) { e ->
            if (e.mark != null) {
                Text("—— ${e.mark} · ${vm.timeLabel(e.tUs)} ——", color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            } else EventRow(e, vm.timeLabel(e.tUs)) { open = Target.Ev(e) }
        }
        item {
            Card {
                Text("LIBRARY · $make", color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                val mine = lib.filter { it.make == make }
                if (mine.isEmpty()) Text("No saved messages for this make yet. Tap a captured change to label it.", color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                mine.forEach { e ->
                    Row(Modifier.fillMaxWidth().clickable { open = Target.Lib(e) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(e.name, color = Palette.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(pgnName(e.pgn), color = Palette.TextDim, fontFamily = Mono, fontSize = 12.sp)
                        Text(if (e.confirmed) " ✓" else " ?", color = if (e.confirmed) Palette.Green else Palette.Amber, fontSize = 13.sp)
                    }
                }
                if (lib.size > mine.size) Text("${lib.size - mine.size} entries for other makes.", color = Palette.TextDim, fontSize = 12.sp)
                Row {
                    TextButton(onClick = {
                        scope.launch {
                            val f = vm.exportLibrary()
                            val uri = FileProvider.getUriForFile(ctx, "com.j1939monitor.files", f)
                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/tab-separated-values")
                                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Export library"))
                        }
                    }, enabled = lib.isNotEmpty()) { Text("Export") }
                    TextButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text("Import") }
                }
                libMsg?.let { Text(it, color = Palette.TextDim, fontSize = 12.sp) }
            }
        }
    }

    when (val t = open) {
        is Target.Ev -> FireSheet(vm, make, t.e.pgn, t.e.priority, t.e.sa, t.e.da, t.e.after, t.e.before, t.e.changed, null) { open = null }
        is Target.Lib -> FireSheet(vm, make, t.e.pgn, 6, t.e.sa, 255, t.e.data, null, emptySet(), t.e) { open = null }
        null -> {}
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(12.dp)).padding(12.dp)) { content() }
}

private fun hex(b: ByteArray, changed: Set<Int>) = buildAnnotatedString {
    b.forEachIndexed { i, v ->
        if (i > 0) append(" ")
        withStyle(SpanStyle(color = if (i in changed) Palette.Amber else Palette.Text, fontWeight = if (i in changed) FontWeight.Bold else FontWeight.Normal)) { append("%02X".format(v)) }
    }
}

@Composable
private fun EventRow(e: CaptureEvent, time: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(10.dp)) {
        Row {
            Text(time, color = Palette.TextDim, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.width(70.dp))
            Text("${SaNames.name(e.sa)} (${e.sa}) · ${pgnName(e.pgn)}", color = Palette.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
            if (e.before == null) Text("NEW", color = Palette.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        e.before?.let { Text(hex(it, e.changed), fontFamily = Mono, fontSize = 13.sp, color = Palette.TextDim, modifier = Modifier.padding(top = 2.dp)) }
        Text(hex(e.after, e.changed), fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FireSheet(
    vm: BusViewModel, make: String, pgn: Int, priority: Int, sa: Int, da: Int, data: ByteArray, before: ByteArray?, changed: Set<Int>,
    entry: LibEntry?, onDismiss: () -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var result by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf(entry?.name ?: "") }
    var notes by remember { mutableStateOf(entry?.notes ?: "") }
    var bits by remember { mutableStateOf(entry?.bits ?: changed.sorted().joinToString(", ") { "byte ${it + 1}" }) }
    var confirmed by remember { mutableStateOf(entry?.confirmed ?: false) }
    val fire = { vm.fire(pgn, priority, sa, da, data) { why -> result = why ?: "Sent." } }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Bg) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("${pgnName(pgn)} from ${SaNames.name(sa)} (SA $sa)", color = Palette.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Priority $priority · to ${if (da == 255) "all" else "SA $da"} · ${data.size} bytes", color = Palette.TextDim, fontSize = 12.sp)
            before?.let { Text(hex(it, changed), fontFamily = Mono, fontSize = 14.sp, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp)) }
            Text(hex(data, changed), fontFamily = Mono, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (settings.safety.holdRequired) HoldButton("Hold to send", 1000, Palette.Red, onDone = fire)
                else Button(onClick = fire, colors = ButtonDefaults.buttonColors(containerColor = Palette.Red)) { Text("Send") }
            }
            result?.let { Text(it, color = if (it == "Sent.") Palette.Green else Palette.Red, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
            Text("LABEL · $make", color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp))
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(bits, { bits = it }, label = { Text("Bits that matter") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text("Confirmed", color = Palette.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Switch(confirmed, { confirmed = it }, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Green))
            }
            Row {
                Button(onClick = {
                    vm.saveToLibrary(LibEntry(entry?.make ?: make, pgn, sa, name.trim(), notes.trim(), bits.trim(), data, confirmed), entry); onDismiss()
                }, enabled = name.isNotBlank()) { Text(if (entry == null) "Save to library" else "Save") }
                if (entry != null) TextButton(onClick = { vm.deleteFromLibrary(entry); onDismiss() }) { Text("Delete", color = Palette.Red) }
            }
        }
    }
}
