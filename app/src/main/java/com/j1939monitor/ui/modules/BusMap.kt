package com.j1939monitor.ui.modules

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.bus.TOOL_SA
import com.j1939monitor.model.Link
import com.j1939monitor.model.ModuleCard
import com.j1939monitor.ui.theme.Palette

/**
 * Box centres. Each backbone row has a line of boxes above it and one below, at the same x positions;
 * as many columns as fit [width] with [gap] between boxes. More modules wrap to further backbone rows.
 */
fun mapLayout(sas: List<Int>, width: Float, rowH: Float, boxW: Float, gap: Float): Map<Int, Offset> {
    val cols = columns(width, boxW, gap)
    val step = width / cols
    val out = mutableMapOf<Int, Offset>()
    sas.forEachIndexed { i, sa ->
        val row = i / (cols * 2); val k = i % (cols * 2)
        val above = k < cols; val col = k % cols
        val yBackbone = rowH * (row + 0.5f)
        out[sa] = Offset(step * (col + 0.5f), yBackbone + if (above) -rowH * 0.3f else rowH * 0.3f)
    }
    return out
}

fun columns(width: Float, boxW: Float, gap: Float) = ((width + gap) / (boxW + gap)).toInt().coerceAtLeast(1)

@Composable
fun BusMap(cards: List<ModuleCard>, links: List<Link>, onTapLink: (Link) -> Unit) {
    val sas = (cards.map { it.sa } + links.flatMap { listOf(it.from, it.to) }).distinct().sorted()
    val rowHdp = 170
    val measurer = rememberTextMeasurer()
    val present = cards.associate { it.sa to it.present }
    // Read inside the tap detector so it isn't restarted (cancelling the tap) every time the links refresh.
    val curLinks by rememberUpdatedState(links)
    val curTap by rememberUpdatedState(onTapLink)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val cols = columns(maxWidth.value, BOX_W_DP, GAP_DP)
    val rows = ((sas.size + cols * 2 - 1) / (cols * 2)).coerceAtLeast(1)
    Canvas(
        Modifier.fillMaxWidth().height((rows * rowHdp).dp).pointerInput(sas) {
            detectTapGestures { p ->
                val pos = mapLayout(sas, size.width.toFloat(), rowHdp.dp.toPx(), BOX_W_DP.dp.toPx(), GAP_DP.dp.toPx())
                curLinks.minByOrNull { l -> (curveMid(pos[l.from], pos[l.to]) - p).getDistance() }
                    ?.takeIf { l -> (curveMid(pos[l.from], pos[l.to]) - p).getDistance() < 48.dp.toPx() }
                    ?.let(curTap)
            }
        },
    ) {
        val rowH = rowHdp.dp.toPx()
        val pos = mapLayout(sas, size.width, rowH, BOX_W_DP.dp.toPx(), GAP_DP.dp.toPx())
        repeat(rows) { r -> drawLine(Palette.Divider, Offset(8f, rowH * (r + 0.5f)), Offset(size.width - 8f, rowH * (r + 0.5f)), 3.dp.toPx()) }
        val maxRate = links.maxOfOrNull { it.ratePerSec }?.coerceAtLeast(1.0) ?: 1.0
        for (l in links) {
            val a = pos[l.from] ?: continue; val b = pos[l.to] ?: continue
            val c = control(a, b)
            val path = Path().apply { moveTo(a.x, a.y); quadraticTo(c.x, c.y, b.x, b.y) }
            val w = (1 + 4 * (l.ratePerSec / maxRate)).dp.toPx()
            drawPath(path, if (l.stale) Palette.TextDim else Palette.Accent,
                style = Stroke(if (l.stale) 1.dp.toPx() else w, pathEffect = if (l.stale) PathEffect.dashPathEffect(floatArrayOf(12f, 10f)) else null))
            drawCircle(if (l.stale) Palette.TextDim else Palette.Accent, 4.dp.toPx(), b)
        }
        val boxW = BOX_W_DP.dp.toPx(); val boxH = 40.dp.toPx()
        for (sa in sas) {
            val c = pos.getValue(sa)
            val up = sa == TOOL_SA || present[sa] == true
            drawLine(Palette.Divider, c, Offset(c.x, rowH * ((c.y / rowH).toInt() + 0.5f)), 2.dp.toPx())
            drawRoundRect(Palette.Surface, Offset(c.x - boxW / 2, c.y - boxH / 2), Size(boxW, boxH), CornerRadius(8.dp.toPx()))
            drawRoundRect(if (up) Palette.Accent else Palette.Red, Offset(c.x - boxW / 2, c.y - boxH / 2), Size(boxW, boxH), CornerRadius(8.dp.toPx()), style = Stroke(1.5.dp.toPx()))
            val label = if (sa == TOOL_SA) "This app\n249" else "SA $sa\n${short(cards.firstOrNull { it.sa == sa }?.name)}"
            val t = measurer.measure(label, TextStyle(color = Palette.Text, fontSize = 10.sp, lineHeight = 12.sp))
            drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y - t.size.height / 2f))
        }
    }
    }
}

private const val BOX_W_DP = 76f
private const val GAP_DP = 6f
private fun control(a: Offset, b: Offset) = Offset((a.x + b.x) / 2 + (b.y - a.y) * 0.15f, (a.y + b.y) / 2 - (b.x - a.x) * 0.15f)
/** The point halfway along the drawn curve. */
private fun curveMid(a: Offset?, b: Offset?): Offset {
    if (a == null || b == null) return Offset(-1e6f, -1e6f)
    val c = control(a, b)
    return Offset(0.25f * a.x + 0.5f * c.x + 0.25f * b.x, 0.25f * a.y + 0.5f * c.y + 0.25f * b.y)
}
private fun short(name: String?) = name?.substringBefore(" -")?.substringBefore(" #")?.take(11) ?: ""
