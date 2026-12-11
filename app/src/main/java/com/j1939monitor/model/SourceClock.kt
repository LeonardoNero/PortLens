package com.j1939monitor.model

/**
 * Source time that keeps moving when frames stop arriving, so rates fall to zero and highlights fade
 * on a quiet bus instead of freezing at the last frame's time. Confine to the bus dispatcher.
 */
class SourceClock {
    private var lastUs = 0L
    private var atNanos: Long? = null

    fun onIngest(lastUs: Long, nowNanos: Long) { this.lastUs = lastUs; atNanos = nowNanos }

    fun now(nowNanos: Long): Long = lastUs + ((atNanos?.let { nowNanos - it } ?: 0L).coerceAtLeast(0) / 1000)
}
