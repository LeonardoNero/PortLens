package com.j1939monitor.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.j1939monitor.ui.dash.DashScreen
import com.j1939monitor.ui.faults.FaultsScreen
import com.j1939monitor.ui.log.LogScreen
import com.j1939monitor.ui.health.HealthScreen
import com.j1939monitor.ui.recordings.RecordingsScreen
import com.j1939monitor.ui.playground.PlaygroundScreen
import com.j1939monitor.ui.recordings.ReplayBanner
import com.j1939monitor.ui.baseline.BaselineScreen
import com.j1939monitor.ui.modules.ModulesScreen
import com.j1939monitor.ui.timeline.TimelineScreen
import com.j1939monitor.ui.live.LiveScreen
import com.j1939monitor.ui.settings.SettingsGroup
import com.j1939monitor.ui.settings.SettingsScreen
import com.j1939monitor.ui.theme.Palette

enum class Screen(val title: String, val plan: Int, val settingsGroup: SettingsGroup) {
    LIVE("Live", 1, SettingsGroup.LIVE),
    DASH("Dashboard", 3, SettingsGroup.DASHBOARD),
    FAULTS("Faults", 4, SettingsGroup.CONNECTION),
    LOG("Log", 4, SettingsGroup.CONNECTION),
    HEALTH("Health", 5, SettingsGroup.HEALTH),
    MODULES("Modules", 6, SettingsGroup.CONNECTION),
    TIMELINE("Timeline", 6, SettingsGroup.CONNECTION),
    BASELINE("Baseline", 7, SettingsGroup.CONNECTION),
    RECORDINGS("Recordings", 7, SettingsGroup.CONNECTION),
    PLAYGROUND("Playground", 8, SettingsGroup.PLAYGROUND),
    EMULATE("Emulate", 9, SettingsGroup.PLAYGROUND),
}

private val tabs = listOf(
    Screen.LIVE to Icons.Filled.Sensors,
    Screen.DASH to Icons.Filled.Speed,
    Screen.FAULTS to Icons.Filled.ReportProblem,
    Screen.LOG to Icons.AutoMirrored.Filled.ListAlt,
    Screen.HEALTH to Icons.Filled.MonitorHeart,
)
private val overflow = listOf(Screen.MODULES, Screen.TIMELINE, Screen.BASELINE, Screen.RECORDINGS, Screen.PLAYGROUND, Screen.EMULATE)

@Composable
fun App(vm: BusViewModel = viewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val message by vm.sourceMessage.collectAsStateWithLifecycle()
    val dash by vm.dash.collectAsStateWithLifecycle()
    val faults by vm.faults.collectAsStateWithLifecycle()
    val phoneSas by vm.phoneSas.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(Screen.LIVE) }
    var lastTab by rememberSaveable { mutableStateOf(Screen.LIVE) }
    var settingsAt by rememberSaveable { mutableStateOf<SettingsGroup?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val saveable = rememberSaveableStateHolder()

    val view = LocalView.current
    // Leaving the app stops emulation and disarms Transmit; a rotation doesn't.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations != true) vm.appLeft()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    DisposableEffect(settings.keepScreenOn) {
        view.keepScreenOn = settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(enabled = settingsAt != null || screen in overflow) {
        if (settingsAt != null) settingsAt = null else screen = lastTab
    }
    // Back from a main tab leaves the app: that is Quit, which disconnects. Ask first when it would cut a link.
    var quitStep by remember { mutableStateOf(0) }
    val quitNow = { quitStep = 0; vm.quit { activity?.finishAndRemoveTask() } }
    val askQuit = { if (vm.quitRisk().let { it.connected || it.emulating }) quitStep = 1 else quitNow() }
    BackHandler(enabled = settingsAt == null && screen !in overflow) { askQuit() }
    if (quitStep > 0) {
        val risk = vm.quitRisk()
        val second = quitStep == 2
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { quitStep = 0 },
            title = { Text(when { second -> "Stop emulating and quit?"; risk.emulating -> "The phone is emulating a module"; else -> "Quit and disconnect?" }) },
            text = {
                Text(when {
                    second -> "The module the phone stands in for goes silent on the bus straight away. Other modules may log a fault for it. This is your last chance to cancel."
                    risk.emulating -> "Quitting stops emulation${if (risk.connected) " and disconnects ${risk.adapterName ?: "the adapter"}" else ""}."
                    else -> "This disconnects ${risk.adapterName ?: "the adapter"} and closes the app."
                }, color = Palette.TextDim)
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { if (risk.emulating && !second) quitStep = 2 else quitNow() }) {
                    Text(if (risk.emulating && !second) "Continue" else "Quit", color = Palette.Red)
                }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { quitStep = 0 }) { Text("Cancel") } },
        )
    }

    Scaffold(
        containerColor = Palette.Bg,
        topBar = {
            Row(
                Modifier.fillMaxWidth().background(Palette.Bg).statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val back = settingsAt != null || screen in overflow
                if (back) {
                    IconButton(onClick = { if (settingsAt != null) settingsAt = null else screen = lastTab }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Palette.Text)
                    }
                }
                Text(
                    if (settingsAt != null) "Settings" else screen.title,
                    color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(start = if (back) 4.dp else 12.dp),
                )
                if (settingsAt == null) {
                    IconButton(onClick = { settingsAt = screen.settingsGroup }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Palette.Text)
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More screens", tint = Palette.Text)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            overflow.forEach { s ->
                                DropdownMenuItem(text = { Text(s.title) }, onClick = { menuOpen = false; screen = s })
                            }
                            androidx.compose.material3.HorizontalDivider()
                            DropdownMenuItem(text = { Text("Quit and disconnect", color = Palette.Red) }, onClick = { menuOpen = false; askQuit() })
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (settingsAt == null) {
                NavigationBar(containerColor = Palette.Surface) {
                    tabs.forEach { (s, icon) -> TabItem(s, icon, selected = screen == s) { screen = s; lastTab = s } }
                }
            }
        },
    ) { pad ->
        val replayNow by vm.replay.collectAsStateWithLifecycle()
        val r = replayNow
        Column(Modifier.padding(pad).fillMaxSize()) {
        if (r != null && settingsAt == null) ReplayBanner(r, vm.timeLabel, vm::seek, vm::backToLive)
        // While the phone sends as a module, Stop is on every screen.
        if (phoneSas.isNotEmpty()) androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().background(Palette.Amber.copy(alpha = 0.15f)).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text("Phone is sending as SA ${phoneSas.joinToString()}", color = Palette.Amber, fontSize = 13.sp, modifier = Modifier.weight(1f))
            androidx.compose.material3.TextButton(onClick = { vm.stopEmulation() }) { Text("Stop", color = Palette.Amber) }
        }
        val mod = Modifier.weight(1f).fillMaxWidth()
        val at = settingsAt
        if (at != null) {
            SettingsScreen(at, vm, mod)
        } else {
            // Keeps each pane's saved UI state (expanded rows, search) while another screen is showing.
            saveable.SaveableStateProvider(screen.name) {
                when (screen) {
                    Screen.LIVE -> LiveScreen(live, message, settings.highlightChanged, mod, phone = phoneSas) { f -> vm.setLogFilter(f); vm.setPaused(false); screen = Screen.LOG; lastTab = Screen.LOG }
                    Screen.DASH -> DashScreen(dash, settings.gaugeColumns, message, vm, mod)
                    Screen.FAULTS -> FaultsScreen(faults, message, vm, mod)
                    Screen.LOG -> LogScreen(vm, message, mod)
                    Screen.MODULES -> ModulesScreen(vm, message, onShowLog = { f -> vm.setLogFilter(f); vm.setPaused(false); screen = Screen.LOG; lastTab = Screen.LOG }, modifier = mod)
                    Screen.TIMELINE -> TimelineScreen(vm, onShowLog = { f -> vm.setLogFilter(f); vm.setPaused(false); screen = Screen.LOG; lastTab = Screen.LOG }, modifier = mod)
                    Screen.RECORDINGS -> RecordingsScreen(vm, mod)
                    Screen.PLAYGROUND -> PlaygroundScreen(vm, onOpenSafety = { settingsAt = SettingsGroup.PLAYGROUND }, onEmulate = { screen = Screen.EMULATE }, modifier = mod)
                    Screen.EMULATE -> com.j1939monitor.ui.emulate.EmulateScreen(vm, onPlayground = { screen = Screen.PLAYGROUND }, modifier = mod)
                    Screen.BASELINE -> BaselineScreen(vm, mod)
                    Screen.HEALTH -> HealthScreen(vm, message, onShowLog = { f -> vm.setLogFilter(f); vm.setPaused(false); screen = Screen.LOG; lastTab = Screen.LOG }, modifier = mod)
                    else -> Placeholder(screen.title, "Arrives in build step ${screen.plan}", mod)
                }
            }
        }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(s: Screen, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(s.title, fontSize = 11.sp) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = Palette.Accent, selectedTextColor = Palette.Accent,
            unselectedIconColor = Palette.TextDim, unselectedTextColor = Palette.TextDim,
            indicatorColor = Palette.Accent.copy(alpha = 0.15f),
        ),
    )
}
