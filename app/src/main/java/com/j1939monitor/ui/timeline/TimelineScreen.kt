package com.j1939monitor.ui.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.j1939monitor.model.EventKind
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.theme.Palette

private fun colorOf(k: EventKind) = when (k) {
    EventKind.BUS -> Palette.Amber
    EventKind.MODULE -> Palette.Red
    EventKind.FAULTS -> Palette.Amber
    EventKind.ADAPTER -> Palette.Red
    EventKind.SOURCE -> Palette.Accent
    EventKind.TRANSMIT -> Palette.Amber
}

@Composable
fun TimelineScreen(vm: BusViewModel, onShowLog: (String) -> Unit, modifier: Modifier = Modifier) {
    val events by vm.events.collectAsStateWithLifecycle()
    var hidden by rememberSaveable { mutableStateOf(setOf<String>()) }
    val shown = events.filter { it.kind.name !in hidden }
    Column(modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
            items(EventKind.entries) { k ->
                val on = k.name !in hidden
                FilterChip(
                    selected = on, onClick = { hidden = if (on) hidden + k.name else hidden - k.name },
                    label = { Text("${k.label} · ${events.count { it.kind == k }}") }, modifier = Modifier.padding(end = 6.dp),
                    colors = FilterChipDefaults.filterChipColors(containerColor = Palette.Surface, labelColor = Palette.TextDim,
                        selectedContainerColor = colorOf(k).copy(alpha = 0.2f), selectedLabelColor = Palette.Text),
                )
            }
        }
        if (shown.isEmpty()) Text("No events yet.", color = Palette.TextDim, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
        LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
            items(shown) { e ->
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = e.sa != null) { onShowLog("sa=${e.sa}") }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(vm.timeLabel(e.tUs), color = Palette.TextDim, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.width(70.dp))
                    Spacer(Modifier.size(10.dp).background(colorOf(e.kind), CircleShape))
                    Text(e.text, color = Palette.Text, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
    }
}
