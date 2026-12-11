package com.j1939monitor.recording

import com.j1939monitor.bus.Frame
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReplayTest {
    // One frame every 10 ms for 10 s.
    private val rec = Recording(0, "sim", (0 until 1000).map { Frame(it * 10_000L, 61444, 3, 0, 255, ByteArray(8)) }, emptyList())

    private fun collect(startUs: Long, speed: Int, ms: Long, ctl: ReplayControl = ReplayControl()): Pair<List<Frame>, ReplayControl> {
        ctl.speed.value = speed
        val got = mutableListOf<Frame>()
        runTest {
            val job = launch { ReplaySource(rec, startUs, ctl).frames().collect { got += it } }
            advanceTimeBy(ms); job.cancel()
        }
        return got to ctl
    }

    @Test fun pacedAt1x() {
        val (got, ctl) = collect(0, 1, 1_000)
        assertTrue(got.size.toString(), got.size in 90..101)
        assertTrue(got.last().tUs <= 1_000_000)
        assertTrue(ctl.positionUs.value in 900_000..1_000_000)
    }

    @Test fun fourTimesFaster() {
        val (got, _) = collect(0, 4, 1_000)
        assertTrue(got.size.toString(), got.size in 380..401)
    }

    @Test fun pausedEmitsNothing() {
        assertEquals(0, collect(0, 0, 1_000).first.size)
    }

    @Test fun startsAtSeekPoint() {
        val (got, _) = collect(5_000_000, 1, 500)
        assertTrue(got.first().tUs >= 5_000_000); assertTrue(got.last().tUs <= 5_500_000)
    }

    @Test fun stopsAtEnd() {
        val (got, ctl) = collect(9_000_000, 4, 2_000)
        assertEquals(100, got.size)
        assertEquals(0, ctl.speed.value); assertEquals(rec.frames.last().tUs, ctl.positionUs.value)
    }
}
