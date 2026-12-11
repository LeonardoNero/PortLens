package com.j1939monitor.ui.emulate

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.j1939monitor.ui.EmuUi
import com.j1939monitor.ui.theme.Palette

/** Placeholder until Task 7 draws the rocker pack. */
@Composable
fun SwitchPack(emu: EmuUi, onSet: (String, Boolean) -> Unit, onStart: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(12.dp)) {
        emu.switches.forEach { d -> Text("${d.name}: ${if (d.id in emu.on) "on" else "off"} · ${emu.readback[d.id]?.text ?: ""}", color = Palette.Text) }
    }
}
