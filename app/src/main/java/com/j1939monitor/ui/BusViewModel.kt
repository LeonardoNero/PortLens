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

class BusViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)

    val settings: StateFlow<Settings> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    private val _live = MutableStateFlow<LiveSnapshot?>(null)
    val live: StateFlow<LiveSnapshot?> = _live.asStateFlow()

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
                    if (source != DataSource.SIMULATED) {
                        _sourceMessage.value = "Adapter support arrives in the next build."
                        return@collectLatest
                    }
                    _sourceMessage.value = null
                    val model = BusModel()
                    val clock = SourceClock()
                    val sim = SimSource(profile, faults)
                    coroutineScope {
                        launch(busDispatcher) { sim.frames().collect { model.ingest(it); clock.onIngest(model.lastUs, System.nanoTime()) } }
                        launch(busDispatcher) {
                            while (true) {
                                val s = settings.value
                                _live.value = model.snapshot(clock.now(System.nanoTime()), sim.label, s.usUnits, s.showNa)
                                delay(250)
                            }
                        }
                    }
                }
        }
    }

    fun updateSettings(transform: (Settings) -> Settings) {
        viewModelScope.launch { store.update(transform) }
    }
}
