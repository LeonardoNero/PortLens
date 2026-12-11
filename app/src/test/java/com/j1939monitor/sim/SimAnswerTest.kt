package com.j1939monitor.sim

import com.j1939monitor.bus.Frame
import com.j1939monitor.bus.FrameSource
import com.j1939monitor.bus.RequestGate
import com.j1939monitor.bus.RequestResult
import com.j1939monitor.bus.TOOL_SA
import com.j1939monitor.bus.requestFrame
import com.j1939monitor.decode.parseDm1
import com.j1939monitor.decode.parseDm4
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimAnswerTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun requestFrameLayout() {
        val f = requestFrame(65227, 0, 1000)
        assertEquals(59904, f.pgn); assertEquals(TOOL_SA, f.sa); assertEquals(0, f.da); assertEquals(6, f.priority)
        assertArrayEquals(b(0xCB, 0xFE, 0x00), f.data)
    }

    @Test fun dm2AnswerHasPreviousCodes() {
        val out = simAnswer(BusProfile.IH_CE_B67, false, requestFrame(65227, 255, 0), 0)
        val dm2 = out.single { it.pgn == 65227 }
        assertEquals(0, dm2.sa); assertEquals(listOf(4364, 3216), parseDm1(dm2.data).dtcs.map { it.spn })
        assertEquals(30_000L, dm2.tUs)
    }

    @Test fun dm4EmptyWithoutFaults() {
        val dm4 = simAnswer(BusProfile.IH_CE_B67, false, requestFrame(65229, 0, 0), 0).single()
        assertTrue(parseDm4(dm4.data, false).isEmpty())
    }

    @Test fun dm4HasFrameWithFaults() {
        val dm4 = simAnswer(BusProfile.IH_CE_B67, true, requestFrame(65229, 0, 0), 0).single()
        val ff = parseDm4(dm4.data, false).single()
        assertEquals(3226, ff.dtc.spn); assertEquals("1,412 rpm", ff.values.toMap()["Engine speed"])
    }

    @Test fun globalRequestAnswersEveryModuleThatHasIt() {
        val sas = simAnswer(BusProfile.IH_CE_B67, false, requestFrame(65259, 255, 0), 0).map { it.sa }.toSet()
        assertTrue(sas.containsAll(setOf(0, 3)))
    }

    @Test fun directedRequestAnswersOnlyThatModule() {
        assertEquals(setOf(3), simAnswer(BusProfile.IH_CE_B67, false, requestFrame(65259, 3, 0), 0).map { it.sa }.toSet())
    }

    @Test fun requestsOffSendNothing() {
        val sent = mutableListOf<Pair<Int, Int>>()
        val src = object : FrameSource {
            override val label = "fake"
            override fun frames(): Flow<List<Frame>> = emptyFlow()
            override fun request(pgn: Int, da: Int) { sent += pgn to da }
        }
        assertEquals(RequestResult.DISABLED, RequestGate(allow = false).send(src, 65227, 255))
        assertTrue(sent.isEmpty())
        assertEquals(RequestResult.SENT, RequestGate(allow = true).send(src, 65227, 255))
        assertEquals(listOf(65227 to 255), sent)
        assertEquals(RequestResult.NO_SOURCE, RequestGate(allow = true).send(null, 65227, 255))
    }
}
