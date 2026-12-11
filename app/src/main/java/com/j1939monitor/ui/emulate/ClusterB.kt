package com.j1939monitor.ui.emulate

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.j1939monitor.emulate.ClusterView
import com.j1939monitor.ui.theme.Palette

/** Placeholder until Task 6 draws the digital cluster. */
@Composable
fun ClusterB(view: ClusterView?, usUnits: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.padding(12.dp)) {
        if (view == null) { Text("Waiting for data", color = Palette.TextDim); return@Column }
        Text("Speed ${view.speed.value ?: "—"} ${view.speedUnit} · RPM ${view.rpm.value ?: "—"}", color = Palette.Text)
        view.tiles.forEach { Text("${it.label}: ${it.text}", color = Palette.Text) }
    }
}
