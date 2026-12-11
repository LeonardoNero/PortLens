package com.j1939monitor.ui.emulate

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.j1939monitor.emulate.ClusterView
import com.j1939monitor.emulate.EmuState
import com.j1939monitor.emulate.Tile
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.CLUSTER_SA
import com.j1939monitor.ui.playground.HoldButton
import com.j1939monitor.ui.theme.Palette

private val Bg = Color(0xFF07090C)
private val Track = Color(0xFF1C242D)
private val Hot = Color(0xFFFF4D4D)
private val Warn = Color(0xFFFFB020)
private val Good = Color(0xFF7CF0B0)
private val LampColors = mapOf("red" to Hot, "amber" to Warn, "green" to Color(0xFF3DDC84), "blue" to Color(0xFF4DA3FF))

/** The four critical values around the speed: top-left, top-right, bottom-left, bottom-right. */
private val Quadrants = listOf("Coolant" to 135.0, "Oil press" to 45.0, "Fuel" to 225.0, "Air 1|2" to -45.0)
private const val QUAD_SPAN = 60.0

/** Full-screen cluster for the phone. Portrait shows one multi-quadrant gauge; landscape adds every bar and lamp. */
@Composable
fun PhoneCluster(vm: BusViewModel, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
        val v by vm.cluster.collectAsStateWithLifecycle()
        val emu by vm.emuState.collectAsStateWithLifecycle()
        val settings by vm.settings.collectAsStateWithLifecycle()
        val standing = emu.sa == CLUSTER_SA && (emu.state is EmuState.Running || emu.state is EmuState.Claiming)
        var ask by remember { mutableStateOf(false) }
        BoxWithConstraints(Modifier.fillMaxSize().background(Bg).systemBarsPadding()) {
            val landscape = maxWidth > maxHeight
            val top: @Composable () -> Unit = {
                TopStrip(standing, (emu.state as? EmuState.Stopped)?.reason?.takeIf { emu.sa == CLUSTER_SA }, onClose,
                    onStandIn = { if (standing) vm.stopEmulation() else ask = true })
            }
            val cv = v
            if (cv == null) {
                Column(Modifier.fillMaxSize().padding(16.dp)) { top(); Text("Waiting for data", color = Palette.TextDim, modifier = Modifier.padding(top = 24.dp)) }
            } else if (landscape) {
                Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    QuadGauge(cv, Modifier.fillMaxHeight().aspectRatio(1f).align(Alignment.CenterVertically))
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        top()
                        LampGrid(cv)
                        val half = (cv.tiles.size + 1) / 2
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            listOf(cv.tiles.take(half), cv.tiles.drop(half)).forEach { col ->
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { col.forEach { Bar(it, false) } }
                            }
                        }
                        AlertLine(cv)
                        OdoLine(cv)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    top()
                    LitLamps(cv)
                    QuadGauge(cv, Modifier.fillMaxWidth().aspectRatio(1f))
                    AlertLine(cv)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("DEF", "Volts", "Boost", "DPF in").mapNotNull { l -> cv.tiles.firstOrNull { it.label == l } }.forEach { t ->
                            MiniStat(t, Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    OdoLine(cv)
                }
            }
        }
        if (ask) AlertDialog(onDismissRequest = { ask = false }, title = { Text("Stand in for the cluster?") },
            text = {
                Text("The phone sends the instrument cluster's messages as SA $CLUSTER_SA, from your newest recording that has them " +
                    "(or the profile). Unplug the real cluster first. It runs only while parked; the display keeps working when you drive." +
                    if (settings.source == com.j1939monitor.settings.DataSource.ADAPTER) "\n\nThis goes onto the real vehicle." else "", color = Palette.TextDim)
            },
            confirmButton = { HoldButton("Hold 1 s to start", 1000, Palette.Red) { vm.startClusterStandIn(); ask = false } },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancel") } })
    }
}

@Composable
private fun TopStrip(standing: Boolean, stopped: String?, onClose: () -> Unit, onStandIn: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("✕", color = Palette.TextDim, fontSize = 20.sp, modifier = Modifier.clickable(onClick = onClose).padding(6.dp))
        Column(Modifier.weight(1f)) {
            Text("Phone cluster", color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(if (standing) "Sending as SA $CLUSTER_SA" else stopped?.let { "Stopped: $it" } ?: "Display only",
                color = if (standing) Warn else if (stopped != null) Warn else Palette.TextDim, fontSize = 11.sp, maxLines = 1)
        }
        Text(if (standing) "Stop" else "Stand in · SA $CLUSTER_SA", color = if (standing) Warn else Color(0xFFC9D4DE), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.border(1.dp, if (standing) Warn else Palette.Divider, RoundedCornerShape(50)).clickable(onClick = onStandIn)
                .padding(horizontal = 12.dp, vertical = 7.dp))
    }
}

@Composable
private fun LitLamps(v: ClusterView) {
    val lit = v.lamps.filter { it.on }
    Row(Modifier.fillMaxWidth().height(34.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        if (lit.isEmpty()) Text("No warning lamps", color = Color(0xFF3E4A56), fontSize = 12.sp)
        lit.forEach { l -> IsoIcon(l.icon, LampColors[l.color] ?: Warn, 28.dp) }
    }
}

@Composable
private fun AlertLine(v: ClusterView) {
    val a = v.alerts.firstOrNull() ?: return
    Row(Modifier.fillMaxWidth().background(Color(0xFF2A1D0A), RoundedCornerShape(12.dp)).border(1.dp, Color(0xFF6B4A12), RoundedCornerShape(12.dp))
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IsoIcon(a.icon, Warn, 22.dp)
        Column { Text(a.title, color = Color(0xFFFFCF7A), fontSize = 13.sp, fontWeight = FontWeight.Bold); Text(a.text, color = Palette.Text, fontSize = 12.sp, maxLines = 2) }
    }
}

@Composable
private fun MiniStat(t: Tile, modifier: Modifier) {
    Column(modifier.background(Color(0xFF10151B), RoundedCornerShape(12.dp)).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IsoIcon(t.icon, if (t.alert) Warn else Color(0xFF8794A1), 18.dp)
        Text(t.text, color = if (t.alert) Warn else Palette.Text, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(t.label, color = Palette.TextDim, fontSize = 10.sp)
    }
}

@Composable
private fun OdoLine(v: ClusterView) {
    Text("Odometer ${v.odometer ?: "—"}   ·   Engine ${v.hours ?: "—"}", color = Palette.TextDim, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
        modifier = Modifier.fillMaxWidth())
}

private fun outline(r: Double, sc: Float) = Path().apply {
    for (i in 0..180) {
        val (x, y) = squircleAt(i * 2.0, r)
        if (i == 0) moveTo(x.toFloat() * sc, y.toFloat() * sc) else lineTo(x.toFloat() * sc, y.toFloat() * sc)
    }
    close()
}

private fun sweep(r: Double, from: Double, to: Double, sc: Float) = Path().apply {
    for (i in 0..60) {
        val (x, y) = squirclePoint(from + (to - from) * i / 60, r)
        if (i == 0) moveTo(x.toFloat() * sc, y.toFloat() * sc) else lineTo(x.toFloat() * sc, y.toFloat() * sc)
    }
}

private fun arc(r: Double, fromDeg: Double, toDeg: Double, sc: Float) = Path().apply {
    for (i in 0..30) {
        val (x, y) = squircleAt(fromDeg + (toDeg - fromDeg) * i / 30, r)
        if (i == 0) moveTo(x.toFloat() * sc, y.toFloat() * sc) else lineTo(x.toFloat() * sc, y.toFloat() * sc)
    }
}

private fun DrawScope.text(s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, mono: Boolean = false) {
    val p = android.graphics.Paint().apply {
        this.color = color; textSize = size; textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true
        typeface = android.graphics.Typeface.create(if (mono) android.graphics.Typeface.MONOSPACE else android.graphics.Typeface.DEFAULT,
            if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
    }
    drawContext.canvas.nativeCanvas.drawText(s, x, y, p)
}

/**
 * One squircle gauge: rpm sweeps the outer scale, the four critical values sit in quadrant arcs, speed and gear in
 * the middle. Every value comes from the bus; a missing one shows a dash and an empty arc.
 */
@Composable
fun QuadGauge(v: ClusterView, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val sc = size.minDimension / 200f
        fun at(deg: Double, r: Double) = squircleAt(deg, r).let { (x, y) -> Offset(x.toFloat() * sc, y.toFloat() * sc) }
        fun pt(t: Double, r: Double) = squirclePoint(t, r).let { (x, y) -> Offset(x.toFloat() * sc, y.toFloat() * sc) }
        drawPath(outline(97.0, sc), Color(0xFF26303A), style = Stroke(1.5f * sc))
        drawPath(outline(95.0, sc), Color(0xFF0C1015))
        // RPM: 0–3000 on the outer scale, red from 2500.
        val g = v.rpm
        fun frac(x: Double) = ((x - g.min) / (g.max - g.min)).coerceIn(0.0, 1.0)
        drawPath(sweep(87.0, 0.0, 1.0, sc), Track, style = Stroke(5f * sc, cap = StrokeCap.Round))
        g.red?.let { drawPath(sweep(87.0, frac(it), 1.0, sc), Hot.copy(alpha = 0.35f), style = Stroke(5f * sc)) }
        g.value?.let { r -> drawPath(sweep(87.0, 0.0, frac(r), sc), if (g.red != null && r >= g.red) Hot else Color(0xFFE8EEF4), style = Stroke(5f * sc, cap = StrokeCap.Round)) }
        for (i in 0..30) {
            val t = i / 30.0; val major = i % 5 == 0
            drawLine(if (major) Color(0xFFC9D4DE) else Color(0xFF4A5663), pt(t, 81.0), pt(t, if (major) 75.0 else 78.0), strokeWidth = (if (major) 1.6f else 0.8f) * sc)
            if (major && i % 10 == 0) pt(t, 69.0).let { p -> text("${i / 10}", p.x, p.y + 3f * sc, 8f * sc, android.graphics.Color.rgb(135, 148, 161)) }
        }
        // Quadrants.
        Quadrants.forEach { (label, center) ->
            val t = v.tiles.firstOrNull { it.label == label } ?: return@forEach
            val a0 = quadrantAngle(center, QUAD_SPAN, 0.0); val a1 = quadrantAngle(center, QUAD_SPAN, 1.0)
            drawPath(arc(58.0, a0, a1, sc), Track, style = Stroke(6f * sc, cap = StrokeCap.Round))
            t.band?.let { b -> drawPath(arc(64.5, quadrantAngle(center, QUAD_SPAN, b.start), quadrantAngle(center, QUAD_SPAN, b.endInclusive), sc), Color(0xFF2E7D54), style = Stroke(1.5f * sc)) }
            t.fraction?.let { f -> drawPath(arc(58.0, a0, quadrantAngle(center, QUAD_SPAN, f), sc), if (t.alert) Warn else Color(0xFFC9D4DE), style = Stroke(6f * sc, cap = StrokeCap.Round)) }
            t.second?.let { f -> drawCircle(Palette.Accent, 2.2f * sc, at(quadrantAngle(center, QUAD_SPAN, f), 58.0)) }
            val p = at(center, 34.0)
            val col = if (t.alert) android.graphics.Color.rgb(255, 176, 32) else android.graphics.Color.rgb(232, 238, 244)
            val unit = if (label == "Air 1|2") "" else t.text.substringAfter(' ', "")
            text(t.text.substringBefore(' '), p.x, p.y + (if (center > 0) 3f else 4f) * sc, 9.5f * sc, col, bold = true, mono = true)
            text("${if (label == "Air 1|2") "AIR 1|2" else label.uppercase()}${if (unit.isNotEmpty()) " $unit" else ""}", p.x,
                p.y + (if (center > 0) -7f else 12f) * sc, 5.5f * sc, android.graphics.Color.rgb(135, 148, 161))
        }
        // Centre: speed, unit, gear, rpm.
        val c = Offset(100f * sc, 100f * sc)
        text(v.speed.value?.let { "%.0f".format(it) } ?: "—", c.x, c.y + 10f * sc, 34f * sc, android.graphics.Color.rgb(232, 238, 244), bold = true, mono = true)
        text(v.speedUnit, c.x, c.y + 21f * sc, 7f * sc, android.graphics.Color.rgb(135, 148, 161))
        text(v.gear ?: "—", c.x, c.y - 22f * sc, 12f * sc, android.graphics.Color.rgb(124, 240, 176), bold = true, mono = true)
        text("${g.value?.let { "%.0f".format(it) } ?: "—"} rpm", c.x, 182f * sc, 8f * sc, android.graphics.Color.rgb(135, 148, 161), mono = true)
    }
}
