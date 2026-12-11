package com.j1939monitor.ui.modules

import org.junit.Assert.assertTrue
import org.junit.Test

class MapLayoutTest {
    @Test fun manyModulesOnNarrowScreenDoNotOverlap() {
        val w = 312f; val boxW = 76f; val boxH = 40f
        val pos = mapLayout((0 until 24).toList(), w, 170f, boxW, 6f)
        val list = pos.values.toList()
        for (c in list) assertTrue("off canvas $c", c.x - boxW / 2 >= 0f && c.x + boxW / 2 <= w)
        for (i in list.indices) for (j in i + 1 until list.size) {
            val a = list[i]; val b = list[j]
            val apart = kotlin.math.abs(a.x - b.x) >= boxW || kotlin.math.abs(a.y - b.y) >= boxH
            assertTrue("overlap $a $b", apart)
        }
    }
}
