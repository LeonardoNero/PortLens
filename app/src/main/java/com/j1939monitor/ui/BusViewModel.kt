package com.j1939monitor.ui

import com.j1939monitor.emulate.cluster
import com.j1939monitor.emulate.recentlyHeard
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.j1939monitor.model.BusModel
import com.j1939monitor.model.LiveSnapshot
import com.j1939monitor.model.SourceClock
import com.j1939monitor.model.snapshot
import com.j1939monitor.settings.DataSource
import com.j1939monitor.settings.Settings
import com.j1939monitor.settings.SettingsStore
import com.j1939monitor.sim.SimSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.j1939monitor.dash.GaugeKey
import com.j1939monitor.dash.GaugeState
import com.j1939monitor.dash.PickerRow
import com.j1939monitor.dash.dashSnapshot
import com.j1939monitor.dash.defaultSelection
import com.j1939monitor.dash.pickerRows
import com.j1939monitor.dash.resetSeen
import com.j1939monitor.decode.Units
import com.j1939monitor.logging.LogWriter
import com.j1939monitor.model.HealthState
import com.j1939monitor.model.BusEvent
import com.j1939monitor.model.EventBook
import com.j1939monitor.model.Link
import com.j1939monitor.model.ModuleCard
import com.j1939monitor.model.moduleSnapshot
import com.j1939monitor.model.healthSnapshot
import com.j1939monitor.model.FaultState
import com.j1939monitor.model.LogFilter
import com.j1939monitor.model.LogRow
import com.j1939monitor.model.faultSnapshot
import com.j1939monitor.model.parseFilter
import com.j1939monitor.model.toLogRow
import com.j1939monitor.bus.FrameSource
import com.j1939monitor.bus.RequestGate
import com.j1939monitor.bus.RequestResult
import com.j1939monitor.recording.Baseline
import com.j1939monitor.playground.ccvs
import com.j1939monitor.recording.BaselineDiff
import com.j1939monitor.recording.Recording
import com.j1939monitor.recording.RecordingFile
import com.j1939monitor.recording.RecordingWriter
import com.j1939monitor.recording.ReplayControl
import com.j1939monitor.recording.ReplaySource
import com.j1939monitor.recording.diff
import com.j1939monitor.recording.importRecording
import kotlinx.coroutines.flow.combine

data class RecordingState(val running: Boolean, val startedMs: Long, val bytes: Long, val marks: Int, val error: String?)

enum class EmuKind(val label: String) {
    PROFILE("Generated from the simulator profile"),
    RECORDING("Replayed from a recording"),
    SWITCHES("Switch panel"),
}

/** What the Emulate screen shows. */
data class EmuUi(
    val state: com.j1939monitor.emulate.EmuState = com.j1939monitor.emulate.EmuState.Idle,
    val kind: EmuKind? = null,
    val sa: Int? = null,
    val label: String? = null,
    val pulled: Boolean = false,
    val switches: List<com.j1939monitor.emulate.SwitchDef> = emptyList(),
    val on: Set<String> = emptySet(),
    val readback: Map<String, com.j1939monitor.emulate.Readback> = emptyMap(),
    val message: String? = null,
)

/** Instrument cluster #1. */
const val CLUSTER_SA = 23

data class QuitRisk(val connected: Boolean, val emulating: Boolean, val adapterName: String?)

data class LearnUi(
    val step: com.j1939monitor.emulate.LearnStep = com.j1939monitor.emulate.LearnStep.IDLE,
    val candidates: List<com.j1939monitor.emulate.LearnCandidate> = emptyList(),
)

data class RecordingInfo(val file: java.io.File, val startWallMs: Long, val source: String, val bytes: Long)

class ReplayState(val file: java.io.File, val source: String, val firstUs: Long, val lastUs: Long, val marks: List<Pair<Long, String>>, val control: ReplayControl)

data class BaselineState(val name: String, val diff: BaselineDiff?, val error: String?)

private data class ReplayReq(val file: java.io.File, val startUs: Long)

data class CaptureState(val running: Boolean, val learning: Boolean, val events: List<com.j1939monitor.playground.CaptureEvent>, val autoFind: Boolean = false)

/** Live interlock inputs and whether the source can send at all. */
data class GateStatus(
    val ccvs: com.j1939monitor.playground.Ccvs?, val canSend: Boolean,
    /** Sends go to a real vehicle through the adapter. */
    val realBus: Boolean = false,
)

data class ModulesState(val cards: List<ModuleCard>, val links: List<Link>)

data class LoggingState(val running: Boolean, val startedMs: Long, val files: Int, val bytes: Long, val error: String?)

data class LogState(val rows: List<LogRow>, val buffered: Int)

data class DashState(val gauges: List<GaugeState>, val usingDefault: Boolean, val vin: String?)

private data class SourceKey(val source: DataSource, val profile: com.j1939monitor.sim.BusProfile, val faults: Boolean, val mac: String?, val name: String?)

class BusViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)

    val settings: StateFlow<Settings> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    private val _permTick = MutableStateFlow(0)

    private val _live = MutableStateFlow<LiveSnapshot?>(null)
    val live: StateFlow<LiveSnapshot?> = _live.asStateFlow()

    private val _dash = MutableStateFlow<DashState?>(null)
    val dash: StateFlow<DashState?> = _dash.asStateFlow()

    private val _faults = MutableStateFlow<FaultState?>(null)
    val faults: StateFlow<FaultState?> = _faults.asStateFlow()

    private val _log = MutableStateFlow<LogState?>(null)
    val log: StateFlow<LogState?> = _log.asStateFlow()
    private val _logText = MutableStateFlow("")
    val logText: StateFlow<String> = _logText.asStateFlow()
    private val _logError = MutableStateFlow<String?>(null)
    val logError: StateFlow<String?> = _logError.asStateFlow()
    @Volatile private var logFilter = LogFilter.NONE
    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    private val _modules = MutableStateFlow<ModulesState?>(null)
    val modules: StateFlow<ModulesState?> = _modules.asStateFlow()
    private val _events = MutableStateFlow<List<BusEvent>>(emptyList())
    val events: StateFlow<List<BusEvent>> = _events.asStateFlow()

    private val _health = MutableStateFlow<HealthState?>(null)
    val health: StateFlow<HealthState?> = _health.asStateFlow()
    private val _logging = MutableStateFlow(LoggingState(false, 0, 0, 0, null))
    val logging: StateFlow<LoggingState> = _logging.asStateFlow()
    /** Source time (µs) to a wall-clock label for the current source. */
    @Volatile var timeLabel: (Long) -> String = { "" }; private set
    @Volatile var connectedAtMs = 0L; private set
    private val logDir = java.io.File(app.filesDir, "logs")
    val recDir = java.io.File(app.filesDir, "recordings")
    /** Touched only on [busDispatcher]. */
    private var recorder: RecordingWriter? = null
    private val _recording = MutableStateFlow(RecordingState(false, 0, 0, 0, null))
    val recording: StateFlow<RecordingState> = _recording.asStateFlow()
    private val _recordings = MutableStateFlow<List<RecordingInfo>>(emptyList())
    val recordings: StateFlow<List<RecordingInfo>> = _recordings.asStateFlow()
    private val _recMessage = MutableStateFlow<String?>(null)
    val recMessage: StateFlow<String?> = _recMessage.asStateFlow()

    private val _replayReq = MutableStateFlow<ReplayReq?>(null)
    private val _replay = MutableStateFlow<ReplayState?>(null)
    /** Non-null while a recording is replaying; transmit stays disabled then. */
    val replay: StateFlow<ReplayState?> = _replay.asStateFlow()
    private var loadedRec: Pair<String, Recording>? = null

    // ---- Playground ----
    private val _armed = MutableStateFlow(false)
    /** Armed for this session only; cleared on every source change and never stored. */
    val armed: StateFlow<Boolean> = _armed.asStateFlow()
    /** Touched only on [busDispatcher]. */
    private val capture = com.j1939monitor.playground.CaptureBook()
    private val _capture = MutableStateFlow(CaptureState(false, false, emptyList()))
    val captureState: StateFlow<CaptureState> = _capture.asStateFlow()
    private val _gate = MutableStateFlow(GateStatus(null, false))
    val gateStatus: StateFlow<GateStatus> = _gate.asStateFlow()
    /** Touched only on [busDispatcher]. */
    private val gate = com.j1939monitor.playground.TransmitGate()
    /** All library work runs here, one at a time. */
    private val libDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val library by lazy { com.j1939monitor.playground.Library(java.io.File(app.filesDir, "library.tsv")) }
    /** The running source's clock, for the transmit gate. Touched only on [busDispatcher]. */
    private var gateNow: () -> Long = { 0L }
    /** The running pipeline's event book, so sends always reach the Timeline. Touched only on [busDispatcher]. */
    private var gateEvents: com.j1939monitor.model.EventBook? = null
    private val _library = MutableStateFlow<List<com.j1939monitor.playground.LibEntry>>(emptyList())
    val libraryEntries: StateFlow<List<com.j1939monitor.playground.LibEntry>> = _library.asStateFlow()
    private val _libMessage = MutableStateFlow<String?>(null)
    val libMessage: StateFlow<String?> = _libMessage.asStateFlow()

    @Volatile private var baseline: Baseline? = null
    private val _baseline = MutableStateFlow<BaselineState?>(null)
    val baselineState: StateFlow<BaselineState?> = _baseline.asStateFlow()
    /** Touched only on [busDispatcher]. */
    private var writer: LogWriter? = null

    /** The running model; touched only on [busDispatcher]. */
    private var model: BusModel? = null

    // Emulation: touched on busDispatcher only.
    private var emulator: com.j1939monitor.emulate.Emulator? = null
    private var emuSource: com.j1939monitor.emulate.EmuSource? = null
    private val _emu = MutableStateFlow(EmuUi())
    val emuState: StateFlow<EmuUi> = _emu.asStateFlow()
    private val _phoneSas = MutableStateFlow<Set<Int>>(emptySet())
    /** Addresses the phone is sending as; Live tags them PHONE. */
    val phoneSas: StateFlow<Set<Int>> = _phoneSas.asStateFlow()
    private val _cluster = MutableStateFlow<com.j1939monitor.emulate.ClusterView?>(null)
    val cluster: StateFlow<com.j1939monitor.emulate.ClusterView?> = _cluster.asStateFlow()

    // Switch learning: touched on busDispatcher only.
    private val learner = com.j1939monitor.emulate.SwitchLearner()
    private var learning = false
    private val _learn = MutableStateFlow(LearnUi())
    val learnState: StateFlow<LearnUi> = _learn.asStateFlow()

    /** Listens for a real switch: baseline first, then the user flips it on and off. Sends nothing. */
    fun learnStart() = viewModelScope.launch(busDispatcher) {
        learner.exclude = _phoneSas.value + com.j1939monitor.bus.TOOL_SA
        learner.start(gateNow()); learning = true
        _learn.value = LearnUi(com.j1939monitor.emulate.LearnStep.BASELINE, emptyList())
    }

    fun learnCancel() = viewModelScope.launch(busDispatcher) { learner.cancel(); learning = false; _learn.value = LearnUi() }

    /** Saves [c] as a learned switch for this make; it joins a running panel at once. */
    fun learnSave(c: com.j1939monitor.emulate.LearnCandidate, name: String, momentary: Boolean) {
        val bytes = c.changed.sorted().joinToString(",") { "${it + 1}" }
        val e = com.j1939monitor.playground.LibEntry(currentMake(), c.pgn, c.sa, name.trim(), "Learned from the truck",
            "byte $bytes", c.on.copyOf(minOf(8, c.on.size)), false,
            offData = c.off.takeIf { it.isNotEmpty() }?.let { it.copyOf(minOf(8, it.size)) }, momentary = momentary, da = c.da)
        saveToLibrary(e)
        viewModelScope.launch(busDispatcher) {
            learner.cancel(); learning = false; _learn.value = LearnUi()
            emuNote("Learned switch \"${e.name}\": PGN ${e.pgn} from SA ${e.sa}")
            (emuSource as? com.j1939monitor.emulate.SwitchPanel)?.let { p -> p.upsert(com.j1939monitor.emulate.learnedSwitch(e)); refreshPanel(p) }
        }
    }

    /** Marks a binding as working (or not) on this make of vehicle. */
    fun setConfirmed(d: com.j1939monitor.emulate.SwitchDef, confirmed: Boolean) {
        val e = d.learnedFrom
        if (e != null) {
            val n = e.copy(confirmed = confirmed)
            saveToLibrary(n, replacing = e)
            viewModelScope.launch(busDispatcher) {
                (emuSource as? com.j1939monitor.emulate.SwitchPanel)?.let { p -> p.upsert(d.copy(learnedFrom = n)); refreshPanel(p) }
            }
        } else {
            val key = com.j1939monitor.emulate.confirmKey(currentMake(), d.id)
            updateSettings { it.copy(confirmed = if (confirmed) it.confirmed + key else it.confirmed - key) }
        }
        viewModelScope.launch(busDispatcher) { emuNote("${d.name} marked ${if (confirmed) "confirmed" else "not confirmed"} for ${currentMake()}") }
    }

    fun forgetLearned(d: com.j1939monitor.emulate.SwitchDef) {
        val e = d.learnedFrom ?: return
        deleteFromLibrary(e)
        viewModelScope.launch(busDispatcher) { (emuSource as? com.j1939monitor.emulate.SwitchPanel)?.let { p -> p.remove(d.id); refreshPanel(p) } }
    }

    fun isConfirmed(d: com.j1939monitor.emulate.SwitchDef, s: Settings): Boolean =
        d.learnedFrom?.confirmed ?: (com.j1939monitor.emulate.confirmKey(currentMake(), d.id) in s.confirmed)

    private fun refreshPanel(p: com.j1939monitor.emulate.SwitchPanel) {
        _emu.value = _emu.value.copy(switches = p.defs, on = p.defs.filter { p.isOn(it.id) }.map { it.id }.toSet())
    }

    private fun emuNote(text: String) { gateEvents?.note(gateNow(), com.j1939monitor.model.EventKind.TRANSMIT, text) ?: logEvent(text) }

    /** The simulator, or the adapter while its link is up. */
    private fun canTransmit(src: com.j1939monitor.bus.FrameSource?) = src is SimSource ||
        (src is com.j1939monitor.adapter.AdapterSource && src.status.value.state == com.j1939monitor.adapter.AdapterStatus.State.CONNECTED)

    /** Ends emulation (bus dispatcher). */
    private fun endEmulation(reason: String) {
        val e = emulator ?: return
        e.stop(reason)
        (frameSource as? SimSource)?.pull(null)
        _phoneSas.value.forEach { sa -> (frameSource as? com.j1939monitor.adapter.AdapterSource)?.release(sa) }
        emuNote("Emulation stopped: $reason")
        emulator = null
        _phoneSas.value = emptySet()
        _emu.value = _emu.value.copy(state = e.state, pulled = false)
    }

    /**
     * The phone stands in for the instrument cluster (SA 23): it replays the cluster's own messages from the newest
     * recording that has them, or generates them from the profile. The usual gates and interlocks apply.
     */
    fun startClusterStandIn() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                _recordings.value.sortedByDescending { it.startWallMs }.firstOrNull { r ->
                    loadRecording(r.file)?.frames?.any { it.sa == CLUSTER_SA && it.pgn != 60928 } == true
                }?.file
            }
            if (file != null) startEmulation(EmuKind.RECORDING, CLUSTER_SA, file, false)
            else startEmulation(EmuKind.PROFILE, CLUSTER_SA, null, false)
        }
    }

    /** Starts emulating one module at [sa]. The UI's 1 s hold comes first. */
    fun startEmulation(kind: EmuKind, sa: Int, recFile: java.io.File?, pull: Boolean) {
        viewModelScope.launch(busDispatcher) {
            val src = frameSource
            fun refuse(why: String) { _emu.value = _emu.value.copy(message = why); emuNote("Emulation refused: $why") }
            when {
                emulator != null -> return@launch refuse("Already emulating; stop first")
                _replay.value != null -> return@launch refuse("Off during a replay")
                !canTransmit(src) -> return@launch refuse("No data source that can send. Use the simulator, or connect the adapter")
                pull && src !is SimSource -> return@launch refuse("Pull works only on the simulator. On a truck, unplug the module first")
                sa !in 0..253 -> return@launch refuse("Address must be 0 to 253")
                sa == com.j1939monitor.bus.TOOL_SA -> return@launch refuse("SA 249 is the app's own diagnostic address; pick another")
                settings.value.safety.armRequired && !_armed.value -> return@launch refuse("Not armed. Arm Transmit in the Playground first")
            }
            val s = settings.value
            val source: com.j1939monitor.emulate.EmuSource = when (kind) {
                EmuKind.PROFILE -> com.j1939monitor.emulate.ProfileEmu(s.profile, sa, s.faultScenario)
                EmuKind.RECORDING -> {
                    val rec = recFile?.let { f -> withContext(Dispatchers.IO) { loadRecording(f) } }
                        ?: return@launch refuse("Pick a recording")
                    com.j1939monitor.emulate.RecordingEmu(rec, sa)
                }
                EmuKind.SWITCHES -> {
                    val make = currentMake()
                    val learned = _library.value.filter { it.make == make && it.name.isNotBlank() }.map { com.j1939monitor.emulate.learnedSwitch(it) }
                    com.j1939monitor.emulate.SwitchPanel(sa, com.j1939monitor.emulate.Catalog.switches + learned)
                }
            }
            // The recording load above suspended: re-check that nothing changed meanwhile.
            val out = frameSource
            if (out == null || out !== src || emulator != null || _replay.value != null) return@launch refuse("The data source changed; try again")
            val m = model
            if (!pull && m != null && m.recentlyHeard(sa, gateNow()))
                return@launch refuse(if (out is SimSource) "SA $sa is on the bus. Pull it from the simulator, or pick a free address"
                    else "SA $sa is on the bus. Unplug that module first, or pick a free address")
            if (pull) (out as SimSource).pull(sa)
            (source as? com.j1939monitor.emulate.SwitchPanel)?.requestsAllowed = s.allowRequests
            val e = com.j1939monitor.emulate.Emulator(source, { settings.value.safety })
            e.start(gateNow()).forEach { out.send(it) }
            emulator = e; emuSource = source
            _phoneSas.value = setOf(sa)
            _emu.value = EmuUi(e.state, kind, sa, source.label, pull,
                (source as? com.j1939monitor.emulate.SwitchPanel)?.defs.orEmpty(), emptySet(), emptyMap(), null)
            emuNote("Emulation started: ${source.label}${if (pull) " (pulled from the simulator)" else ""}${if (out is com.j1939monitor.adapter.AdapterSource) " on the real bus" else ""}")
        }
    }

    /** The app went to the background: nothing keeps sending, and Transmit is disarmed. */
    fun appLeft() {
        _armed.value = false
        viewModelScope.launch(busDispatcher) { endEmulation("App left the screen") }
    }

    fun stopEmulation(reason: String = "Stopped by you") { viewModelScope.launch(busDispatcher) { endEmulation(reason) } }

    fun setSwitch(id: String, on: Boolean) {
        viewModelScope.launch(busDispatcher) {
            val p = emuSource as? com.j1939monitor.emulate.SwitchPanel ?: return@launch
            if (emulator == null) return@launch
            p.requestsAllowed = settings.value.allowRequests
            val d0 = p.defs.firstOrNull { it.id == id }
            if (on && d0?.requestPgn != null && !p.requestsAllowed) { emuNote("Switch ${d0.name} refused: diagnostic requests are off in Settings"); return@launch }
            p.set(id, on, gateNow())
            val d = p.defs.firstOrNull { it.id == id }
            if (d != null) emuNote("Switch ${d.name} ${if (on) "on" else "off"} (SA ${p.sa})")
            _emu.value = _emu.value.copy(on = p.defs.filter { p.isOn(it.id) }.map { it.id }.toSet())
        }
    }

    /** Called with each batch on the bus dispatcher. */
    private fun emuTick(batch: List<com.j1939monitor.bus.Frame>, now: Long, m: BusModel, replaying: Boolean) {
        val e = emulator ?: return
        batch.forEach(e::onBus)
        val out = e.tick(now, _armed.value, replaying, m.ccvs(now, _phoneSas.value))
        val src = frameSource
        out.forEach { f -> src?.send(f) }
        val st = e.state
        if (st is com.j1939monitor.emulate.EmuState.Stopped) { endEmulation(st.reason); return }
        val p = emuSource as? com.j1939monitor.emulate.SwitchPanel
        _emu.value = _emu.value.copy(state = st, on = p?.let { pp -> pp.defs.filter { pp.isOn(it.id) }.map { it.id }.toSet() } ?: emptySet())
    }
    @Volatile private var vin: String? = null
    @Volatile private var frameSource: FrameSource? = null

    /** Shown in place of data when the chosen source cannot run yet. */
    private val _adapter = MutableStateFlow<com.j1939monitor.adapter.AdapterStatus?>(null)
    /** The adapter link while the adapter is the data source. */
    val adapterStatus: StateFlow<com.j1939monitor.adapter.AdapterStatus?> = _adapter.asStateFlow()

    fun bluetoothAllowed(): Boolean = android.os.Build.VERSION.SDK_INT < 31 ||
        androidx.core.content.ContextCompat.checkSelfPermission(getApplication(), android.Manifest.permission.BLUETOOTH_CONNECT) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Paired Bluetooth devices as (name, address), adapters first. Needs [bluetoothAllowed]. */
    @android.annotation.SuppressLint("MissingPermission")
    fun pairedDevices(): List<Pair<String, String>> = runCatching {
        val bt = getApplication<Application>().getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter
        bt?.bondedDevices.orEmpty().map { (it.name ?: it.address) to it.address }
            .sortedByDescending { it.first.startsWith("USBL", ignoreCase = true) }
    }.getOrDefault(emptyList())

    /** Re-reads permission after the user answers, so a waiting adapter source starts. */
    fun permissionChanged() { _permTick.value++ }

    private val _sourceMessage = MutableStateFlow<String?>(null)
    val sourceMessage: StateFlow<String?> = _sourceMessage.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val busDispatcher = Dispatchers.Default.limitedParallelism(1)

    /** The data pipeline; cancelling it disconnects the adapter (its flow closes the link in `finally`). */
    private var pipeline: kotlinx.coroutines.Job? = null

    /** What quitting would interrupt, for the Quit confirmations. */
    fun quitRisk(): QuitRisk = QuitRisk(
        connected = (frameSource as? com.j1939monitor.adapter.AdapterSource)?.status?.value?.state == com.j1939monitor.adapter.AdapterStatus.State.CONNECTED,
        emulating = _emu.value.state.let { it is com.j1939monitor.emulate.EmuState.Running || it is com.j1939monitor.emulate.EmuState.Claiming },
        adapterName = settings.value.adapterName,
    )

    /** Stops emulation, disarms, and closes the data source; then [done] runs on the main thread. */
    fun quit(done: () -> Unit) {
        viewModelScope.launch {
            withContext(busDispatcher) {
                if (emulator != null) endEmulation("App quit")
                _armed.value = false
                emuNote("App quit; data source closed")
            }
            pipeline?.cancelAndJoin()
            done()
        }
    }

    init {
        pipeline = viewModelScope.launch {
            combine(settings.map { SourceKey(it.source, it.profile, it.faultScenario, it.adapterMac, it.adapterName) }.distinctUntilChanged(), _replayReq, _permTick) { a, r, _ -> a to r }
                .collectLatest { (t, replayReq) ->
                    val (source, profile, faults, adapterMac, adapterName) = t
                    _adapter.value = null
                    _live.value = null
                    _dash.value = null
                    _faults.value = null
                    _log.value = null
                    _health.value = null
                    _modules.value = null
                    _events.value = emptyList()
                    val wasLogging = withContext(busDispatcher) {
                        val on = writer != null
                        stopWriter("Logging stopped: data source changed"); stopRecorder(); on
                    }
                    vin = null
                    frameSource = null
                    _armed.value = false
                    withContext(busDispatcher) { endEmulation("Data source changed") }
                    withContext(busDispatcher) { capture.stop(); _capture.value = CaptureState(false, false, emptyList()) }
                    val rec = replayReq?.let { r -> withContext(Dispatchers.IO) { loadRecording(r.file) } }
                    if (replayReq != null && rec == null) { _replayReq.value = null; return@collectLatest }
                    if (rec == null) _replay.value = null
                    val adapter = if (rec == null && source == DataSource.ADAPTER) {
                        val why = when {
                            adapterMac == null -> "Pick the paired adapter in Settings › Connection."
                            !bluetoothAllowed() -> "Allow Nearby devices (Bluetooth) for this app, in Settings › Connection."
                            else -> null
                        }
                        if (why != null) { _sourceMessage.value = why; return@collectLatest }
                        com.j1939monitor.adapter.AdapterSource(getApplication(), adapterMac!!, adapterName ?: adapterMac)
                    } else null
                    _sourceMessage.value = null
                    val model = BusModel()
                    val clock = SourceClock()
                    val startWallMs = rec?.startWallMs ?: System.currentTimeMillis()
                    val clockLabel: (Long) -> String = { tUs ->
                        if (startWallMs == 0L) "%d:%02d".format(tUs / 60_000_000, tUs / 1_000_000 % 60)
                        else java.time.Instant.ofEpochMilli(startWallMs + tUs / 1000).atZone(java.time.ZoneId.systemDefault())
                            .toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
                    }
                    timeLabel = clockLabel
                    connectedAtMs = startWallMs
                    withContext(busDispatcher) { this@BusViewModel.model = model }
                    val events = EventBook()
                    val control = _replay.value?.takeIf { it.file == replayReq?.file }?.control ?: ReplayControl()
                    val sim: FrameSource = if (rec != null && replayReq != null) {
                        _replay.value = ReplayState(replayReq.file, rec.source, rec.frames.first().tUs, rec.frames.last().tUs, rec.marks, control)
                        ReplaySource(rec, replayReq.startUs.coerceIn(rec.frames.first().tUs, rec.frames.last().tUs), control)
                    } else adapter ?: SimSource(profile, faults)
                    val nowFn: () -> Long = if (rec != null) ({ control.positionUs.value }) else ({ clock.now(System.nanoTime()) })
                    withContext(busDispatcher) { gateNow = nowFn; gateEvents = events }
                    if (wasLogging) withContext(busDispatcher) {
                        startWriter(if (rec != null) "Replay started · ${replayReq!!.file.name} at ${clockLabel(replayReq.startUs.coerceIn(rec.frames.first().tUs, rec.frames.last().tUs))}" else "Source · ${sim.label}")
                    }
                    events.source(rec?.let { r -> replayReq!!.startUs.coerceIn(r.frames.first().tUs, r.frames.last().tUs) } ?: 0, sim.label)
                    frameSource = sim
                    coroutineScope {
                        adapter?.onTxProblem = { sa, why ->
                            viewModelScope.launch(busDispatcher) {
                                emuNote("Transmit problem: $why")
                                if (sa in _phoneSas.value) endEmulation(why)
                            }
                        }
                        if (adapter != null) launch {
                            var last: com.j1939monitor.adapter.AdapterStatus.State? = null
                            adapter.status.collect { st ->
                                _adapter.value = st
                                if (st.state != last) {
                                    last = st.state
                                    withContext(busDispatcher) { events.note(nowFn(), com.j1939monitor.model.EventKind.ADAPTER, st.detail) }
                                }
                            }
                        }
                        launch(busDispatcher) {
                            sim.frames().collect { batch ->
                                model.ingest(batch)
                                emuTick(batch, nowFn(), model, rec != null)
                                if (learning) batch.forEach(learner::onFrame)
                                if (capture.running) batch.forEach(capture::onFrame)
                                clock.onIngest(model.lastUs, System.nanoTime())
                                writer?.let { w -> batch.forEach(w::frame); w.flush(); checkWriter() }
                                recorder?.let { r -> r.frames(batch); r.flush(); checkRecorder() }
                            }
                        }
                        launch(busDispatcher) {
                            var tick = 0
                            while (true) {
                                val s = settings.value
                                val now = nowFn()
                                val snap = model.snapshot(now, sim.label, s.usUnits, s.showNa)
                                vin = snap.vin
                                _live.value = snap
                                val picked = s.gauges.mapNotNull(GaugeKey::decode)
                                val keys = picked.ifEmpty { defaultSelection(model) }
                                _faults.value = model.faultSnapshot(now, s.usUnits, clockLabel)
                                if (!_paused.value || _log.value == null) _log.value = LogState(model.log.snapshot(logFilter, 300).map { it.toLogRow(0, s.usUnits) }, model.log.size)
                                model.health.gapFactor = s.gapFactor
                                val h = model.healthSnapshot(now)
                                _health.value = h
                                val mods = model.moduleSnapshot(now)
                                _modules.value = ModulesState(mods, model.links.links(now))
                                events.update(now, mods, _faults.value!!, h)
                                events.drainNew().forEach { logEvent("[${it.kind.label}] ${clockLabel(it.tUs)}  ${it.text}") }
                                _events.value = events.events
                                if (capture.running || _capture.value.running) _capture.value = CaptureState(capture.running, capture.learning(now), capture.events, _capture.value.autoFind)
                                (emuSource as? com.j1939monitor.emulate.SwitchPanel)?.takeIf { emulator != null }?.let { p ->
                                    _emu.value = _emu.value.copy(readback = p.readback(model, now))
                                }
                                _cluster.value = model.cluster(now, _faults.value!!, s.usUnits)
                                if (learning) _learn.value = LearnUi(learner.step(now), learner.candidates)
                                _gate.value = GateStatus(model.ccvs(now, _phoneSas.value), rec == null && canTransmit(frameSource), frameSource is com.j1939monitor.adapter.AdapterSource)
                                if (tick++ % 4 == 0) baseline?.let { b -> _baseline.value = BaselineState(b.name, model.diff(b, now), null) }
                                _dash.value = DashState(model.dashSnapshot(now, keys, s.usUnits, s.rangeOverrides, snap.vin), picked.isEmpty(), snap.vin)
                                delay(250)
                            }
                        }
                    }
                }
        }
    }

    /** Every value seen on this bus, for the gauge picker. */
    suspend fun pickerRows(picked: List<GaugeKey>): List<PickerRow> = withContext(busDispatcher) { model?.pickerRows(settings.value.usUnits, picked).orEmpty() }

    fun resetSeen(key: GaugeKey) { viewModelScope.launch(busDispatcher) { model?.resetSeen(key) } }

    fun resetAllSeen() { viewModelScope.launch(busDispatcher) { model?.resetMinMax() } }

    fun setGauges(keys: List<GaugeKey>) = updateSettings { it.copy(gauges = keys.map(GaugeKey::encode)) }

    /** Saves or clears ([range] null) this VIN's normal range for [spn], given in display units. */
    fun setOverride(spn: Int, unit: String, range: Pair<Double, Double>?) {
        val v = vin ?: return
        updateSettings { s ->
            val k = "$v|$spn"
            val metric = range?.let { (lo, hi) -> Units.toMetric(lo, unit, s.usUnits) to Units.toMetric(hi, unit, s.usUnits) }
            s.copy(rangeOverrides = if (metric == null) s.rangeOverrides - k else s.rangeOverrides + (k to metric))
        }
    }

    /** Asks [da] (255 = every module) for [pgn]. Harmless reads only: no arming or confirmation (Daniel). */
    fun request(pgn: Int, da: Int = 255): RequestResult = RequestGate(settings.value.allowRequests).send(frameSource, pgn, da)

    /** Applies log filter [text]; a bad filter keeps the last good one and shows why. */
    fun setLogFilter(text: String) {
        _logText.value = text
        runCatching { parseFilter(text) }
            .onSuccess { logFilter = it; _logError.value = null }
            .onFailure { _logError.value = it.message }
    }

    fun setPaused(p: Boolean) { _paused.value = p }

    /** Starts or stops writing frames and events to files in the app's logs folder. */
    fun setLogging(on: Boolean) {
        val s = settings.value
        viewModelScope.launch(busDispatcher) {
            stopWriter(null)
            if (on) startWriter("Logging started · ${_live.value?.sourceLabel ?: "no source"}")
        }
    }

    /** On [busDispatcher] only. */
    private fun startWriter(firstEvent: String) {
        val s = settings.value
        val w = LogWriter(logDir, s.maxLogMb.toLong() shl 20)
        w.start(frames = s.logFrames, events = s.logEvents)
        writer = w
        w.event(firstEvent)
        checkWriter()
        _logging.value = _logging.value.copy(running = w.running, startedMs = System.currentTimeMillis(), error = w.error)
    }

    fun resetHealth() { viewModelScope.launch(busDispatcher) { model?.health?.reset() } }

    /** Every log file in the logs folder, newest first, for sharing. */
    suspend fun logFiles(): List<java.io.File> = withContext(busDispatcher) {
        logDir.listFiles { f -> f.name.startsWith("j1939_") }.orEmpty().sortedByDescending { it.lastModified() }
    }

    private fun logEvent(text: String) { writer?.event(text); checkWriter() }

    private fun checkWriter() {
        val w = writer ?: return
        if (w.error != null) { stopWriter("Logging stopped: ${w.error}"); return }
        val files = w.files
        _logging.value = _logging.value.copy(files = files.size, bytes = files.sumOf { it.length() })
    }

    private fun stopWriter(reason: String?) {
        val w = writer ?: return
        reason?.let { w.event(it) }
        w.stop()
        writer = null
        _logging.value = _logging.value.copy(running = false, error = w.error?.let { "Logging stopped: $it" } ?: reason?.takeIf { it.contains("source") })
    }

    // ---- Playground ----

    fun setArmed(on: Boolean) { _armed.value = on && _replay.value == null && frameSource != null }

    /** [autoFind]: the user flips a switch a few times quickly, so fast-changing bytes are kept, not hidden. */
    fun startCapture(autoFind: Boolean = false) { viewModelScope.launch(busDispatcher) {
        val m = model ?: return@launch
        capture.quietMoving = !autoFind; capture.start(m.lastUs); _capture.value = CaptureState(true, true, emptyList(), autoFind)
    } }

    fun stopCapture() { viewModelScope.launch(busDispatcher) { capture.stop(); _capture.value = _capture.value.copy(running = false, learning = false) } }

    fun markCapture(text: String) {
        viewModelScope.launch(busDispatcher) {
            if (!capture.running) return@launch
            capture.mark(model?.lastUs ?: 0, text); _capture.value = _capture.value.copy(events = capture.events)
        }
    }

    /**
     * Fires one frame through the transmit gate. [onResult] gets null when it went out, else why not.
     * The hold-to-confirm happens in the UI before this is called.
     */
    fun fire(pgn: Int, priority: Int, sa: Int, da: Int, data: ByteArray, onResult: (String?) -> Unit) {
        viewModelScope.launch(busDispatcher) {
            val m = model
            val src = frameSource
            val f = com.j1939monitor.bus.Frame(0, pgn, priority, sa, da, data)
            // The source's clock, not the last frame's time: on a silent bus CCVS must go stale.
            val now = gateNow()
            val r = gate.check(f, settings.value.safety, _armed.value, _replay.value != null, m?.ccvs(now, _phoneSas.value))
            val why = when {
                r is com.j1939monitor.playground.GateResult.Refused -> r.reason
                src == null || m == null -> "No data source is running"
                !src.send(f) -> "This data source can't send"
                else -> null
            }
            val hex = data.joinToString(" ") { "%02X".format(it) }
            if (why == null) gate.sent()
            val text = if (why == null) "Fired PGN $pgn p$priority SA $sa DA $da [$hex]" else "Fire refused PGN $pgn SA $sa: $why"
            // Always on the Timeline; the tick loop also writes it to the events log when logging is on.
            gateEvents?.note(now, com.j1939monitor.model.EventKind.TRANSMIT, text) ?: logEvent(text)
            withContext(Dispatchers.Main) { onResult(why) }
        }
    }

    /**
     * Clears codes on one module ([da]) or on all (255): DM11 then DM3, from the app's SA 249, after the transmit gate
     * (armed, parked, zero speed). [onResult] gets a line for the user: refused, or what DM1 still shows 3 s later.
     */
    fun clearCodes(da: Int, onResult: (String) -> Unit) {
        viewModelScope.launch(busDispatcher) {
            val m = model; val src = frameSource
            val now = gateNow()
            val f = com.j1939monitor.bus.Frame(0, 59904, 6, com.j1939monitor.bus.TOOL_SA, da, byteArrayOf())
            val r = gate.check(f, com.j1939monitor.playground.ClearCodes.safety(settings.value.safety), _armed.value, _replay.value != null, m?.ccvs(now, _phoneSas.value))
            val who = if (da == 255) "all modules" else "${com.j1939monitor.decode.SaNames.name(da)} (SA $da)"
            val why = when {
                r is com.j1939monitor.playground.GateResult.Refused -> r.reason
                src == null || m == null -> "No data source is running"
                else -> null
            }
            if (why != null) { emuNote("Clear codes refused for $who: $why"); withContext(Dispatchers.Main) { onResult("Not sent: $why") }; return@launch }
            com.j1939monitor.playground.ClearCodes.PGNS.forEach { pgn -> src!!.request(pgn, da); kotlinx.coroutines.delay(200) }
            emuNote("Clear codes sent to $who (DM11 + DM3)")
            kotlinx.coroutines.delay(3000)
            val left = _faults.value?.active.orEmpty().filter { da == 255 || it.sa == da }.sumOf { it.codes.size }
            val msg = if (left == 0) "Sent. No active codes from $who now." else "Sent, but $left active code${if (left == 1) "" else "s"} still showing from $who. The module may have refused, or the fault is still present."
            emuNote("Clear codes result for $who: $msg")
            withContext(Dispatchers.Main) { onResult(msg) }
        }
    }

    /** Sends the J1939 Reset message (PGN 56832) with [field] to module [da], under the same gate as clearing codes. */
    fun sendReset(da: Int, field: com.j1939monitor.playground.ResetField, onResult: (String) -> Unit) {
        viewModelScope.launch(busDispatcher) {
            val m = model; val src = frameSource
            val now = gateNow()
            val f = com.j1939monitor.bus.Frame(0, com.j1939monitor.playground.ResetField.PGN, 6, com.j1939monitor.bus.TOOL_SA, da, field.payload())
            val r = gate.check(f, com.j1939monitor.playground.ClearCodes.safety(settings.value.safety), _armed.value, _replay.value != null, m?.ccvs(now, _phoneSas.value))
            val why = when {
                r is com.j1939monitor.playground.GateResult.Refused -> r.reason
                src == null || m == null -> "No data source is running"
                !src.send(f) -> "This data source can't send"
                else -> null
            }
            val text = if (why == null) "Reset (${field.label}, SPN ${field.spn}) sent to SA $da" else "Reset refused for SA $da: $why"
            emuNote(text)
            withContext(Dispatchers.Main) { onResult(if (why == null) "Sent. Whether the module acts on it is up to its maker." else "Not sent: $why") }
        }
    }

    fun loadLibrary() { viewModelScope.launch(libDispatcher) { _library.value = library.entries; library.loadError?.let { _libMessage.value = "Library file couldn't be read ($it); saving is off to protect it" } } }

    fun currentMake(): String = com.j1939monitor.playground.Makes.fromVin(vin)

    fun saveToLibrary(e: com.j1939monitor.playground.LibEntry, replacing: com.j1939monitor.playground.LibEntry? = null) {
        viewModelScope.launch(libDispatcher) {
            runCatching { if (replacing != null) library.replace(replacing, e) else library.add(e) }
                .onFailure { _libMessage.value = "Couldn't save: ${it.message}" }
            _library.value = library.entries
        }
    }

    fun deleteFromLibrary(e: com.j1939monitor.playground.LibEntry) {
        viewModelScope.launch(libDispatcher) {
            runCatching { library.remove(e) }.onFailure { _libMessage.value = "Couldn't delete: ${it.message}" }
            _library.value = library.entries
        }
    }

    /** Writes the library to a file for sharing and returns it. */
    suspend fun exportLibrary(): java.io.File = withContext(libDispatcher) {
        val dir = java.io.File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
        java.io.File(dir, "j1939_library.tsv").also { library.exportTo(it) }
    }

    fun importLibrary(uri: android.net.Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch(libDispatcher) {
            _libMessage.value = runCatching {
                val tmp = java.io.File(app.cacheDir, "lib_import.tsv")
                (app.contentResolver.openInputStream(uri) ?: throw java.io.IOException("Can't open the file")).use { i -> tmp.outputStream().use { i.copyTo(it) } }
                val n = library.importFrom(tmp); tmp.delete(); "Imported $n new entries"
            }.getOrElse { "Import failed: ${it.message}" }
            _library.value = library.entries
        }
    }

    /** Saves new safety settings. The caller has already asked twice if [new] loosens safety. */
    fun saveSafety(new: com.j1939monitor.playground.Safety) {
        val old = settings.value.safety
        updateSettings { it.copy(safety = new) }
        if (old != new) viewModelScope.launch(busDispatcher) {
            val text = "Playground safety changed: ${new.encode()}"
            gateEvents?.note(gateNow(), com.j1939monitor.model.EventKind.TRANSMIT, text) ?: logEvent(text)
        }
    }

    // ---- Recordings ----

    fun refreshRecordings() {
        viewModelScope.launch(Dispatchers.IO) {
            _recordings.value = recDir.listFiles { f -> f.name.endsWith(".csv") }.orEmpty().map { f ->
                var wall = 0L; var src = "Frame log"
                runCatching {
                    f.bufferedReader().useLines { ls ->
                        ls.take(4).forEach { l ->
                            if (l.startsWith("# start_wall_ms ")) wall = l.substring(16).trim().toLongOrNull() ?: 0
                            if (l.startsWith("# source ")) src = l.substring(9).trim()
                        }
                    }
                }
                RecordingInfo(f, wall, src, f.length())
            }.sortedByDescending { it.file.lastModified() }
        }
    }

    fun startRecording() {
        viewModelScope.launch(busDispatcher) {
            if (model == null || recorder != null) return@launch
            val r = RecordingWriter(recDir, _live.value?.sourceLabel ?: "Unknown source")
            r.start(connectedAtMs)
            recorder = r
            _recording.value = RecordingState(r.error == null, System.currentTimeMillis(), r.bytes, 0, r.error)
            logEvent("Recording started: ${r.file?.name}")
            checkRecorder()
        }
    }

    fun stopRecording() { viewModelScope.launch(busDispatcher) { stopRecorder(); refreshRecordings() } }

    /** Marks the current moment in the recording, e.g. when a fault shows up on the road. */
    fun mark(text: String) {
        viewModelScope.launch(busDispatcher) {
            val r = recorder ?: return@launch
            r.mark(model?.lastUs ?: 0, text)
            _recording.value = _recording.value.copy(marks = _recording.value.marks + 1)
        }
    }

    private fun checkRecorder() {
        val r = recorder ?: return
        if (r.error != null) { stopRecorder(); return }
        _recording.value = _recording.value.copy(bytes = r.bytes)
    }

    private fun stopRecorder() {
        val r = recorder ?: return
        r.stop(); recorder = null
        logEvent("Recording stopped: ${r.file?.name}")
        _recording.value = _recording.value.copy(running = false, bytes = r.bytes, error = r.error?.let { "Recording stopped: $it" })
    }

    fun importFile(uri: android.net.Uri, name: String) {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            _recMessage.value = "Importing $name…"
            _recMessage.value = runCatching {
                val input = app.contentResolver.openInputStream(uri) ?: throw java.io.IOException("Can't open $name")
                input.bufferedReader().useLines { importRecording(it, recDir, name) }
            }.fold(
                { r -> "Imported %,d frames from $name".format(r.frames) + if (r.skipped > 0) " (%,d lines skipped)".format(r.skipped) else "" },
                { e -> "Import failed: ${e.message}" },
            )
            refreshRecordings()
        }
    }

    fun deleteRecording(f: java.io.File) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_replay.value?.file == f) _replayReq.value = null
            if (settings.value.baselineFile == f.name) setBaseline(null)
            f.delete(); refreshRecordings()
        }
    }

    private fun loadRecording(f: java.io.File): Recording? {
        loadedRec?.takeIf { it.first == f.path }?.let { return it.second }
        return runCatching { RecordingFile.read(f) }
            .onFailure { _recMessage.value = "Couldn't open ${f.name}: ${it.message}" }
            .getOrNull()?.takeIf { it.frames.isNotEmpty() }
            ?.also { loadedRec = f.path to it }
    }

    // ---- Replay ----

    fun replay(f: java.io.File) { _replayReq.value = ReplayReq(f, Long.MIN_VALUE) }

    /** Jumps to [tUs]; the panes start over from there with a fresh model. */
    fun seek(tUs: Long) {
        val r = _replayReq.value ?: return
        _replay.value?.let { st -> if (st.control.speed.value == 0 && st.control.positionUs.value >= st.lastUs) st.control.speed.value = 1 }
        _replayReq.value = r.copy(startUs = tUs)
    }

    fun backToLive() { _replayReq.value = null; loadedRec = null }

    // ---- Baseline ----

    fun setBaseline(f: java.io.File?) = updateSettings { it.copy(baselineFile = f?.name) }

    private fun watchBaseline() {
        viewModelScope.launch {
            settings.map { it.baselineFile }.distinctUntilChanged().collectLatest { name ->
                baseline = null
                if (name == null) { _baseline.value = null; return@collectLatest }
                _baseline.value = BaselineState(name, null, null)
                val b = withContext(Dispatchers.IO) {
                    runCatching { Baseline.fromFile(name, java.io.File(recDir, name)) }
                }
                b.onSuccess { baseline = it }.onFailure { _baseline.value = BaselineState(name, null, "Couldn't read the baseline: ${it.message}") }
            }
        }
    }

    init { watchBaseline() }

    override fun onCleared() { writer?.stop(); recorder?.stop() }

    fun updateSettings(transform: (Settings) -> Settings) {
        viewModelScope.launch { store.update(transform) }
    }
}
