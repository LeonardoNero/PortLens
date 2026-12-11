package com.j1939monitor.emulate

import com.j1939monitor.ui.emulate.squirclePoint
import com.j1939monitor.ui.emulate.squircleAt
import com.j1939monitor.ui.emulate.quadrantAngle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SquircleTest {
    private fun dist(p: Pair<Double, Double>) = hypot(p.first - 100, p.second - 100)

    @Test fun cornersPushOut() {
        // t for 45°: 225 - 270t = 45 → t = 2/3; for 0°: t = 225/270
        val corner = dist(squirclePoint(2.0 / 3, 70.0))
        val side = dist(squirclePoint(225.0 / 270, 70.0))
        assertEquals(70.0, side, 1e-9)
        assertTrue(corner > side + 10)
    }

    @Test fun endsAt225AndMinus45() {
        val (x0, y0) = squirclePoint(0.0, 70.0)
        val (x1, y1) = squirclePoint(1.0, 70.0)
        assertTrue(x0 < 100 && y0 > 100)   // lower left
        assertTrue(x1 > 100 && y1 > 100)   // lower right
        assertEquals(x0 - 100, 100 - x1, 1e-9); assertEquals(y0, y1, 1e-9)
    }

    @Test fun angleHelperFollowsOutline() {
        val (x0, y0) = squircleAt(0.0, 50.0)
        assertEquals(150.0, x0, 1e-9); assertEquals(100.0, y0, 1e-9)
        val (x45, y45) = squircleAt(45.0, 50.0)
        val k = 1.0 / Math.pow(0.5, 0.25)
        assertEquals(100 + 50 * k * Math.cos(Math.PI / 4), x45, 1e-9); assertEquals(100 - 50 * k * Math.sin(Math.PI / 4), y45, 1e-9)
    }

    @Test fun quadrantFractionMapsAlongArc() {
        assertEquals(160.0, quadrantAngle(135.0, 50.0, 0.0), 1e-9)
        assertEquals(120.0, quadrantAngle(135.0, 50.0, 0.8), 1e-9)
    }
}
