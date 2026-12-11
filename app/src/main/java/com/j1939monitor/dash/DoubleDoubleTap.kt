package com.j1939monitor.dash

/** True on the second double-tap within [windowMs] of the first, then starts over. */
class DoubleDoubleTap(private val windowMs: Long = 1500) {
    private var firstAt: Long? = null

    fun onDoubleTap(nowMs: Long): Boolean {
        val f = firstAt
        if (f != null && nowMs - f <= windowMs) { firstAt = null; return true }
        firstAt = nowMs
        return false
    }
}
