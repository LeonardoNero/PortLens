package com.j1939monitor.ui.emulate

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Pieces of a flat telltale icon on a 24×24 grid (the mockup's Icon set). */
private sealed interface Op
private data class P(val d: String, val fill: Boolean = false) : Op
private data class C(val x: Float, val y: Float, val r: Float, val fill: Boolean = false) : Op
private data class R(val x: Float, val y: Float, val w: Float, val h: Float, val rx: Float) : Op
private data class E(val x: Float, val y: Float, val rx: Float, val ry: Float) : Op
private data class T(val text: String, val y: Float, val size: Float) : Op

private val wheel = listOf(C(12f, 12f, 7.2f), P("M3.6 7a9.6 9.6 0 0 0 0 10M20.4 7a9.6 9.6 0 0 1 0 10"))
private val filter = listOf(R(4.5f, 7f, 15f, 10f, 1.5f), P("M1.5 12h3M19.5 12h3"))
private val engine = listOf(P("M5 9h3V7h6v2h2l2 2h1.5V9.5H21v7h-1.5V15H18l-2 3H8l-3-3z"), P("M2.5 10.5v5M2.5 13H5"))
private fun box(t: String, s: Float) = listOf(R(1.5f, 6f, 21f, 12f, 2.5f), T(t, 14.8f, s))

private val icons: Map<String, List<Op>> = mapOf(
    "engine" to engine, "mil" to engine,
    "stop" to box("STOP", 7.4f), "pto" to box("PTO", 7.6f), "eb" to box("EB", 7.6f),
    "warn" to listOf(P("M12 3.5 21.5 20h-19z"), P("M12 9.5v5"), C(12f, 17.2f, .7f, true)),
    "dpf" to filter + listOf(8.5f, 12f, 15.5f).flatMap { x -> listOf(C(x, 10.5f, .9f, true), C(x, 13.5f, .9f, true)) },
    "dpfx" to filter + listOf(C(8.5f, 10.5f, .9f, true), C(15.5f, 13.5f, .9f, true), C(8.5f, 13.5f, .9f, true), C(15.5f, 10.5f, .9f, true), P("M3 21 21 3")),
    "regen" to listOf(R(2.5f, 9f, 12f, 9f, 1.5f), C(6f, 12f, .8f, true), C(10f, 12f, .8f, true), C(6f, 15f, .8f, true), C(10f, 15f, .8f, true),
        P("M21 9.5a4.5 4.5 0 1 1-2.2-4.6"), P("M19.2 2.5v3h-3")),
    "hest" to listOf(P("M12 3v9.5"), P("M10 3.5a2 2 0 0 1 4 0V13a3.3 3.3 0 1 1-4 0z"), P("M3 9c1.2 1 -1.2 2 0 3s-1.2 2 0 3M21 9c1.2 1-1.2 2 0 3s-1.2 2 0 3")),
    "wts" to listOf(P("M1.5 14H5M19 14h3.5"), E(8f, 12f, 2.3f, 4.5f), E(12f, 12f, 2.3f, 4.5f), E(16f, 12f, 2.3f, 4.5f)),
    "abs" to wheel + T("ABS", 14f, 5.6f),
    "brake" to wheel + listOf(P("M12 8v5"), C(12f, 15.6f, .7f, true)),
    "park" to wheel + T("P", 15f, 8.5f),
    "turnl" to listOf(P("M10 4.5 2.5 12l7.5 7.5V15h11V9H10z", true)),
    "turnr" to listOf(P("M14 4.5 21.5 12 14 19.5V15H3V9h11z", true)),
    "hibeam" to listOf(P("M13 5c5 0 8.5 3 8.5 7s-3.5 7-8.5 7z", true), P("M2 7h8M2 10.3h8M2 13.7h8M2 17h8")),
    "def" to listOf(P("M12 2.5c3 4.5 6.5 8 6.5 11.5a6.5 6.5 0 0 1-13 0c0-3.5 3.5-7 6.5-11.5z"), T("DEF", 16.8f, 5f)),
    "wif" to listOf(R(6.5f, 2.5f, 11f, 15f, 2f), P("M12 17.5v4M9 21.5h6"), P("M12 6.5c1.6 2.4 2.6 3.6 2.6 5a2.6 2.6 0 0 1-5.2 0c0-1.4 1-2.6 2.6-5z", true)),
    "coolant" to listOf(P("M12 3v9"), P("M10 3.5a2 2 0 0 1 4 0V12a3.3 3.3 0 1 1-4 0z"), P("M14 5.5h3M14 8.5h3"),
        P("M2.5 20.5c1.5-1.2 3 1.2 4.7 0s3.2 1.2 4.8 0 3.2 1.2 4.8 0 3.2 1.2 4.7 0")),
    "oil" to listOf(P("M3 12h12l6.5-3-6.5 7.5H5L3 14.5z"), P("M6 12V9.5h5V12M7 7.5h3"), C(21f, 14.5f, .9f, true)),
    "batt" to listOf(R(2.5f, 7f, 19f, 12f, 1.5f), P("M6.5 5v2M17.5 5v2M5.5 13h4M7.5 11v4M14.5 13h4")),
    "fuel" to listOf(R(3.5f, 3.5f, 10f, 17f, 1.5f), P("M5.5 6.5h6v4h-6zM13.5 9h2.5l2 2v6.5a1.5 1.5 0 0 0 3 0V8l-2.5-2.5")),
    "idle" to listOf(P("M3.5 17a8.5 8.5 0 1 1 17 0"), P("M12 17l-3-5"), C(12f, 17f, 1.2f, true), P("M18.5 3v5M16 5.5l2.5-2.5 2.5 2.5")),
    "stoparm" to listOf(P("M8.3 3h7.4L21 8.3v7.4L15.7 21H8.3L3 15.7V8.3z"), T("STOP", 13.9f, 5.4f)),
    "flash" to listOf(C(12f, 12f, 4f, true), P("M12 2.5v3M12 18.5v3M2.5 12h3M18.5 12h3M5.3 5.3l2.1 2.1M16.6 16.6l2.1 2.1M18.7 5.3l-2.1 2.1M7.4 16.6l-2.1 2.1")),
    "door" to listOf(R(6f, 2.5f, 12f, 19f, 1f), P("M12 2.5v19"), P("M3 12h2M19 12h2M10 11v2M14 11v2")),
    "crossarm" to listOf(P("M4 21.5V3"), R(4f, 7f, 16.5f, 3.5f, 1f), P("M8 7l2.5 3.5M12.5 7l2.5 3.5M17 7l2.5 3.5"), P("M2 21.5h4")),
)

private fun DrawScope.drawOps(ops: List<Op>, c: Color) {
    val st = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    for (op in ops) when (op) {
        is P -> drawPath(PathParser().parsePathString(op.d).toPath(), c, style = if (op.fill) Fill else st)
        is C -> drawCircle(c, op.r, Offset(op.x, op.y), style = if (op.fill) Fill else st)
        is R -> drawRoundRect(c, Offset(op.x, op.y), Size(op.w, op.h), CornerRadius(op.rx), style = st)
        is E -> drawOval(c, Offset(op.x - op.rx, op.y - op.ry), Size(op.rx * 2, op.ry * 2), style = st)
        is T -> drawContext.canvas.nativeCanvas.drawText(op.text, 12f, op.y, android.graphics.Paint().apply {
            color = c.toArgb(); textSize = op.size; textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD); isAntiAlias = true
        })
    }
}

/** A flat ISO-style telltale; unknown names fall back to the warning triangle. */
@Composable
fun IsoIcon(name: String, color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    val ops = remember(name) { icons[name] ?: icons.getValue("warn") }
    Canvas(modifier.size(size)) { scale(this.size.width / 24f, pivot = Offset.Zero) { drawOps(ops, color) } }
}
