package com.j1939monitor.playground

import com.j1939monitor.bus.Frame

/** Something that changed on the bus during a capture, or a mark (then [mark] is set and the rest is empty). */
class CaptureEvent(
    val id: Int, val tUs: Long, val sa: Int, val pgn: Int, val da: Int, val priority: Int,
    /** Null for a message not seen before. */
    val before: ByteArray?, val after: ByteArray,
    /** Byte indexes that differ from [before]. */
    val changed: Set<Int>, val mark: String? = null,
)

/**
 * Hides steady traffic. For [learnUs] after [start] it only learns: every message seen, and which bytes
 * of each move on their own (counters, RPM). After that it reports new messages and changes in bytes that
 * held still while learning. Confine to the bus dispatcher.
 */
class CaptureBook(private val learnUs: Long = 3_000_000, private val cap: Int = 500) {
    private class St(var data: ByteArray) {
        var noisy = BooleanArray(data.size)
        /** Time of each byte's recent reported changes; [QUIET_AFTER] within [QUIET_WINDOW_US] makes it noisy. */
        var recent = Array(data.size) { ArrayDeque<Long>() }
        /** Values each byte has taken since learning ended; a switch has a few, a moving value many. */
        var values = Array(data.size) { mutableSetOf(data[it]) }
    }
    private val streams = HashMap<Pair<Int, Int>, St>()
    private val list = ArrayDeque<CaptureEvent>()
    private var startUs: Long? = null
    private var nextId = 1

    val running get() = startUs != null
    /** Hide bytes that keep changing. Off for auto-find, where the user flips a switch quickly on purpose. */
    var quietMoving = true
    /** Newest first. */
    val events: List<CaptureEvent> get() = list.toList()

    fun start(nowUs: Long) { streams.clear(); list.clear(); startUs = nowUs }
    fun stop() { startUs = null }
    fun learning(nowUs: Long): Boolean = startUs?.let { nowUs - it < learnUs } ?: false

    fun mark(tUs: Long, text: String) = add(CaptureEvent(nextId++, tUs, -1, -1, -1, 0, null, ByteArray(0), emptySet(), text))

    fun onFrame(f: Frame) {
        val start = startUs ?: return
        val key = f.sa to f.pgn
        val st = streams[key]
        val learning = f.tUs - start < learnUs
        if (st == null) {
            streams[key] = St(f.data.copyOf())
            if (!learning) add(CaptureEvent(nextId++, f.tUs, f.sa, f.pgn, f.da, f.priority, null, f.data.copyOf(), f.data.indices.toSet()))
            return
        }
        if (st.data.size != f.data.size) {
            st.noisy = st.noisy.copyOf(maxOf(st.noisy.size, f.data.size))
            st.recent = Array(maxOf(st.recent.size, f.data.size)) { st.recent.getOrNull(it) ?: ArrayDeque() }
            st.values = Array(maxOf(st.values.size, f.data.size)) { st.values.getOrNull(it) ?: mutableSetOf() }
        }
        val changed = f.data.indices.filter { i -> i >= st.data.size || st.data[i] != f.data[i] }
        if (learning) {
            changed.forEach { st.noisy[it] = true }
        } else {
            val real = changed.filterNot { st.noisy[it] }.toSet()
            // A byte that keeps changing is a moving value, not a switch: report it a few times, then hide it.
            real.forEach { i ->
                val q = st.recent[i]; q.addLast(f.tUs)
                while (q.isNotEmpty() && f.tUs - q.first() > QUIET_WINDOW_US) q.removeFirst()
                val vs = st.values[i]; vs += f.data[i]
                if ((quietMoving && q.size >= QUIET_AFTER) || vs.size > MAX_SWITCH_VALUES) st.noisy[i] = true
            }
            if (real.isNotEmpty()) add(CaptureEvent(nextId++, f.tUs, f.sa, f.pgn, f.da, f.priority, st.data.copyOf(), f.data.copyOf(), real))
        }
        st.data = f.data.copyOf()
    }

    companion object {
        /** A byte that changes this often within [QUIET_WINDOW_US] is a moving value and is hidden. */
        const val QUIET_AFTER = 3
        const val QUIET_WINDOW_US = 2_000_000L
        /** A byte that takes more values than this is a measurement, not a switch, and is hidden. */
        const val MAX_SWITCH_VALUES = 3
    }

    private fun add(e: CaptureEvent) { list.addFirst(e); while (list.size > cap) list.removeLast() }
}
