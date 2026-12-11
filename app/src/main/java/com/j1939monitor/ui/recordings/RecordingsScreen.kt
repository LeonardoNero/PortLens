package com.j1939monitor.ui.recordings

import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.RecordingInfo
import com.j1939monitor.ui.theme.Palette
import kotlinx.coroutines.delay
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun RecordingsScreen(vm: BusViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val rec by vm.recording.collectAsStateWithLifecycle()
    val list by vm.recordings.collectAsStateWithLifecycle()
    val msg by vm.recMessage.collectAsStateWithLifecycle()
    val replay by vm.replay.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf<File?>(null) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { vm.refreshRecordings() }
    LaunchedEffect(rec.running) { while (rec.running) { now = System.currentTimeMillis(); delay(1000) } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "import.log"
            vm.importFile(uri, name)
        }
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(12.dp)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { if (rec.running) vm.stopRecording() else vm.startRecording() },
                        enabled = rec.running || replay == null,
                        colors = ButtonDefaults.buttonColors(containerColor = if (rec.running) Palette.Red else Palette.Accent),
                    ) { Text(if (rec.running) "Stop" else "Record") }
                    if (rec.running) {
                        OutlinedButton(onClick = { vm.mark("Mark ${rec.marks + 1}") }, modifier = Modifier.padding(start = 8.dp)) { Text("Mark") }
                        Text("${fmt((now - rec.startedMs) * 1000)}  ·  ${size(rec.bytes)}", color = Palette.Text, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                Text(
                    when {
                        rec.error != null -> rec.error!!
                        rec.running -> "Recording every frame on the bus. Marks: ${rec.marks}."
                        replay != null -> "Recording is off during a replay."
                        else -> "Records the whole bus to a file you can replay, share or use as a baseline."
                    },
                    color = if (rec.error != null) Palette.Red else Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
                )
                OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }, modifier = Modifier.padding(top = 8.dp)) { Text("Import candump or recording…") }
                msg?.let { Text(it, color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
        if (list.isEmpty()) item { Text("No recordings yet.", color = Palette.TextDim, fontSize = 14.sp, modifier = Modifier.padding(8.dp)) }
        items(list, key = { it.file.path }) { r ->
            Item(r, isBaseline = settings.baselineFile == r.file.name, isReplaying = replay?.file == r.file,
                onReplay = { vm.replay(r.file) }, onBaseline = { vm.setBaseline(if (settings.baselineFile == r.file.name) null else r.file) },
                onShare = {
                    val uri = FileProvider.getUriForFile(ctx, "com.j1939monitor.files", r.file)
                    val send = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(Intent.createChooser(send, "Share recording"))
                },
                onDelete = { confirmDelete = r.file })
        }
    }
    confirmDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${f.name}?") },
            text = { Text("The recording is removed from the phone. This can't be undone.") },
            confirmButton = { TextButton(onClick = { vm.deleteRecording(f); confirmDelete = null }) { Text("Delete", color = Palette.Red) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Item(r: RecordingInfo, isBaseline: Boolean, isReplaying: Boolean, onReplay: () -> Unit, onBaseline: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.file.nameWithoutExtension, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (isBaseline) Text("Baseline", color = Palette.Green, fontSize = 12.sp)
        }
        Text(
            listOfNotNull(r.startWallMs.takeIf { it > 0 }?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)) }, r.source, size(r.bytes)).joinToString("  ·  "),
            color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp),
        )
        Row(Modifier.padding(top = 4.dp)) {
            TextButton(onClick = onReplay, enabled = !isReplaying) { Text(if (isReplaying) "Replaying" else "Replay") }
            TextButton(onClick = onBaseline) { Text(if (isBaseline) "Clear baseline" else "Set as baseline") }
            TextButton(onClick = onShare) { Text("Share") }
            TextButton(onClick = onDelete) { Text("Delete", color = Palette.Red) }
        }
    }
}

private fun size(b: Long) = if (b < 1 shl 20) "%.0f KB".format(b / 1024.0) else "%.1f MB".format(b / 1048576.0)
