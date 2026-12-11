package com.j1939monitor.ui.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.model.LiveSnapshot
import com.j1939monitor.ui.theme.Palette

private val Mono = FontFamily.Monospace

@Composable
fun LiveHeader(s: LiveSnapshot, compact: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(Palette.Surface).padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp)) {
        if (compact) {
            val parts = listOfNotNull(s.make ?: s.vin, s.rpm, s.speed, if (s.dtcCount > 0) "${s.dtcCount} DTC" else null)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(Palette.Green)
                Text(parts.joinToString("  ·  "), color = Palette.Text, fontFamily = Mono, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    s.make ?: "Unknown make", color = Palette.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text(
                    "${"%,.0f".format(s.fps)} fr/s · ${"%.0f".format(s.busLoadPct)}%",
                    color = Palette.TextDim, fontFamily = Mono, fontSize = 12.sp,
                )
            }
            Text(s.vin ?: "Waiting for VIN…", color = Palette.TextDim, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(Palette.Green)
                Text(s.sourceLabel, color = Palette.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                KeyValue("RPM", s.rpm, Modifier.weight(1f))
                KeyValue("Speed", s.speed, Modifier.weight(1f))
                KeyValue("Coolant", s.coolant, Modifier.weight(1f))
                KeyValue("DTCs", s.dtcCount.toString(), Modifier.weight(0.7f), if (s.dtcCount > 0) Palette.Amber else Palette.Text)
            }
        }
        if (s.dtcCount > 0) {
            val red = "RedStop" in s.lamps
            val lamps = s.lamps.joinToString(", ") { if (it == "RedStop") "Red stop" else it }
            Box(
                Modifier.fillMaxWidth().padding(top = 8.dp)
                    .background(if (red) Palette.Red else Palette.Amber, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    "${s.dtcCount} active fault${if (s.dtcCount > 1) "s" else ""}" + if (lamps.isNotEmpty()) "  ·  $lamps lamp" else "",
                    color = Palette.Bg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun Dot(color: androidx.compose.ui.graphics.Color) {
    Box(Modifier.size(8.dp).background(color, CircleShape))
    Spacer(Modifier.width(8.dp))
}

@Composable
private fun KeyValue(label: String, value: String?, modifier: Modifier, color: androidx.compose.ui.graphics.Color = Palette.Text) {
    Column(modifier.background(Palette.Bg, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 6.dp)) {
        val number = value?.substringBefore(' ') ?: "–"
        val unit = value?.substringAfter(' ', "").orEmpty()
        Text(if (unit.isEmpty() || label == "RPM") label else "$label $unit", color = Palette.TextDim, fontSize = 11.sp, maxLines = 1)
        Text(number, color = color, fontFamily = Mono, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
