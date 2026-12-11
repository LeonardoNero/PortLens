package com.j1939monitor.recording

import com.j1939monitor.bus.Frame
import com.j1939monitor.model.BusModel
import com.j1939monitor.sim.BusProfile
import com.j1939monitor.sim.simulate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BaselineTest {
    private fun live(frames: List<Frame>) = BusModel().apply { ingest(frames) }

    @Test fun sameBusNoDiff() {
        val b = Baseline.from("good", simulate(BusProfile.IH_CE_B67, false, 0, 60_000_000))
        val d = live(simulate(BusProfile.IH_CE_B67, false, 0, 60_000_000)).diff(b, 60_000_000)
        assertEquals(d.toString(), 0, d.total)
    }

    @Test fun missingModuleAndPgn() {
        val all = simulate(BusProfile.IH_CE_B67, false, 0, 30_000_000)
        val b = Baseline.from("good", all)
        val d = live(all.filter { it.sa != 33 }).diff(b, 30_000_000)
        assertEquals(listOf(33), d.missingModules)
        assertTrue(d.missingPgns.none { it.first == 33 })   // folded into the missing module
    }

    private fun stream(periodUs: Long, n: Int, coolantC: Int = 85) =
        (0 until n).map { Frame(it * periodUs, 65262, 6, 0, 255, byteArrayOf((coolantC + 40).toByte(), 0, 0, 0, 0, 0, 0, 0)) }

    @Test fun rateChange() {
        val b = Baseline.from("good", stream(100_000, 100))
        val d = live(stream(200_000, 50)).diff(b, 10_000_000)
        assertEquals(1, d.rateChanges.size)
        assertEquals(100_000L, d.rateChanges[0].baseUs); assertEquals(200_000L, d.rateChanges[0].liveUs)
    }

    @Test fun valueShiftSameCondition() {
        val b = Baseline.from("good", stream(100_000, 100, 85))
        val d = live(stream(100_000, 100, 105)).diff(b, 10_000_000)
        val s = d.valueShifts.single { it.spn == 110 }
        assertEquals(85.0, s.base, 0.01); assertEquals(105.0, s.live, 0.01); assertEquals(false, s.moving)
        assertTrue(d.rateChanges.isEmpty())
    }

    @Test fun otherSpecDoesNotCrash() {
        val b = Baseline.from("good", simulate(BusProfile.IH_CE_B67, true, 0, 30_000_000))
        val d = live(simulate(BusProfile.IH_CE_DT, false, 0, 30_000_000)).diff(b, 30_000_000)
        assertTrue(d.total >= 0)
    }

    @Test fun baselineFromFileMatchesFromFrames() {
        val dir = java.nio.file.Files.createTempDirectory("bl").toFile()
        val frames = simulate(BusProfile.IH_CE_B67, false, 0, 20_000_000)
        val w = RecordingWriter(dir, "sim") { 0 }; val f = w.start(); w.frames(frames); w.stop()
        val a = Baseline.from("x", frames); val b = Baseline.fromFile("x", f)
        assertEquals(a.modules, b.modules); assertEquals(a.streams, b.streams); assertEquals(a.values, b.values)
        dir.deleteRecursively()
    }
}
