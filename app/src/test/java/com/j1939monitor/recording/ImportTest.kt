package com.j1939monitor.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun candumpBecomesReplayableRecording() {
        val lines = listOf(
            "(1765459800.000000) can0 18ECFF00#200A0002FFCAFE00",
            "(1765459800.050000) can0 18EBFF00#0104FF9A0C02016E",
            "(1765459800.100000) can0 18EBFF00#02000301FFFFFFFF",
            "(1765459800.200000) can0 0CF00400#FF7D7D0000FFFFFF",
        )
        val r = importRecording(lines.asSequence(), tmp.root, "truck.log")
        val rec = RecordingFile.read(r.file)
        assertEquals(1_765_459_800_000L, rec.startWallMs)
        assertEquals("Import · truck.log", rec.source)
        assertTrue(rec.frames.toString(), rec.frames.any { it.pgn == 65226 && it.data.size == 10 })
        assertEquals(0, r.skipped)
    }

    @Test fun ownCsvIsKeptAsIs() {
        val text = RecordingFile.header(123, "Simulated") + "1000,3,61444,0,255,8,0102030405060708\n"
        val r = importRecording(text.lineSequence(), tmp.root, "rec_x.csv")
        val rec = RecordingFile.read(r.file)
        assertEquals(123L, rec.startWallMs); assertEquals("Simulated", rec.source); assertEquals(1, rec.frames.size)
    }

    @Test fun nothingUsableIsAnError() {
        val r = runCatching { importRecording(sequenceOf("hello", "world"), tmp.root, "x.txt") }
        assertTrue(r.isFailure)
        assertTrue(tmp.root.listFiles().orEmpty().isEmpty())
    }
}
