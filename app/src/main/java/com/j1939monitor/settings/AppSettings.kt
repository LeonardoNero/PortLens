package com.j1939monitor.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context) {
    private object K {
        val source = stringPreferencesKey("source")
        val profile = stringPreferencesKey("profile")
        val faults = booleanPreferencesKey("fault_scenario")
        val us = booleanPreferencesKey("us_units")
        val keepOn = booleanPreferencesKey("keep_screen_on")
        val showNa = booleanPreferencesKey("show_na")
        val highlight = booleanPreferencesKey("highlight_changed")
    }

    private inline fun <reified E : Enum<E>> Preferences.enumOr(key: Preferences.Key<String>, default: E): E =
        this[key]?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: default

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        val d = Settings()
        Settings(
            source = p.enumOr(K.source, d.source),
            profile = p.enumOr(K.profile, d.profile),
            faultScenario = p[K.faults] ?: d.faultScenario,
            usUnits = p[K.us] ?: d.usUnits,
            keepScreenOn = p[K.keepOn] ?: d.keepScreenOn,
            showNa = p[K.showNa] ?: d.showNa,
            highlightChanged = p[K.highlight] ?: d.highlightChanged,
        )
    }

    suspend fun save(s: Settings) {
        context.dataStore.edit { p ->
            p[K.source] = s.source.name
            p[K.profile] = s.profile.name
            p[K.faults] = s.faultScenario
            p[K.us] = s.usUnits
            p[K.keepOn] = s.keepScreenOn
            p[K.showNa] = s.showNa
            p[K.highlight] = s.highlightChanged
        }
    }
}
