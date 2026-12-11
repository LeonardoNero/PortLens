package com.j1939monitor.playground

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClearCodesTest {
    @Test fun resetTripGroup1SetsLowBits() {
        val p = ResetField.TRIP_1.payload()
        assertEquals(8, p.size); assertEquals(0xFD.toByte(), p[0])
        assertTrue(p.drop(1).all { it == 0xFF.toByte() })
    }

    @Test fun resetTripGroup2SetsNextBits() = assertEquals(0xF7.toByte(), ResetField.TRIP_2.payload()[0])

    @Test fun clearPlanAsksForDm11ThenDm3() = assertArrayEquals(intArrayOf(65235, 65228), ClearCodes.PGNS)

    @Test fun clearGateIgnoresTheRawFrameBlocklistOnly() {
        val s = Safety()
        val c = ClearCodes.safety(s)
        assertTrue(BlockGroup.DM3_DM11 !in c.blocked); assertTrue(c.needParkBrake && c.needSpeedZero && c.armRequired)
        assertTrue(!c.rateLimit)
    }
}
