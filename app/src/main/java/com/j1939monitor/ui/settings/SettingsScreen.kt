package com.j1939monitor.ui.settings

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.settings.DataSource
import com.j1939monitor.settings.Settings
import com.j1939monitor.sim.BusProfile
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.theme.Palette
import kotlinx.coroutines.launch

enum class SettingsGroup(val title: String) {
    CONNECTION("Connection"),
    DISPLAY("Display"),
    LIVE("Live decoding"),
    DASHBOARD("Dashboard"),
    HEALTH("Health & logging"),
    PLAYGROUND("Playground safety"),
    LIBRARY("Library"),
    ABOUT("About"),
}

private sealed interface Row
private data class Header(val group: SettingsGroup) : Row
private data class Toggle(val title: String, val sub: String, val get: (Settings) -> Boolean, val set: (Settings, Boolean) -> Settings) : Row
private data class Choice(val title: String, val sub: String, val selected: (Settings) -> Boolean, val apply: (Settings) -> Settings) : Row
private data class Note(val text: String) : Row
private data class Action(val title: String, val sub: String, val run: (BusViewModel) -> Unit) : Row
private data class Info(val title: String, val value: String) : Row
private data object SafetyBlock : Row
private data object AdapterPick : Row

private fun rows(): List<Row> = buildList {
    add(Header(SettingsGroup.CONNECTION))
    add(Choice("Simulated vehicle", "Read-only school bus profiles", { it.source == DataSource.SIMULATED }, { it.copy(source = DataSource.SIMULATED) }))
    add(Choice("NEXIQ adapter", "USB-Link 2 over Bluetooth, listen-only", { it.source == DataSource.ADAPTER }, { it.copy(source = DataSource.ADAPTER) }))
    add(AdapterPick)
    BusProfile.entries.forEach { p ->
        add(Choice(p.label, if (p == BusProfile.IH_CE_B67) "DPF and SCR, NOx sensors" else "EGR and DPF, no SCR", { it.profile == p }, { it.copy(profile = p) }))
    }
    add(Toggle("Fault scenario", "Adds an aftertreatment code and a silent body controller", { it.faultScenario }, { s, v -> s.copy(faultScenario = v) }))
    add(Toggle("Allow diagnostic requests", "Reads previous codes, freeze frames and IDs. Sent from address 249, no confirmation", { it.allowRequests }, { s, v -> s.copy(allowRequests = v) }))
    add(Header(SettingsGroup.DISPLAY))
    add(Toggle("US units", "°F, psi, mph, gal", { it.usUnits }, { s, v -> s.copy(usUnits = v) }))
    add(Toggle("Keep screen on", "", { it.keepScreenOn }, { s, v -> s.copy(keepScreenOn = v) }))
    add(Header(SettingsGroup.LIVE))
    add(Toggle("Show not-available SPNs", "Values the module reports as n/a or error", { it.showNa }, { s, v -> s.copy(showNa = v) }))
    add(Toggle("Highlight changed bytes", "Amber for 1 s after a byte changes", { it.highlightChanged }, { s, v -> s.copy(highlightChanged = v) }))
    add(Header(SettingsGroup.DASHBOARD))
    listOf(2, 3, 4).forEach { n ->
        add(Choice("$n gauge columns", if (n == 3) "As in the mockup" else "", { it.gaugeColumns == n }, { it.copy(gaugeColumns = n) }))
    }
    add(Action("Reset all seen ranges", "Clears the blue min/max trails on every gauge", { it.resetAllSeen() }))
    add(Header(SettingsGroup.HEALTH))
    add(Toggle("Log frames", "Every frame to a CSV file while logging is on", { it.logFrames }, { s, v -> s.copy(logFrames = v) }))
    add(Toggle("Log events", "Address problems, new codes and source changes to a text file", { it.logEvents }, { s, v -> s.copy(logEvents = v) }))
    listOf(2.0, 3.0, 5.0).forEach { f ->
        add(Choice("Missed message at ${f.toInt()}× the normal interval", if (f == 3.0) "Default" else if (f == 2.0) "Stricter" else "Looser", { it.gapFactor == f }, { it.copy(gapFactor = f) }))
    }
    listOf(50, 200, 1000).forEach { mb ->
        add(Choice("Keep up to ${if (mb >= 1000) "1 GB" else "$mb MB"} of logs", "Oldest files are deleted first", { it.maxLogMb == mb }, { it.copy(maxLogMb = mb) }))
    }
    add(Note("Log folder: app storage › logs. Use Share on the Health tab to copy files off the phone."))
    add(Header(SettingsGroup.PLAYGROUND))
    add(SafetyBlock)
    add(Header(SettingsGroup.LIBRARY))
    add(Note("Labelled messages live on the Playground, grouped by the make from the VIN. Export and Import are there too."))
    add(Header(SettingsGroup.ABOUT))
    add(Info("App version", "0.1.0"))
}

@Composable
fun SettingsScreen(start: SettingsGroup, vm: BusViewModel, modifier: Modifier = Modifier) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val all = rows()
    val headerIndex = all.withIndex().filter { it.value is Header }.associate { (it.value as Header).group to it.index }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(start) { listState.scrollToItem(headerIndex.getValue(start)) }
    val current by remember {
        derivedStateOf {
            val first = listState.firstVisibleItemIndex
            headerIndex.entries.filter { it.value <= first }.maxByOrNull { it.value }?.key ?: start
        }
    }

    Column(modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
            items(SettingsGroup.entries) { g ->
                FilterChip(
                    selected = g == current,
                    onClick = { scope.launch { listState.animateScrollToItem(headerIndex.getValue(g)) } },
                    label = { Text(g.title) },
                    modifier = Modifier.padding(end = 6.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Palette.Surface, labelColor = Palette.Text,
                        selectedContainerColor = Palette.Accent.copy(alpha = 0.25f), selectedLabelColor = Palette.Text,
                    ),
                )
            }
        }
        LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            items(all.size) { i ->
                when (val r = all[i]) {
                    is Header -> Text(
                        r.group.title.uppercase(), color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp, modifier = Modifier.padding(top = 20.dp, bottom = 6.dp),
                    )
                    is Toggle -> SettingRow(r.title, r.sub, onClick = { vm.updateSettings { r.set(it, !r.get(it)) } }) {
                        Switch(
                            checked = r.get(settings), onCheckedChange = { v -> vm.updateSettings { r.set(it, v) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent),
                        )
                    }
                    is Choice -> SettingRow(r.title, r.sub, onClick = { vm.updateSettings(r.apply) }) {
                        RadioButton(
                            selected = r.selected(settings), onClick = { vm.updateSettings(r.apply) },
                            colors = RadioButtonDefaults.colors(selectedColor = Palette.Accent),
                        )
                    }
                    is Note -> Text(r.text, color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                    is Action -> SettingRow(r.title, r.sub, onClick = { r.run(vm) }) {}
                    is Info -> SettingRow(r.title, "", onClick = null) { Text(r.value, color = Palette.TextDim) }
                    SafetyBlock -> com.j1939monitor.ui.playground.SafetySettings(settings.safety, vm::saveSafety)
                    AdapterPick -> AdapterPicker(vm, settings.adapterName)
                }
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, sub: String, onClick: (() -> Unit)?, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .background(Palette.Surface, RoundedCornerShape(10.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Text, fontSize = 15.sp)
            if (sub.isNotEmpty()) Text(sub, color = Palette.TextDim, fontSize = 12.sp)
        }
        trailing()
    }
    androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 4.dp))
}

/** Picks the paired adapter from the phone's bonded Bluetooth devices, asking for Nearby devices permission first. */
@Composable
private fun AdapterPicker(vm: BusViewModel, current: String?) {
    var open by remember { mutableStateOf(false) }
    var devices by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    val perms = if (android.os.Build.VERSION.SDK_INT >= 31)
        arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT, android.Manifest.permission.BLUETOOTH_SCAN)
    else arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {
        vm.permissionChanged()
        if (vm.bluetoothAllowed()) { devices = vm.pairedDevices(); open = true }
    }
    SettingRow("Paired adapter", current ?: "None picked. Pair it in Android's Bluetooth settings first", onClick = {
        if (vm.bluetoothAllowed()) { devices = vm.pairedDevices(); open = true } else ask.launch(perms)
    }) { Text(if (current == null) "Pick" else "Change", color = Palette.Accent) }
    if (open) androidx.compose.material3.AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Paired Bluetooth devices") },
        text = {
            Column {
                if (devices.isEmpty()) Text("No paired devices. Pair the USB-Link 2 in Android's Bluetooth settings, then come back.", color = Palette.TextDim)
                devices.forEach { (name, mac) ->
                    Column(Modifier.fillMaxWidth().clickable {
                        vm.updateSettings { it.copy(adapterMac = mac, adapterName = name) }; open = false
                    }.padding(vertical = 10.dp)) {
                        Text(name, color = Palette.Text, fontSize = 15.sp)
                        Text(mac, color = Palette.TextDim, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { open = false }) { Text("Close") } },
    )
}
