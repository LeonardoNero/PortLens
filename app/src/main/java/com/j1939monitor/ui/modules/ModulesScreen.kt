package com.j1939monitor.ui.modules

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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.j1939monitor.bus.TOOL_SA
import com.j1939monitor.decode.SaNames
import com.j1939monitor.decode.SpnTable
import com.j1939monitor.model.Link
import com.j1939monitor.model.ModuleCard
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.Placeholder
import com.j1939monitor.ui.theme.Palette

private val Mono = FontFamily.Monospace
private fun who(sa: Int) = if (sa == TOOL_SA) "This app (249)" else "${SaNames.name(sa)} (SA $sa)"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModulesScreen(vm: BusViewModel, message: String?, onShowLog: (String) -> Unit, modifier: Modifier = Modifier) {
    val state by vm.modules.collectAsStateWithLifecycle()
    var openLink by rememberSaveable { mutableStateOf<String?>(null) }
    val s = state
    if (s == null) {
        Placeholder(message ?: "Connecting…", if (message == null) "Waiting for the first frames" else "Choose Simulated vehicle in Settings to see data now.", modifier)
        return
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("${s.cards.count { it.present }} present · ${s.cards.count { !it.present }} missing", color = Palette.TextDim, fontSize = 13.sp) }
        items(s.cards, key = { it.sa }) { Card(it, onShowLog) }
        item {
            Column(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(12.dp)).padding(12.dp)) {
                Text("BUS MAP", color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                BusMap(s.cards, s.links) { openLink = "${it.from}>${it.to}" }
                Text("Lines show messages sent to one module (requests, commands, transport). Modules that only listen to broadcasts, or sit behind a gateway, have no lines. Tap a line for details.",
                    color = Palette.TextDim, fontSize = 12.sp)
            }
        }
        if (s.links.isEmpty()) item { Text("No directed messages yet.", color = Palette.TextDim, fontSize = 13.sp) }
        items(s.links, key = { "${it.from}>${it.to}" }) { l ->
            Row(Modifier.fillMaxWidth().clickable { openLink = "${l.from}>${l.to}" }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${l.from} → ${l.to}", color = if (l.stale) Palette.TextDim else Palette.Accent, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.width(90.dp))
                Text(l.pgns.joinToString(", ") { SpnTable.info(it.first).first.ifEmpty { it.first.toString() } }, color = Palette.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("%,d".format(l.count), color = Palette.TextDim, fontFamily = Mono, fontSize = 12.sp)
            }
        }
    }
    val link = openLink?.let { k -> s.links.firstOrNull { "${it.from}>${it.to}" == k } }
    if (link != null) LinkSheet(link, onShowLog = { openLink = null; onShowLog("sa=${link.from} da=${link.to}") }) { openLink = null }
}

@Composable
private fun Card(c: ModuleCard, onShowLog: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(12.dp)).clickable { onShowLog("sa=${c.sa}") }.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.sa.toString(), color = Palette.Accent, fontFamily = Mono, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(40.dp))
            Text(c.name, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (c.conflict) Chip("Conflict", Palette.Red)
            Chip(if (c.present) "Present" else "Missing", if (c.present) Palette.Green else Palette.Red)
        }
        Line("Messages", "%.0f msg/s".format(c.msgPerSec))
        c.componentId?.let { Line("Component ID", it) }
        c.softwareId?.let { Line("Software ID", it) }
        c.nameText?.let { Line("NAME", it) }
        c.nameRaw?.let { Line("", it.joinToString(" ") { b -> "%02X".format(b) }) }
    }
}

@Composable
private fun Chip(t: String, color: androidx.compose.ui.graphics.Color) =
    Text(t, color = color, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp).background(color.copy(alpha = 0.15f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp))

@Composable
private fun Line(k: String, v: String) {
    Row(Modifier.padding(top = 4.dp)) {
        Text(k, color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.width(104.dp))
        Text(v, color = Palette.Text, fontFamily = Mono, fontSize = 12.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkSheet(l: Link, onShowLog: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Bg) {
        Column(Modifier.padding(16.dp)) {
            Text("${who(l.from)} → ${who(l.to)}", color = Palette.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("%,d messages · %.1f/s now%s".format(l.count, l.ratePerSec, if (l.stale) " · not seen for 10 s" else ""), color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            l.pgns.forEach { (pgn, n) ->
                val (acr, name) = SpnTable.info(pgn)
                Row(Modifier.padding(top = 8.dp)) {
                    Text(acr.ifEmpty { pgn.toString() }, color = Palette.Accent, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.width(80.dp))
                    Text(name.ifEmpty { "PGN $pgn" }, color = Palette.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("%,d".format(n), color = Palette.TextDim, fontFamily = Mono, fontSize = 13.sp)
                }
            }
            OutlinedButton(onClick = onShowLog, modifier = Modifier.padding(top = 12.dp, bottom = 24.dp)) { Text("Show in log") }
        }
    }
}
