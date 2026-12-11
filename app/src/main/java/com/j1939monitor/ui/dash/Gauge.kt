package com.j1939monitor.ui.dash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.dash.GaugeState
import com.j1939monitor.dash.barSpan
import com.j1939monitor.decode.fmtValue
import com.j1939monitor.ui.theme.Palette

private fun scaleText(v: Double, span: Double): String = fmtValue(v, if (span < 20) 0.1 else 1.0)

/**
 * Thermometer gauge: value on top, scale labels, then a vertical bar with the green normal band on its
 * left and the blue seen-range trail on its right. White fill, amber past the warning line.
 */
@Composable
fun Gauge(
    g: GaugeState, showModule: Boolean,
    onTap: () -> Unit, onDoubleTap: () -> Unit, onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .background(Palette.Surface, RoundedCornerShape(12.dp))
            .pointerInput(g.key) {
                detectTapGestures(onTap = { onTap() }, onDoubleTap = { onDoubleTap() }, onLongPress = { onLongPress() })
            }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            g.value, fontFamily = FontFamily.Monospace, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            color = if (g.warning) Palette.Amber else Palette.Text, maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.height(110.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                val span = g.max - g.min
                Text(scaleText(g.max, span), fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Palette.TextDim)
                Text(scaleText(g.min, span), fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Palette.TextDim)
            }
            Spacer(Modifier.width(4.dp))
            GaugeBar(g, Modifier.width(26.dp).fillMaxHeight())
        }
        Spacer(Modifier.height(6.dp))
        Text(g.label, fontSize = 12.sp, color = Color(0xFFC9D4DE), textAlign = TextAlign.Center, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(g.unit, fontSize = 11.sp, color = Palette.TextDim)
        if (showModule) Text(g.module, fontSize = 10.sp, color = Palette.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (g.generic) Text("generic range", fontSize = 9.sp, color = Palette.TextDim)
    }
}

@Composable
private fun GaugeBar(g: GaugeState, modifier: Modifier) {
    Canvas(modifier) {
        val h = size.height
        val band = 4.dp.toPx(); val gap = 3.dp.toPx(); val barW = 14.dp.toPx(); val trail = 2.dp.toPx()
        val barL = band + gap
        val r = CornerRadius(barW / 2)
        fun y(f: Float) = h * (1 - f)

        g.normal?.let { n ->
            val (top, height) = barSpan(n.start, n.endInclusive, h, 2f)
            drawRect(Palette.Green, Offset(0f, top), Size(band, height))
        }
        drawRoundRect(Palette.Bg, Offset(barL, 0f), Size(barW, h), r)
        g.fraction?.let { f ->
            if (f > 0f) drawRoundRect(if (g.warning) Palette.Amber else Color.White, Offset(barL, y(f)), Size(barW, h * f), r)
        }
        drawRoundRect(Palette.Divider, Offset(barL, 0f), Size(barW, h), r, style = Stroke(1.dp.toPx()))
        g.warnFraction?.let { w -> drawRect(Palette.Amber, Offset(barL, y(w) - 1.dp.toPx()), Size(barW, 2.dp.toPx())) }
        g.seen?.let { s ->
            val (top, height) = barSpan(s.start, s.endInclusive, h, trail)
            drawRect(Palette.Accent, Offset(barL + barW + gap, top), Size(trail, height))
        }
    }
}
