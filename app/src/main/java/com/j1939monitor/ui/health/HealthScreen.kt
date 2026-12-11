package com.j1939monitor.ui.health

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.j1939monitor.model.HealthState
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.Placeholder
import com.j1939monitor.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Mono = FontFamily.Monospace

/** One indicator: grey until it fires, red with count and last time; [good] shows green for live good states. */
private data class Indicator(val name: String, val count: Int, val last: String?, val good: Boolean = false, val note: String? = null, val onTap: (() -> Unit)? = null)

@Composable
fun HealthScreen(vm: BusViewModel, message: String?, onShowLog: (String) -> Unit, modifier: Modifier = Modifier) {
    val state by vm.health.collectAsStateWithLifecycle()
    val logging by vm.logging.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val adapterSt by vm.adapterStatus.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    val h = state
    if (h == null) {
        Placeholder(message ?: "Connecting…", if (message == null) "Waiting for the first frames" else "Choose Simulated vehicle in Settings to see data now.", modifier)
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { nowMs = System.currentTimeMillis(); delay(1000) } }
    fun share() = scope.launch {
        val files = vm.logFiles()
        if (files.isEmpty()) return@launch
        val uris = ArrayList(files.map { FileProvider.getUriForFile(context, "com.j1939monitor.files", it) })
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).setType("text/plain").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share J1939 logs"))
    }
    val adapterOnly = "Needs the adapter"
    val last = { l: List<com.j1939monitor.model.AddressEvent> -> l.lastOrNull()?.let { vm.timeLabel(it.tUs) } }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Logging", color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        val sub = when {
                            logging.running -> "${elapsed(nowMs - logging.startedMs)} · ${logging.files} files · ${mb(logging.bytes)}"
                            logging.error != null -> logging.error!!
                            else -> "Off"
                        }
                        Text(sub, color = if (logging.error != null && !logging.running) Palette.Amber else Palette.TextDim, fontSize = 12.sp, fontFamily = Mono)
                    }
                    OutlinedButton(onClick = { share() }, modifier = Modifier.padding(end = 8.dp)) { Text("Share") }
                    Switch(logging.running, vm::setLogging, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent))
                }
            }
        }
        item { LoadCard(h) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("Frames/s", "%.0f".format(h.fps), Modifier.weight(1f))
                Tile("Peak", "%.0f".format(h.fpsPeak), Modifier.weight(1f))
                Tile("Total", "%,d".format(h.total), Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("Nodes", h.nodes.toString(), Modifier.weight(1f))
                Tile("Missed", h.missed.toString(), Modifier.weight(1f), if (h.missed > 0) Palette.Red else null)
                Tile("TP aborts", h.transportAborts.toString(), Modifier.weight(1f), if (h.transportAborts > 0) Palette.Red else null)
            }
        }
        item {
            Group("Bus", listOf(
                Indicator("Bus load under 70 %", 0, null, good = h.loadNow < 70),
                Indicator("Bus off", 0, null, note = adapterOnly),
            ))
        }
        item { Group("Wiring", listOf(Indicator("CAN error frames", 0, null, note = adapterOnly), Indicator("Termination", 0, null, note = adapterOnly))) }
        item {
            Group("Addressing", listOf(
                Indicator("Address conflict", h.conflicts.size, last(h.conflicts), onTap = { sheet = "conflict" }.takeIf { h.conflicts.isNotEmpty() }),
                Indicator("Address lost", h.lost.size, last(h.lost), onTap = { sheet = "lost" }.takeIf { h.lost.isNotEmpty() }),
            ))
        }
        item { Group("Adapter link", listOf(Indicator("Link drops", 0, null, note = adapterOnly), Indicator("Driver errors", 0, null, note = adapterOnly))) }
        item {
            Group("Lost data", listOf(
                Indicator("Missed messages", h.missed, null),
                Indicator("Transport aborts", h.transportAborts, null),
            ))
        }
        item {
            Card {
                Text("MISSED MESSAGES BY MODULE", color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                if (h.gaps.isEmpty()) Text("None. Every message arrived on time.", color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                h.gaps.forEach { g ->
                    Row(Modifier.padding(top = 6.dp)) {
                        Text(g.sa.toString(), color = Palette.Accent, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.width(36.dp))
                        Text(com.j1939monitor.decode.SaNames.name(g.sa), color = Palette.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("${g.gaps} gaps · ${g.worstJitterMs} ms worst", color = Palette.Text, fontFamily = Mono, fontSize = 13.sp)
                    }
                }
            }
        }
        item {
            Card {
                Text("ADAPTER", color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                InfoRow("Source", live?.sourceLabel ?: "–")
                InfoRow("Connected", elapsed(nowMs - vm.connectedAtMs))
                val ad = adapterSt
                if (ad == null) InfoRow("Model, serial, firmware", "Shown when the adapter is connected")
                else {
                    InfoRow("Link", "${ad.state.name.lowercase()} · ${ad.detail}")
                    ad.versions?.split(';')?.let { v -> InfoRow("API, driver, firmware", v.joinToString(" · ")) }
                    ad.hw?.let { hw -> InfoRow("J1939 status", listOfNotNull("link".takeIf { hw.linkActive }, "traffic".takeIf { hw.traffic }, "BUS OFF".takeIf { hw.busOff }).joinToString(", ").ifEmpty { "no link" }) }
                    InfoRow("Messages read", ad.messages.toString())
                    if (ad.readErrors > 0) InfoRow("Read errors", ad.readErrors.toString())
                }
            }
        }
        item { OutlinedButton(onClick = vm::resetHealth, modifier = Modifier.fillMaxWidth()) { Text("Reset counters") } }
    }
    sheet?.let { kind ->
        AddressSheet(if (kind == "conflict") h.conflicts else h.lost, kind, vm.timeLabel, onShowLog = { sa -> sheet = null; onShowLog("sa=$sa,254 pgn=60928") }, onDismiss = { sheet = null })
    }
}

private fun elapsed(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) }
private fun mb(b: Long) = "%.1f MB".format(b / 1048576.0)

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(12.dp)).padding(12.dp)) { content() }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier, color: Color? = null) {
    Column(modifier.background(Palette.Surface, RoundedCornerShape(12.dp)).padding(10.dp)) {
        Text(label, color = Palette.TextDim, fontSize = 12.sp)
        Text(value, color = color ?: Palette.Text, fontFamily = Mono, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun InfoRow(k: String, v: String) {
    Row(Modifier.padding(top = 6.dp)) {
        Text(k, color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.width(150.dp))
        Text(v, color = Palette.Text, fontSize = 13.sp)
    }
}

@Composable
private fun LoadCard(h: HealthState) {
    Card {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Bus load", color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("now %.1f %%  ·  avg %.1f  ·  peak %.1f".format(h.loadNow, h.loadAvg, h.loadPeak), color = Palette.Text, fontFamily = Mono, fontSize = 13.sp)
        }
        Canvas(Modifier.fillMaxWidth().height(64.dp).padding(top = 8.dp)) {
            val pts = h.trend
            val top = maxOf(pts.maxOrNull() ?: 0f, 20f)
            drawLine(Palette.Divider, Offset(0f, size.height), Offset(size.width, size.height))
            if (pts.size < 2) return@Canvas
            val step = size.width / (com.j1939monitor.model.HealthBook.TREND - 1)
            val x0 = size.width - step * (pts.size - 1)
            val path = Path()
            pts.forEachIndexed { i, v ->
                val x = x0 + step * i; val y = size.height * (1 - v / top)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, Palette.Accent, style = Stroke(2.dp.toPx()))
        }
        Text("last 2 minutes", color = Palette.TextDim, fontSize = 11.sp)
    }
}

@Composable
private fun Group(title: String, items: List<Indicator>) {
    Card {
        Text(title.uppercase(), color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        items.forEach { i ->
            val fired = i.count > 0
            val color = when { fired -> Palette.Red; i.good -> Palette.Green; else -> Palette.Divider }
            Row(
                Modifier.fillMaxWidth().clickable(enabled = i.onTap != null) { i.onTap?.invoke() }.padding(top = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.size(10.dp).background(color, CircleShape))
                Text(i.name, color = if (fired || i.good) Palette.Text else Palette.TextDim, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp).weight(1f))
                val right = when {
                    fired -> "${i.count}" + (i.last?.let { " · $it" } ?: "") + if (i.onTap != null) "  ›" else ""
                    i.note != null -> i.note
                    i.good -> "OK"
                    else -> "0"
                }
                Text(right, color = if (fired) Palette.Red else Palette.TextDim, fontFamily = if (fired) Mono else FontFamily.Default, fontSize = 12.sp)
            }
        }
    }
}
