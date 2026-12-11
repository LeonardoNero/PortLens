package com.j1939monitor.ui.dash

import android.os.SystemClock
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.dash.DashSystem
import com.j1939monitor.dash.DoubleDoubleTap
import com.j1939monitor.dash.GaugeKey
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.DashState
import com.j1939monitor.ui.Placeholder
import com.j1939monitor.ui.theme.Palette

@Composable
fun DashScreen(state: DashState?, columns: Int, message: String?, vm: BusViewModel, modifier: Modifier = Modifier) {
    var system by rememberSaveable { mutableStateOf<String?>(null) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val tappers = remember { mutableMapOf<GaugeKey, DoubleDoubleTap>() }

    if (state == null) {
        Placeholder(message ?: "Connecting…", if (message == null) "Waiting for the first frames" else "Choose Simulated vehicle in Settings to see data now.", modifier)
        return
    }
    val shown = state.gauges.filter { g -> system == null || g.system.name == system }
    val repeated = state.gauges.groupingBy { it.key.spn }.eachCount().filterValues { it > 1 }.keys

    Column(modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
            val chips = listOf<Pair<String?, String>>(null to "All") + DashSystem.entries.map { it.name to it.label }
            items(chips) { (id, label) ->
                FilterChip(
                    selected = system == id, onClick = { system = id }, label = { Text(label) },
                    modifier = Modifier.padding(end = 6.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Palette.Surface, labelColor = Palette.Text,
                        selectedContainerColor = Palette.Accent.copy(alpha = 0.25f), selectedLabelColor = Palette.Text,
                    ),
                )
            }
        }
        Text(
            "Long-press to pick values · double-tap twice to reset a range",
            fontSize = 12.sp, color = Palette.TextDim, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onLongPress = { picker = true }) }) {
            if (shown.isEmpty()) {
                Text(
                    "No gauges for this system yet. Long-press to pick values.",
                    color = Palette.TextDim, modifier = Modifier.padding(24.dp),
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(shown, key = { it.key.encode() }) { g ->
                    Gauge(
                        g, showModule = g.key.spn in repeated,
                        onTap = { detail = g.key.encode() },
                        onDoubleTap = {
                            if (tappers.getOrPut(g.key) { DoubleDoubleTap() }.onDoubleTap(SystemClock.uptimeMillis())) vm.resetSeen(g.key)
                        },
                        onLongPress = { picker = true },
                    )
                }
            }
        }
    }

    if (picker) {
        GaugePicker(
            current = state.gauges.map { it.key }, vm = vm,
            onDone = { keys -> vm.setGauges(keys); picker = false },
            onDismiss = { picker = false },
        )
    }
    detail?.let(GaugeKey::decode)?.let { key ->
        val g = state.gauges.firstOrNull { it.key == key }
        if (g == null) detail = null else GaugeDetailSheet(g, state.vin, vm, onDismiss = { detail = null })
    }
}

@Composable
internal fun SheetTitle(text: String) {
    Text(text, fontSize = 18.sp, color = Palette.Text, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
}
