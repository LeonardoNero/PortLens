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
import com.j1939monitor.bus.FrameSource
import com.j1939monitor.bus.RequestGate
import com.j1939monitor.bus.RequestResult

data class DashState(val gauges: List<GaugeState>, val usingDefault: Boolean, val vin: String?)

class BusViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)

    val settings: StateFlow<Settings> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    private val _live = MutableStateFlow<LiveSnapshot?>(null)
    val live: StateFlow<LiveSnapshot?> = _live.asStateFlow()

    private val _dash = MutableStateFlow<DashState?>(null)
    val dash: StateFlow<DashState?> = _dash.asStateFlow()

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
                    vin = null
                    frameSource = null
                    if (source != DataSource.SIMULATED) {
                        _sourceMessage.value = "Adapter support arrives in the next build."
                        return@collectLatest
                    }
                    _sourceMessage.value = null
                    val model = BusModel()
                    val clock = SourceClock()
                    withContext(busDispatcher) { this@BusViewModel.model = model }
                    val sim = SimSource(profile, faults)
                    frameSource = sim
                    coroutineScope {
                        launch(busDispatcher) { sim.frames().collect { model.ingest(it); clock.onIngest(model.lastUs, System.nanoTime()) } }
                        launch(busDispatcher) {
                            while (true) {
                                val s = settings.value
                                val now = clock.now(System.nanoTime())
                                val snap = model.snapshot(now, sim.label, s.usUnits, s.showNa)
                                vin = snap.vin
                                _live.value = snap
                                val picked = s.gauges.mapNotNull(GaugeKey::decode)
                                val keys = picked.ifEmpty { defaultSelection(model) }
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

    fun updateSettings(transform: (Settings) -> Settings) {
        viewModelScope.launch { store.update(transform) }
    }
}
