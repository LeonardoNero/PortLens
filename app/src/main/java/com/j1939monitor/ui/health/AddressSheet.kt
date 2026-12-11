package com.j1939monitor.ui.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.decode.parseName
import com.j1939monitor.model.AddressEvent
import com.j1939monitor.ui.theme.Palette

private fun hex(b: ByteArray?) = b?.joinToString(" ") { "%02X".format(it) } ?: "–"
private fun decoded(b: ByteArray?) = b?.let(::parseName)?.let { "mfr ${it.manufacturer} · fn ${it.function} · inst ${it.functionInstance} · id ${it.identity}" } ?: ""

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddressSheet(events: List<AddressEvent>, kind: String, timeLabel: (Long) -> String, onShowLog: (Int) -> Unit, onDismiss: () -> Unit) {
    val clip = LocalClipboardManager.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Bg) {
        Text(if (kind == "conflict") "Address conflicts" else "Addresses lost", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
        LazyColumn(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(events.reversed()) { e ->
                val text = buildString {
                    append("${timeLabel(e.tUs)}  SA ${e.sa}  $kind\n")
                    append("NAME A ${hex(e.nameA)}  ${decoded(e.nameA)}\n")
                    if (e.nameB != null) append("NAME B ${hex(e.nameB)}  ${decoded(e.nameB)}\n")
                    append(e.after)
                }
                Column(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(12.dp)).padding(12.dp)) {
                    Text("${timeLabel(e.tUs)} · SA ${e.sa}", color = Palette.Red, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    Text(if (e.nameB != null) "First NAME" else "NAME", color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    Text(hex(e.nameA), color = Palette.Text, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                    Text(decoded(e.nameA), color = Palette.TextDim, fontSize = 12.sp)
                    if (e.nameB != null) {
                        Text("Second NAME", color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        Text(hex(e.nameB), color = Palette.Text, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                        Text(decoded(e.nameB), color = Palette.TextDim, fontSize = 12.sp)
                    }
                    Text(e.after, color = Palette.Text, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onShowLog(e.sa) }) { Text("Show in log") }
                        OutlinedButton(onClick = { clip.setText(AnnotatedString(text)) }) { Text("Copy") }
                    }
                }
            }
        }
    }
}
