package com.j1939monitor.emulate

import com.j1939monitor.bus.Frame
import com.j1939monitor.model.BusModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwitchesTest {
    private fun panel() = SwitchPanel(23, Catalog.switches)

    @Test fun inhibitSetsBits() {
        val p = panel(); p.set("regen_inhibit", true, 1_000_000)
        val f = p.due(0, 1_100_000).single { it.pgn == 57344 }
        assertEquals(0b01, f.data[5].toInt() and 0x03)
        assertEquals(0xFC, f.data[5].toInt() and 0xFC)
        assertTrue((0 until 8).filter { it != 5 }.all { f.data[it] == 0xFF.toByte() })
        assertEquals(23, f.sa)
    }

    @Test fun repeatsEverySecondWhileOn() {
        val p = panel(); p.set("regen_inhibit", true, 1_000_000)
        assertEquals(4, p.due(0, 4_050_000).count { it.pgn == 57344 })
    }

    @Test fun offSendsOnce() {
        val p = panel(); p.set("regen_inhibit", true, 1_000_000); p.due(0, 1_100_000)
        p.set("regen_inhibit", false, 2_000_000)
        val out = p.due(1_100_000, 6_000_000).filter { it.pgn == 57344 }
        assertEquals(1, out.size); assertEquals(0b00, out[0].data[5].toInt() and 0x03)
    }

    @Test fun mismatchAfterGrace() {
        val p = panel(); val m = BusModel()
        p.set("regen_inhibit", true, 1_000_000)
        assertEquals(ReadState.UNKNOWN, p.readback(m, 1_500_000).getValue("regen_inhibit").state)
        assertEquals(ReadState.MISMATCH, p.readback(m, 2_600_000).getValue("regen_inhibit").state)
    }

    @Test fun readbackOk() {
        val p = panel(); val m = BusModel()
        p.set("regen_inhibit", true, 1_000_000)
        val rb = Catalog.switches.first { it.id == "regen_inhibit" }.readback!!.second
        val data = ByteArray(8) { 0xFF.toByte() }
        data[rb.startBit / 8] = ((0xFF and (3 shl (rb.startBit % 8)).inv()) or (1 shl (rb.startBit % 8))).toByte()
        m.ingest(listOf(Frame(1_200_000, 64892, 6, 0, 255, data)))
        assertEquals(ReadState.ON_OK, p.readback(m, 1_300_000).getValue("regen_inhibit").state)
    }

    @Test fun blockedNeverSends() {
        val p = panel()
        Catalog.switches.filter { it.blocked }.forEach { p.set(it.id, true, 1_000_000) }
        assertTrue(p.due(0, 5_000_000).isEmpty())
        assertEquals(ReadState.LOCKED, p.readback(BusModel(), 1_000_000).getValue("stop_arm").state)
    }

    @Test fun requestSwitchSendsRequest() {
        val p = panel(); p.set("read_faults", true, 1_000_000)
        val out = p.due(0, 5_000_000)
        assertEquals(1, out.size)
        val f = out[0]
        assertEquals(59904, f.pgn); assertEquals(65226, (f.data[0].toInt() and 0xFF) or ((f.data[1].toInt() and 0xFF) shl 8) or ((f.data[2].toInt() and 0xFF) shl 16))
    }

    @Test fun forceRegenIsGuardedMomentary() {
        val d = Catalog.switches.first { it.id == "force_regen" }
        assertTrue(d.guard && d.momentary)
        val p = panel(); p.set("force_regen", true, 1_000_000)
        assertEquals(1, p.due(0, 5_000_000).count { it.pgn == 57344 })
    }

    @Test fun learnedSwitchSendsStoredData() {
        val e = com.j1939monitor.playground.LibEntry("Blue Bird", 65280, 23, "Fast idle", "", "", byteArrayOf(1, 2, 3), false)
        val d = learnedSwitch(e)
        val p = SwitchPanel(23, listOf(d)); p.set(d.id, true, 1_000_000)
        val f = p.due(0, 1_100_000).single()
        assertEquals(65280, f.pgn); assertEquals(listOf<Byte>(1, 2, 3), f.data.toList())
    }

    @Test fun requestSwitchObeysRequestsSetting() {
        val p = panel(); p.requestsAllowed = false
        p.set("read_faults", true, 1_000_000)
        assertTrue(p.due(0, 5_000_000).isEmpty())
    }

    @Test fun learnedSwitchKeepsDestination() {
        val e = com.j1939monitor.playground.LibEntry("Blue Bird", 0xEF00, 23, "Strobe", "", "", byteArrayOf(1), false)
        val d = learnedSwitch(e, da = 0x21)
        val p = SwitchPanel(23, listOf(d)); p.set(d.id, true, 1_000_000)
        assertEquals(0x21, p.due(0, 1_100_000).single().da)
    }

    @Test fun learnedSwitchUsesStoredOffDataAndKind() {
        val e = com.j1939monitor.playground.LibEntry("IC Bus", 0xFF20, 33, "Strobe", "", "", byteArrayOf(0, 4), false,
            offData = byteArrayOf(0, 0), momentary = true, da = 255)
        val d = learnedSwitch(e)
        assertTrue(d.momentary); assertEquals(listOf<Byte>(0, 0), d.offData!!.toList())
    }

    @Test fun confirmationKey() = assertEquals("IC Bus|regen_inhibit", confirmKey("IC Bus", "regen_inhibit"))
}
