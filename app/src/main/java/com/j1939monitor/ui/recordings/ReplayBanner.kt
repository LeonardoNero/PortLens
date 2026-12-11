package com.j1939monitor.ui.recordings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.ui.ReplayState
import com.j1939monitor.ui.theme.Palette

/** Shown on every screen while a recording replays. */
@Composable
fun ReplayBanner(r: ReplayState, timeLabel: (Long) -> String, onSeek: (Long) -> Unit, onBack: () -> Unit) {
    val pos by r.control.positionUs.collectAsState()
    val speed by r.control.speed.collectAsState()
    var dragging by remember(r.file) { mutableStateOf<Float?>(null) }
    val span = (r.lastUs - r.firstUs).coerceAtLeast(1).toFloat()
    Column(Modifier.fillMaxWidth().background(Palette.Amber.copy(alpha = 0.16f)).padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { r.control.speed.value = if (speed == 0) 1 else 0 }) {
                Icon(if (speed == 0) Icons.Filled.PlayArrow else Icons.Filled.Pause, contentDescription = if (speed == 0) "Play" else "Pause", tint = Palette.Text)
            }
            Column(Modifier.weight(1f)) {
                Text("Replay · ${r.file.nameWithoutExtension}", color = Palette.Amber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("${timeLabel(pos)}  ·  ${fmt(pos - r.firstUs)} of ${fmt(r.lastUs - r.firstUs)}", color = Palette.TextDim, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
            TextButton(onClick = { r.control.speed.value = if (speed == 4) 1 else 4; if (speed == 0) r.control.speed.value = 4 }) {
                Text(if (speed == 4) "4×" else "1×", color = Palette.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onBack) { Text("Back to live", color = Palette.Accent, fontSize = 13.sp) }
        }
        Slider(
            value = dragging ?: ((pos - r.firstUs) / span).coerceIn(0f, 1f),
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { onSeek(r.firstUs + (it * span).toLong()) }; dragging = null },
            colors = SliderDefaults.colors(thumbColor = Palette.Amber, activeTrackColor = Palette.Amber),
            modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 2.dp),
        )
    }
}

internal fun fmt(us: Long): String { val s = us / 1_000_000; return "%d:%02d".format(s / 60, s % 60) }
