package com.j1939monitor.ui.emulate

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.emulate.ClusterView
import com.j1939monitor.emulate.Tile
import com.j1939monitor.ui.theme.Palette

private val Mono = FontFamily.Monospace
private val Glass = Color(0xFF0A0E13)
private val Off = Color(0xFF34404C)
private val LampColor = mapOf("red" to Color(0xFFFF4D4D), "amber" to Color(0xFFFFB020), "green" to Color(0xFF3DDC84), "blue" to Color(0xFF4DA3FF))
private val Dim = Color(0xFF8794A1)

/** Cluster option B: digital glass. Every value comes from the bus; missing data shows a dash, lamps stay dark. */
@Composable
fun ClusterB(view: ClusterView?, usUnits: Boolean, modifier: Modifier = Modifier) {
    var binds by rememberSaveable { mutableStateOf(true) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Cluster · Digital", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Read from the bus, nothing sent", color = Palette.TextDim, fontSize = 12.sp)
            }
            Text(if (binds) "Bindings on" else "Bindings off", color = Color(0xFFC9D4DE), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.border(1.dp, Palette.Divider, RoundedCornerShape(50)).background(Palette.Surface, RoundedCornerShape(50))
                    .clickable { binds = !binds }.padding(horizontal = 12.dp, vertical = 8.dp))
        }
        if (view == null) { Text("Waiting for data", color = Palette.TextDim, modifier = Modifier.padding(16.dp)); return@Column }
        Speedo(view, binds)
        LampGrid(view)
        Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().background(Palette.Surface, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) { view.tiles.forEach { Bar(it, binds) } }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val soot = view.soot
            InfoCard("DPF soot", soot?.let { "%.0f%%".format(it) } ?: "—", if (soot != null && soot >= 80) "Regeneration needed" else if (soot != null) "Normal" else "Not on the bus",
                "SPN 3719", if (soot != null && soot >= 80) Color(0xFFFFB020) else Palette.Text, false, binds, Modifier.weight(1f))
            val a = view.alerts.firstOrNull { it.bind == "faults" }
            InfoCard(a?.let { "Active fault · ${it.title}" } ?: "No active faults", a?.text?.substringBefore(":") ?: "—", a?.text?.substringAfter(": ", "") ?: "",
                "DM1 65226", Color(0xFFFFB020), a != null, binds, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Speedo(v: ClusterView, binds: Boolean) {
    Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().background(Glass, RoundedCornerShape(16.dp)).border(1.dp, Color(0xFF1F2731), RoundedCornerShape(16.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val rpm = v.rpm.value
        Row(Modifier.fillMaxWidth().height(22.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            for (i in 0 until 35) {
                val seg = (i + 1) * 100
                val lit = rpm != null && seg <= rpm + 50
                val base = when { seg > 2800 -> Color(0xFFFF4D4D); seg > 2200 -> Color(0xFFFFB020); else -> Palette.Text }
                Box(Modifier.weight(1f).fillMaxHeight(0.4f + i * 0.017f).background(if (lit) base else if (seg > 2800) Color(0xFF3A1A1A) else Color(0xFF1C242D), RoundedCornerShape(2.dp)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (0..35 step 5).forEach { Text("$it", color = if (it >= 30) Color(0xFFFF4D4D) else Dim, fontSize = 10.sp, fontFamily = Mono) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.size(64.dp).background(Palette.Surface, RoundedCornerShape(12.dp)).border(1.dp, Palette.Divider, RoundedCornerShape(12.dp)),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(v.gear ?: "—", color = Color(0xFF7CF0B0), fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, lineHeight = 30.sp)
                Text("gear", color = Palette.TextDim, fontSize = 10.sp)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(v.speed.value?.let { "%.0f".format(it) } ?: "—", color = Palette.Text, fontSize = 64.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, lineHeight = 64.sp)
                Text("${v.speedUnit} · ${rpm?.let { "%.0f".format(it) } ?: "—"} rpm", color = Palette.TextDim, fontSize = 12.sp)
            }
            Column(Modifier.width(80.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val (odo, odoU) = v.odometer?.split(' ').let { it?.getOrNull(0) to it?.getOrNull(1) }
                Text(odo ?: "—", color = Color(0xFFC9D4DE), fontSize = 11.sp, fontFamily = Mono)
                Text(odoU ?: "odometer", color = Palette.TextDim, fontSize = 11.sp, fontFamily = Mono)
                Text(v.hours?.removeSuffix(" h") ?: "—", color = Color(0xFFC9D4DE), fontSize = 11.sp, fontFamily = Mono)
                Text("hrs", color = Palette.TextDim, fontSize = 11.sp, fontFamily = Mono)
            }
        }
        if (binds) Text("EEC1 61444 SPN 190 · CCVS1 65265 SPN 84 · ETC2 61445 SPN 523", color = Dim, fontSize = 10.sp, fontFamily = Mono,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun LampGrid(v: ClusterView) {
    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        v.lamps.chunked(8).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { l ->
                    val c = LampColor[l.color] ?: Palette.Amber
                    Box(Modifier.weight(1f).height(38.dp).background(if (l.on) c.copy(alpha = 0.13f) else Color(0xFF11171E), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center) { IsoIcon(l.icon, if (l.on) c else Off, 24.dp) }
                }
            }
        }
    }
}

@Composable
internal fun Bar(t: Tile, binds: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t.label, color = Color(0xFFC9D4DE), fontSize = 12.sp, modifier = Modifier.width(70.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(10.dp).background(Palette.Bg, RoundedCornerShape(5.dp)).border(1.dp, Palette.Divider, RoundedCornerShape(5.dp))) {
                val w = maxWidth
                t.fraction?.let { f -> Box(Modifier.fillMaxHeight().width(w * f.toFloat()).background(if (t.alert) Color(0xFFFFB020) else Palette.Text, RoundedCornerShape(5.dp))) }
                t.second?.let { f -> Box(Modifier.offset(x = w * f.toFloat()).fillMaxHeight().width(2.dp).background(Palette.Accent)) }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().height(3.dp)) {
                val w = maxWidth
                t.band?.let { b -> Box(Modifier.offset(x = w * b.start.toFloat()).width(w * (b.endInclusive - b.start).toFloat()).fillMaxHeight().background(Palette.Green, RoundedCornerShape(2.dp))) }
            }
            if (binds) Text(t.bind, color = Dim, fontSize = 9.sp, fontFamily = Mono)
        }
        Text(t.text, color = if (t.alert) Color(0xFFFFB020) else Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Mono,
            textAlign = TextAlign.End, modifier = Modifier.width(78.dp))
    }
}

@Composable
internal fun InfoCard(title: String, big: String, line: String, bind: String, bigColor: Color, warn: Boolean, binds: Boolean, modifier: Modifier) {
    Column(modifier.background(if (warn) Color(0xFF2A1D0A) else Palette.Surface, RoundedCornerShape(14.dp))
        .then(if (warn) Modifier.border(1.dp, Color(0xFF6B4A12), RoundedCornerShape(14.dp)) else Modifier).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = if (warn) Color(0xFFFFCF7A) else Palette.TextDim, fontSize = 12.sp, maxLines = 1)
        Text(big, color = bigColor, fontSize = if (warn) 15.sp else 24.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, maxLines = 2)
        if (line.isNotEmpty()) Text(line, color = Palette.Text, fontSize = 12.sp, maxLines = 2)
        if (binds) Text(bind, color = if (warn) Color(0xFFC9A56A) else Dim, fontSize = 9.sp, fontFamily = Mono)
    }
}
