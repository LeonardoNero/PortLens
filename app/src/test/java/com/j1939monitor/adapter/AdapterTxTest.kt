package com.j1939monitor.adapter

import com.j1939monitor.bus.Frame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdapterTxTest {
    private val name = ByteArray(8) { (it + 1).toByte() }

    @Test fun claimFrameBecomesProtectCommand() {
        val a = AdapterTx.plan(Frame(0, 60928, 6, 33, 255, name))
        assertTrue(a is TxAction.Claim)
        a as TxAction.Claim
        assertEquals(33, a.sa); assertArrayEquals(Rp1210Codec.claim(33, name), a.payload)
    }

    @Test fun dataFrameIsEncoded() {
        val f = Frame(0, 57344, 6, 33, 255, ByteArray(8) { -1 })
        val a = AdapterTx.plan(f) as TxAction.Send
        assertArrayEquals(Rp1210Codec.encode(57344, 6, 33, 255, f.data), a.message)
    }

    @Test fun tooLongRefused() = assertTrue(AdapterTx.plan(Frame(0, 65280, 6, 33, 255, ByteArray(1786))) is TxAction.Refuse)

    @Test fun badClaimRefused() = assertTrue(AdapterTx.plan(Frame(0, 60928, 6, 33, 255, ByteArray(3))) is TxAction.Refuse)

    @Test fun sendResultCodes() {
        assertTrue(AdapterTx.ok(0)); assertTrue(AdapterTx.ok(5)); assertTrue(!AdapterTx.ok(-1))
    }
}
