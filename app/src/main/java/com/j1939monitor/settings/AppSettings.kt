package com.j1939monitor.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.j1939monitor.sim.BusProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class DataSource { SIMULATED, ADAPTER }

data class Settings(
    val source: DataSource = DataSource.SIMULATED,
    val profile: BusProfile = BusProfile.IH_CE_B67,
    val faultScenario: Boolean = false,
    val usUnits: Boolean = false,
    val keepScreenOn: Boolean = true,
    val showNa: Boolean = false,
    val highlightChanged: Boolean = true,
    /** Diagnostic requests (PGN 59904 from SA 249) for previous codes, freeze frames and IDs. */
    val allowRequests: Boolean = true,
    val logFrames: Boolean = true,
    val logEvents: Boolean = true,
    /** A gap is an interval above this many times the PGN's learned interval. */
    val gapFactor: Double = 3.0,
    val maxLogMb: Int = 50,
    val gaugeColumns: Int = 3,
    /** Picked gauges as "sa:spn", in display order. Empty means the default set. */
    val gauges: List<String> = emptyList(),
    /** Normal-range overrides keyed "vin|spn", in metric units. */
    val rangeOverrides: Map<String, Pair<Double, Double>> = emptyMap(),
    /** File name in the recordings folder used as the known-good baseline. */
    val baselineFile: String? = null,
    val safety: com.j1939monitor.playground.Safety = com.j1939monitor.playground.Safety(),
    /** The paired NEXIQ adapter's Bluetooth address and name. */
    val adapterMac: String? = null,
    val adapterName: String? = null,
    /** Switch bindings confirmed on a vehicle, as "make|id". */
    val confirmed: Set<String> = emptySet(),
)

internal fun encodeOverrides(m: Map<String, Pair<Double, Double>>): String =
    m.entries.joinToString(";") { (k, v) -> "$k=${v.first},${v.second}" }

internal fun decodeOverrides(s: String?): Map<String, Pair<Double, Double>> =
    s.orEmpty().split(';').mapNotNull { e ->
        val (k, v) = e.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
        val (lo, hi) = v.split(',').mapNotNull { it.toDoubleOrNull() }.takeIf { it.size == 2 } ?: return@mapNotNull null
        k to (lo to hi)
    }.toMap()

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.settingsDataStore)

    private object K {
        val source = stringPreferencesKey("source")
        val profile = stringPreferencesKey("profile")
        val faults = booleanPreferencesKey("fault_scenario")
        val us = booleanPreferencesKey("us_units")
        val keepOn = booleanPreferencesKey("keep_screen_on")
        val showNa = booleanPreferencesKey("show_na")
        val highlight = booleanPreferencesKey("highlight_changed")
        val allowRequests = booleanPreferencesKey("allow_requests")
        val logFrames = booleanPreferencesKey("log_frames")
        val logEvents = booleanPreferencesKey("log_events")
        val gapFactor = doublePreferencesKey("gap_factor")
        val maxLogMb = intPreferencesKey("max_log_mb")
        val columns = intPreferencesKey("gauge_columns")
        val gauges = stringPreferencesKey("gauges")
        val overrides = stringPreferencesKey("range_overrides")
        val baseline = stringPreferencesKey("baseline_file")
        val safety = stringPreferencesKey("playground_safety")
        val adapterMac = stringPreferencesKey("adapter_mac")
        val adapterName = stringPreferencesKey("adapter_name")
        val confirmed = androidx.datastore.preferences.core.stringSetPreferencesKey("confirmed_bindings")
    }

    private inline fun <reified E : Enum<E>> Preferences.enumOr(key: Preferences.Key<String>, default: E): E =
        this[key]?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: default

    val settings: Flow<Settings> = dataStore.data.map { it.toSettings() }

    private fun Preferences.toSettings(): Settings {
        val p = this
        val d = Settings()
        return Settings(
            source = p.enumOr(K.source, d.source),
            profile = p.enumOr(K.profile, d.profile),
            faultScenario = p[K.faults] ?: d.faultScenario,
            usUnits = p[K.us] ?: d.usUnits,
            keepScreenOn = p[K.keepOn] ?: d.keepScreenOn,
            showNa = p[K.showNa] ?: d.showNa,
            highlightChanged = p[K.highlight] ?: d.highlightChanged,
            allowRequests = p[K.allowRequests] ?: d.allowRequests,
            logFrames = p[K.logFrames] ?: d.logFrames,
            logEvents = p[K.logEvents] ?: d.logEvents,
            gapFactor = p[K.gapFactor] ?: d.gapFactor,
            maxLogMb = p[K.maxLogMb] ?: d.maxLogMb,
            gaugeColumns = p[K.columns]?.coerceIn(2, 4) ?: d.gaugeColumns,
            gauges = p[K.gauges]?.split(',')?.filter { it.isNotBlank() } ?: d.gauges,
            rangeOverrides = decodeOverrides(p[K.overrides]),
            baselineFile = p[K.baseline]?.takeIf { it.isNotEmpty() },
            safety = com.j1939monitor.playground.Safety.decode(p[K.safety]),
            adapterMac = p[K.adapterMac]?.takeIf { it.isNotEmpty() },
            adapterName = p[K.adapterName]?.takeIf { it.isNotEmpty() },
            confirmed = p[K.confirmed] ?: emptySet(),
        )
    }

    /** Applies [transform] to the stored settings in one atomic edit, so quick taps never undo each other. */
    suspend fun update(transform: (Settings) -> Settings) {
        dataStore.edit { p -> p.write(transform(p.toSettings())) }
    }

    private fun MutablePreferences.write(s: Settings) {
        this[K.source] = s.source.name
        this[K.profile] = s.profile.name
        this[K.faults] = s.faultScenario
        this[K.us] = s.usUnits
        this[K.keepOn] = s.keepScreenOn
        this[K.showNa] = s.showNa
        this[K.highlight] = s.highlightChanged
        this[K.allowRequests] = s.allowRequests
        this[K.logFrames] = s.logFrames
        this[K.logEvents] = s.logEvents
        this[K.gapFactor] = s.gapFactor
        this[K.maxLogMb] = s.maxLogMb
        this[K.columns] = s.gaugeColumns
        this[K.gauges] = s.gauges.joinToString(",")
        this[K.overrides] = encodeOverrides(s.rangeOverrides)
        if (s.baselineFile == null) remove(K.baseline) else this[K.baseline] = s.baselineFile
        this[K.safety] = s.safety.encode()
        if (s.adapterMac == null) remove(K.adapterMac) else this[K.adapterMac] = s.adapterMac
        if (s.adapterName == null) remove(K.adapterName) else this[K.adapterName] = s.adapterName
        this[K.confirmed] = s.confirmed
    }
}
