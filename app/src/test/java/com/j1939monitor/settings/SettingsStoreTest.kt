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

    @Test fun dashboardSettingsRoundTrip() = runBlocking {
        val s = store()
        s.update { it.copy(gaugeColumns = 4, gauges = listOf("0:110", "11:904"), rangeOverrides = mapOf("VIN1|110" to (70.0 to 90.5))) }
        val now = s.settings.first()
        assertEquals(4, now.gaugeColumns); assertEquals(listOf("0:110", "11:904"), now.gauges)
        assertEquals(70.0 to 90.5, now.rangeOverrides["VIN1|110"])
    }

    @Test fun requestsOnByDefaultAndPersistOff() = runBlocking {
        val s = store()
        assertTrue(s.settings.first().allowRequests)
        s.update { it.copy(allowRequests = false) }
        assertEquals(false, s.settings.first().allowRequests)
    }

    @Test fun loggingSettingsRoundTrip() = runBlocking {
        val s = store()
        val d = s.settings.first()
        assertTrue(d.logFrames && d.logEvents); assertEquals(3.0, d.gapFactor, 0.0); assertEquals(50, d.maxLogMb)
        s.update { it.copy(logFrames = false, gapFactor = 2.0, maxLogMb = 200) }
        val r = s.settings.first()
        assertEquals(false, r.logFrames); assertEquals(2.0, r.gapFactor, 0.0); assertEquals(200, r.maxLogMb)
    }

    @Test fun baselineFileRoundTrip() = runBlocking {
        val s = store()
        assertEquals(null, s.settings.first().baselineFile)
        s.update { it.copy(baselineFile = "rec_20261211_093000.csv") }
        assertEquals("rec_20261211_093000.csv", s.settings.first().baselineFile)
        s.update { it.copy(baselineFile = null) }
        assertEquals(null, s.settings.first().baselineFile)
    }

    @Test fun safetyRoundTrip() = runBlocking {
        val s = store()
        assertEquals(com.j1939monitor.playground.Safety(), s.settings.first().safety)
        val loose = com.j1939monitor.playground.Safety(holdRequired = false, rateLimit = false, blocked = setOf(com.j1939monitor.playground.BlockGroup.BRAKES))
        s.update { it.copy(safety = loose) }
        assertEquals(loose, s.settings.first().safety)
    }
}
