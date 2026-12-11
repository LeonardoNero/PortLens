package com.j1939monitor.playground

import com.j1939monitor.bus.Frame
import com.j1939monitor.model.BusModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransmitGateTest {
    private var nowMs = 10_000L
    private val gate = TransmitGate { nowMs }
    private val parked = Ccvs(0.0, true)
    private val propB = Frame(0, 65280, 6, 249, 255, ByteArray(8))
    private val safe = Safety()

    private fun refused(r: GateResult, word: String) =
        assertTrue("$r", r is GateResult.Refused && r.reason.contains(word, ignoreCase = true))

    @Test fun notArmedRefused() = refused(gate.check(propB, safe, armed = false, replaying = false, ccvs = parked), "arm")
    @Test fun armedParkedOk() = assertEquals(GateResult.Ok, gate.check(propB, safe, true, false, parked))
    @Test fun armNotRequiredOk() = assertEquals(GateResult.Ok, gate.check(propB, safe.copy(armRequired = false), false, false, parked))
    @Test fun replayRefused() = refused(gate.check(propB, safe, true, true, parked), "replay")
    @Test fun speedMissingRefused() = refused(gate.check(propB, safe, true, false, Ccvs(null, true)), "speed")
    @Test fun noCcvsRefused() = refused(gate.check(propB, safe, true, false, null), "speed")
    @Test fun movingRefused() = refused(gate.check(propB, safe, true, false, Ccvs(12.0, true)), "moving")
    @Test fun parkBrakeOffRefused() = refused(gate.check(propB, safe, true, false, Ccvs(0.0, false)), "parking")
    @Test fun interlocksOffOk() =
        assertEquals(GateResult.Ok, gate.check(propB, safe.copy(needSpeedZero = false, needParkBrake = false), true, false, null))

    @Test fun staleCcvsRefused() {
        val m = BusModel()
        // CCVS: speed 0, parking brake set (bits 3-4 of byte 1 = 01).
        m.ingest(listOf(Frame(0, 65265, 6, 0, 255, byteArrayOf(0x04, 0, 0, 0, 0, 0, 0, 0))))
        assertEquals(Ccvs(0.0, true), m.ccvs(500_000))
        assertEquals(null, m.ccvs(2_000_000))
    }

    @Test fun rateLimitOnePerSecond() {
        assertEquals(GateResult.Ok, gate.check(propB, safe, true, false, parked)); gate.sent()
        nowMs += 400; refused(gate.check(propB, safe, true, false, parked), "1 per second")
        nowMs += 700; assertEquals(GateResult.Ok, gate.check(propB, safe, true, false, parked))
    }

    @Test fun blockedGroupRefused() = refused(gate.check(Frame(0, 0, 3, 249, 0, ByteArray(8)), safe, true, false, parked), "TSC1")

    @Test fun unblockedGroupOk() = assertEquals(GateResult.Ok,
        gate.check(Frame(0, 0, 3, 249, 0, ByteArray(8)), safe.copy(blocked = safe.blocked - BlockGroup.TSC1), true, false, parked))

    @Test fun longFrameRefused() = refused(gate.check(Frame(0, 65260, 6, 249, 255, ByteArray(17)), safe, true, false, parked), "8 bytes")

    @Test fun loosensDetectsAnyLoosening() {
        assertFalse(safe.loosens(safe))
        assertTrue(safe.loosens(safe.copy(holdRequired = false)))
        assertTrue(safe.loosens(safe.copy(blocked = safe.blocked - BlockGroup.BRAKES)))
        val tight = safe.copy(rateLimit = false)
        assertFalse(tight.loosens(safe))
        // Loosen one thing and tighten another in the same save: still a loosening.
        assertTrue(tight.loosens(safe.copy(needParkBrake = false)))
        assertTrue(safe.copy(armRequired = false).anyLockOff)
    }

    @Test fun destinationInPgnLowByteStillBlocked() {
        // XBR (1024) and TSC1 (0) written with a destination address in the PGN's low byte.
        refused(gate.check(Frame(0, 1024 + 3, 3, 249, 3, ByteArray(8)), safe, true, false, parked), "brakes")
        refused(gate.check(Frame(0, 3, 3, 249, 0, ByteArray(8)), safe, true, false, parked), "tsc1")
    }

    @Test fun outOfRangeFieldsRefused() {
        refused(gate.check(Frame(0, 65280, 6, 300, 255, ByteArray(8)), safe, true, false, parked), "address")
        refused(gate.check(Frame(0, 65280, 6, 249, 256, ByteArray(8)), safe, true, false, parked), "address")
        refused(gate.check(Frame(0, 65280, 9, 249, 255, ByteArray(8)), safe, true, false, parked), "priority")
        refused(gate.check(Frame(0, 0x40000, 6, 249, 255, ByteArray(8)), safe, true, false, parked), "pgn")
    }

    @Test fun ccvsIgnoresExcludedSenders() {
        // Review I2: the phone's own CCVS must never satisfy the interlock.
        val m = com.j1939monitor.model.BusModel()
        m.ingest(listOf(com.j1939monitor.bus.Frame(100_000, 65265, 6, 0, 255, byteArrayOf(-13, 0, 0, 0, 0, 0, 0, 0))))
        assertEquals(null, m.ccvs(200_000, setOf(0)))
        assertEquals(true, m.ccvs(200_000)?.parkBrakeSet != null)
    }
}
