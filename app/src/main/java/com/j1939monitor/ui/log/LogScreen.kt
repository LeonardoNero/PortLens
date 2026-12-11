package com.j1939monitor.ui.log

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.Placeholder
import com.j1939monitor.ui.theme.Palette

private val Mono = FontFamily.Monospace

@Composable
fun LogScreen(vm: BusViewModel, message: String?, modifier: Modifier = Modifier) {
    val state by vm.log.collectAsStateWithLifecycle()
    val text by vm.logText.collectAsStateWithLifecycle()
    val error by vm.logError.collectAsStateWithLifecycle()
    val paused by vm.paused.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val s = state
    if (s == null) {
        Placeholder(message ?: "Connecting…", if (message == null) "Waiting for the first frames" else "Choose Simulated vehicle in Settings to see data now.", modifier)
        return
    }
    // The list is a sliding window, so reading older rows needs the window held still:
    // scrolling up away from the bottom pauses it, and scrolling back to the bottom resumes it.
    var autoPaused by remember { mutableStateOf(false) }
    var wasScrolling by remember { mutableStateOf(false) }
    LaunchedEffect(list.isScrollInProgress) {
        if (list.isScrollInProgress || !wasScrolling) { wasScrolling = list.isScrollInProgress; return@LaunchedEffect }
        wasScrolling = false
        val atBottom = !list.canScrollForward
        if (!atBottom && !paused) { autoPaused = true; vm.setPaused(true) }
        else if (atBottom && autoPaused) { autoPaused = false; vm.setPaused(false) }
    }
    LaunchedEffect(s.rows.lastOrNull()?.t, paused) { if (!paused && s.rows.isNotEmpty()) list.scrollToItem(s.rows.size - 1) }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text, onValueChange = vm::setLogFilter, singleLine = true, modifier = Modifier.weight(1f),
                placeholder = { Text("Filter: sa=0 pgn=EEC1 !pgn=DM1", fontFamily = Mono, fontSize = 13.sp) },
                isError = error != null,
                supportingText = { Text(error ?: "${s.rows.size} shown · ${s.buffered} buffered", fontSize = 12.sp) },
            )
            IconButton(onClick = { autoPaused = false; vm.setPaused(!paused) }) {
                Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, contentDescription = if (paused) "Resume" else "Pause", tint = Palette.Accent)
            }
        }
        val h = rememberScrollState()
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().horizontalScroll(h)) {
            items(s.rows) { r ->
                Column(Modifier.width(560.dp).padding(horizontal = 12.dp, vertical = 3.dp)) {
                    Row {
                        Text(r.t, color = Palette.TextDim, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.width(72.dp))
                        Text(r.route, color = Palette.Text, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                        Text(r.pgn, color = Palette.Accent, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                        Text(r.hex, color = Palette.Text, fontFamily = Mono, fontSize = 12.sp)
                    }
                    if (r.summary.isNotEmpty()) Text(r.summary, color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(start = 72.dp).background(Palette.Bg))
                }
            }
        }
    }
}
