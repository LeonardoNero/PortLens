package com.j1939monitor.ui.dash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.dash.GaugeState
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.theme.Palette

/** Readings, normal range with its source, and this vehicle's own range for the value. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GaugeDetailSheet(g: GaugeState, vin: String?, vm: BusViewModel, onDismiss: () -> Unit) {
    var low by remember { mutableStateOf("") }
    var high by remember { mutableStateOf("") }
    val lo = low.replace(',', '.').toDoubleOrNull()
    val hi = high.replace(',', '.').toDoubleOrNull()
    val valid = lo != null && hi != null && lo < hi

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Bg) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SheetTitle(g.label)
            Text("${g.module}  ·  SA ${g.key.sa}  ·  SPN ${g.key.spn}", fontSize = 12.sp, color = Palette.TextDim)
            Line("Now", "${g.cur} ${g.unit}")
            Line("Seen", "${g.seenMin} – ${g.seenMax} ${g.unit}")
            Line("Normal", g.normalText?.let { "$it ${g.unit}" } ?: "No range known")
            g.rangeSource?.let { Text(it, fontSize = 11.sp, color = Palette.TextDim) }
            Text("Your range for this vehicle (${g.unit})", fontSize = 13.sp, color = Palette.Text, modifier = Modifier.padding(top = 10.dp))
            if (vin == null) Text("No VIN received yet, so a per-vehicle range can't be saved.", fontSize = 12.sp, color = Palette.Amber)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(low, { low = it }, enabled = vin != null, label = { Text("Low") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(high, { high = it }, enabled = vin != null, label = { Text("High") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                Button(enabled = valid && vin != null, onClick = { vm.setOverride(g.key.spn, g.baseUnit, lo!! to hi!!); onDismiss() }) { Text("Save") }
                OutlinedButton(enabled = vin != null, onClick = { vm.setOverride(g.key.spn, g.baseUnit, null); onDismiss() }) { Text("Use default") }
                OutlinedButton(onClick = { vm.resetSeen(g.key) }) { Text("Reset seen") }
            }
        }
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, fontSize = 14.sp, color = Palette.TextDim, modifier = Modifier.weight(1f))
        Text(value, fontSize = 14.sp, color = Palette.Text, fontFamily = FontFamily.Monospace)
    }
}
