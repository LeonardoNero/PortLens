package com.j1939monitor.ui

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

data class ModulesState(val cards: List<ModuleCard>, val links: List<Link>)

data class LoggingState(val running: Boolean, val startedMs: Long, val files: Int, val bytes: Long, val error: String?)

data class LogState(val rows: List<LogRow>, val buffered: Int)

data class DashState(val gauges: List<GaugeState>, val usingDefault: Boolean, val vin: String?)

class BusViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)

    val settings: StateFlow<Settings> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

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
    /** Touched only on [busDispatcher]. */
    private var writer: LogWriter? = null

    /** The running model; touched only on [busDispatcher]. */
    private var model: BusModel? = null
    @Volatile private var vin: String? = null
    @Volatile private var frameSource: FrameSource? = null

    /** Shown in place of data when the chosen source cannot run yet. */
    private val _sourceMessage = MutableStateFlow<String?>(null)
    val sourceMessage: StateFlow<String?> = _sourceMessage.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val busDispatcher = Dispatchers.Default.limitedParallelism(1)

    init {
        viewModelScope.launch {
            settings.map { Triple(it.source, it.profile, it.faultScenario) }
                .distinctUntilChanged()
                .collectLatest { (source, profile, faults) ->
                    _live.value = null
                    _dash.value = null
                    _faults.value = null
                    _log.value = null
                    _health.value = null
                    _modules.value = null
                    _events.value = emptyList()
                    withContext(busDispatcher) { stopWriter("Logging stopped: data source changed") }
                    vin = null
                    frameSource = null
                    if (source != DataSource.SIMULATED) {
                        _sourceMessage.value = "Adapter support arrives in the next build."
                        return@collectLatest
                    }
                    _sourceMessage.value = null
                    val model = BusModel()
                    val clock = SourceClock()
                    val startWallMs = System.currentTimeMillis()
                    val clockLabel: (Long) -> String = { tUs ->
                        java.time.Instant.ofEpochMilli(startWallMs + tUs / 1000).atZone(java.time.ZoneId.systemDefault())
                            .toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
                    }
                    timeLabel = clockLabel
                    connectedAtMs = startWallMs
                    withContext(busDispatcher) { this@BusViewModel.model = model }
                    val events = EventBook()
                    val sim = SimSource(profile, faults)
                    events.source(0, sim.label)
                    frameSource = sim
                    coroutineScope {
                        launch(busDispatcher) {
                            sim.frames().collect { batch ->
                                model.ingest(batch)
                                clock.onIngest(model.lastUs, System.nanoTime())
                                writer?.let { w -> batch.forEach(w::frame); w.flush(); checkWriter() }
                            }
                        }
                        launch(busDispatcher) {
                            while (true) {
                                val s = settings.value
                                val now = clock.now(System.nanoTime())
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
            if (!on) return@launch
            val w = LogWriter(logDir, s.maxLogMb.toLong() shl 20)
            w.start(frames = s.logFrames, events = s.logEvents)
            writer = w
            w.event("Logging started · ${_live.value?.sourceLabel ?: "no source"}")
            checkWriter()
            _logging.value = _logging.value.copy(running = w.running, startedMs = System.currentTimeMillis(), error = w.error)
        }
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

    override fun onCleared() { writer?.stop() }

    fun updateSettings(transform: (Settings) -> Settings) {
        viewModelScope.launch { store.update(transform) }
    }
}
