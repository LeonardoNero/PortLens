package com.j1939monitor.ui.modules

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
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

private const val PER_ROW = 4   // boxes per side of each backbone segment

/** Box centres: modules alternate above and below the backbone, [PER_ROW] per side, then a new backbone row. */
fun mapLayout(sas: List<Int>, width: Float, rowH: Float): Map<Int, Offset> {
    val out = mutableMapOf<Int, Offset>()
    sas.forEachIndexed { i, sa ->
        val row = i / (PER_ROW * 2); val k = i % (PER_ROW * 2)
        val col = k / 2; val above = k % 2 == 0
        val x = width * (col + 0.5f + if (above) 0f else 0.5f) / (PER_ROW + 0.5f)
        val yBackbone = rowH * (row + 0.5f)
        out[sa] = Offset(x, yBackbone + if (above) -rowH * 0.3f else rowH * 0.3f)
    }
    return out
}

@Composable
fun BusMap(cards: List<ModuleCard>, links: List<Link>, onTapLink: (Link) -> Unit) {
    val sas = (cards.map { it.sa } + links.flatMap { listOf(it.from, it.to) }).distinct().sorted()
    val rows = ((sas.size + PER_ROW * 2 - 1) / (PER_ROW * 2)).coerceAtLeast(1)
    val rowHdp = 170
    val measurer = rememberTextMeasurer()
    val present = cards.associate { it.sa to it.present }
    Canvas(
        Modifier.fillMaxWidth().height((rows * rowHdp).dp).pointerInput(links, sas) {
            detectTapGestures { p ->
                val pos = mapLayout(sas, size.width.toFloat(), rowHdp.dp.toPx())
                links.minByOrNull { l -> (mid(pos[l.from], pos[l.to]) - p).getDistance() }
                    ?.takeIf { l -> (mid(pos[l.from], pos[l.to]) - p).getDistance() < 48.dp.toPx() }
                    ?.let(onTapLink)
            }
        },
    ) {
        val rowH = rowHdp.dp.toPx()
        val pos = mapLayout(sas, size.width, rowH)
        repeat(rows) { r -> drawLine(Palette.Divider, Offset(8f, rowH * (r + 0.5f)), Offset(size.width - 8f, rowH * (r + 0.5f)), 3.dp.toPx()) }
        val maxRate = links.maxOfOrNull { it.ratePerSec }?.coerceAtLeast(1.0) ?: 1.0
        for (l in links) {
            val a = pos[l.from] ?: continue; val b = pos[l.to] ?: continue
            val m = mid(a, b)
            val path = Path().apply { moveTo(a.x, a.y); quadraticTo(m.x + (b.y - a.y) * 0.15f, m.y - (b.x - a.x) * 0.15f, b.x, b.y) }
            val w = (1 + 4 * (l.ratePerSec / maxRate)).dp.toPx()
            drawPath(path, if (l.stale) Palette.TextDim else Palette.Accent,
                style = Stroke(if (l.stale) 1.dp.toPx() else w, pathEffect = if (l.stale) PathEffect.dashPathEffect(floatArrayOf(12f, 10f)) else null))
            drawCircle(if (l.stale) Palette.TextDim else Palette.Accent, 4.dp.toPx(), b)
        }
        val boxW = 76.dp.toPx(); val boxH = 40.dp.toPx()
        for (sa in sas) {
            val c = pos.getValue(sa)
            val up = present[sa] ?: (sa == TOOL_SA)
            drawLine(Palette.Divider, c, Offset(c.x, rowH * ((c.y / rowH).toInt() + 0.5f)), 2.dp.toPx())
            drawRoundRect(Palette.Surface, Offset(c.x - boxW / 2, c.y - boxH / 2), Size(boxW, boxH), CornerRadius(8.dp.toPx()))
            drawRoundRect(if (up) Palette.Accent else Palette.Red, Offset(c.x - boxW / 2, c.y - boxH / 2), Size(boxW, boxH), CornerRadius(8.dp.toPx()), style = Stroke(1.5.dp.toPx()))
            val label = if (sa == TOOL_SA) "This app\n249" else "SA $sa\n${short(cards.firstOrNull { it.sa == sa }?.name)}"
            val t = measurer.measure(label, TextStyle(color = Palette.Text, fontSize = 10.sp, lineHeight = 12.sp))
            drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y - t.size.height / 2f))
        }
    }
}

private fun mid(a: Offset?, b: Offset?): Offset = if (a == null || b == null) Offset(-1e6f, -1e6f) else Offset((a.x + b.x) / 2, (a.y + b.y) / 2)
private fun short(name: String?) = name?.substringBefore(" -")?.substringBefore(" #")?.take(11) ?: ""
