package com.j1939monitor.ui.emulate

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import com.j1939monitor.emulate.Gauge
import com.j1939monitor.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * A point on the squircle scale, in a 200×200 box centred at 100,100. [t] runs 0..1 along a 270° sweep from 225°
 * down to −45°; the radius is stretched by k(θ) = 1 / (|cosθ|ⁿ + |sinθ|ⁿ)^(1/n) so the scale follows the outline.
 */
fun squirclePoint(t: Double, r: Double, n: Double = 4.0): Pair<Double, Double> {
    val th = Math.toRadians(225.0 - 270.0 * t)
    val c = cos(th); val s = sin(th)
    val k = 1.0 / (abs(c).pow(n) + abs(s).pow(n)).pow(1.0 / n)
    return (100 + r * k * c) to (100 - r * k * s)
}

/** A point on the squircle at angle [deg] (0° = right, counter-clockwise), in the same 200×200 box. */
fun squircleAt(deg: Double, r: Double, n: Double = 4.0): Pair<Double, Double> {
    val th = Math.toRadians(deg)
    val c = cos(th); val s = sin(th)
    val k = 1.0 / (abs(c).pow(n) + abs(s).pow(n)).pow(1.0 / n)
    return (100 + r * k * c) to (100 - r * k * s)
}

/** Angle for fraction [f] along a quadrant arc of [span]° centred on [center]°; it fills clockwise. */
fun quadrantAngle(center: Double, span: Double, f: Double) = center + span / 2 - span * f.coerceIn(0.0, 1.0)

private fun squirclePath(r: Double, from: Double, to: Double, scale: Float, steps: Int = 90): Path = Path().apply {
    for (i in 0..steps) {
        val (x, y) = squirclePoint(from + (to - from) * i / steps, r)
        if (i == 0) moveTo(x.toFloat() * scale, y.toFloat() * scale) else lineTo(x.toFloat() * scale, y.toFloat() * scale)
    }
}

/** A dial whose ticks, numbers, bands and seen-range trail sit on the squircle (radii 81/70/75/58, as the mockup). */
@Composable
fun SquircleDial(g: Gauge, majors: Int = 6, label: String = "", modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(1f)) {
        val sc = size.minDimension / 200f
        fun frac(v: Double) = ((v - g.min) / (g.max - g.min)).coerceIn(0.0, 1.0)
        fun pt(t: Double, r: Double) = squirclePoint(t, r).let { (x, y) -> Offset(x.toFloat() * sc, y.toFloat() * sc) }
        // Bezel and face follow the same outline (full sweep).
        drawPath(squirclePath(97.0, -1.0 / 6, 7.0 / 6, sc, 180).apply { close() }, Palette.Divider, style = Stroke(2f * sc))
        drawPath(squirclePath(91.5, -1.0 / 6, 7.0 / 6, sc, 180).apply { close() }, Palette.Surface)
        // Bands: green to lo..hi, red from red.
        if (g.lo != null && g.hi != null) drawPath(squirclePath(84.0, frac(g.lo), frac(g.hi), sc), Palette.Green, style = Stroke(3f * sc))
        g.red?.let { drawPath(squirclePath(84.0, frac(it), 1.0, sc), Palette.Red, style = Stroke(3f * sc)) }
        g.seen?.let { drawPath(squirclePath(64.0, frac(it.start), frac(it.endInclusive), sc), Palette.Accent.copy(alpha = 0.5f), style = Stroke(4f * sc, cap = StrokeCap.Round)) }
        val minor = majors * 5
        for (i in 0..minor) {
            val t = i.toDouble() / minor
            val major = i % 5 == 0
            drawLine(if (major) Palette.Text else Palette.TextDim, pt(t, 81.0), pt(t, if (major) 70.0 else 75.0), strokeWidth = (if (major) 2f else 1f) * sc)
        }
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.rgb(201, 212, 222); textSize = 11f * sc; textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true }
        for (i in 0..majors) {
            val v = g.min + (g.max - g.min) * i / majors
            val p = pt(i.toDouble() / majors, 58.0)
            drawContext.canvas.nativeCanvas.drawText(if (g.max >= 1000) "${(v / 1000).let { if (it % 1.0 == 0.0) it.toInt().toString() else "%.1f".format(it) }}" else "%.0f".format(v), p.x, p.y + 4f * sc, paint)
        }
        g.value?.let { v ->
            val t = frac(v)
            drawLine(Palette.Amber, Offset(100f * sc, 100f * sc), pt(t, 78.0), strokeWidth = 3f * sc, cap = StrokeCap.Round)
            drawCircle(Palette.Amber, 5f * sc, Offset(100f * sc, 100f * sc))
        }
        if (label.isNotEmpty()) drawContext.canvas.nativeCanvas.drawText(label, 100f * sc, 140f * sc, paint)
    }
}
