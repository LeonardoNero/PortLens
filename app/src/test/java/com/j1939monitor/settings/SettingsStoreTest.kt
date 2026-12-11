package com.j1939monitor.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SettingsStoreTest {
    private fun store(): SettingsStore {
        val dir = Files.createTempDirectory("ds").toFile()
        val ds = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob())) { File(dir, "s.preferences_pb") }
        return SettingsStore(ds)
    }

    @Test fun quickTogglesAllLand() = runBlocking {
        val s = store()
        listOf(
            async { s.update { it.copy(faultScenario = true) } },
            async { s.update { it.copy(usUnits = true) } },
            async { s.update { it.copy(showNa = true) } },
        ).awaitAll()
        val now = s.settings.first()
        assertTrue(now.faultScenario && now.usUnits && now.showNa)
    }

    @Test fun doubleToggleReturnsToStart() = runBlocking {
        val s = store()
        s.update { it.copy(faultScenario = !it.faultScenario) }
        s.update { it.copy(faultScenario = !it.faultScenario) }
        assertEquals(false, s.settings.first().faultScenario)
    }
}
