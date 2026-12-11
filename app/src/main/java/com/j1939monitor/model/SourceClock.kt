package com.j1939monitor.model

/**
 * Source time that keeps moving when frames stop arriving, so rates fall to zero and highlights fade
 * on a quiet bus instead of freezing at the last frame's time. Never runs backwards.
 * Confine to the bus dispatcher.
 */
class SourceClock {
    private var lastUs = 0L
    private var atNanos: Long? = null
    private var highest = 0L

    /** Call after each batch. A batch with no new frames ([lastUs] unchanged) leaves the clock running. */
    fun onIngest(lastUs: Long, nowNanos: Long) {
        if (atNanos != null && lastUs <= this.lastUs) return
        this.lastUs = lastUs
        atNanos = nowNanos
    }

    fun now(nowNanos: Long): Long {
        val t = lastUs + ((atNanos?.let { nowNanos - it } ?: 0L).coerceAtLeast(0) / 1000)
        highest = maxOf(highest, t)
        return highest
    }
}
