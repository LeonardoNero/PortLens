package com.j1939monitor.emulate

import com.j1939monitor.bus.Frame

enum class LearnStep(val prompt: String) {
    IDLE("Not learning"),
    BASELINE("Leave the switch off. Listening to the bus…"),
    FLIP_ON("Flip the real switch ON now"),
    FLIP_OFF("Now flip it OFF"),
    DONE("Got it. Pick the message and save"),
}

/** One message that changed when the switch was flipped. [off] is empty for a message that only appeared then. */
class LearnCandidate(
    val sa: Int, val pgn: Int, val da: Int, val priority: Int,
    val off: ByteArray, val on: ByteArray, val changed: Set<Int>, val atUs: Long,
) { var offSeen = false; internal set }

/**
 * Finds the frame a real switch sends: it listens for a baseline (bytes that move then are noise), then reports
 * the first messages whose steady bytes change when the switch goes on, and notices when they go back.
 * Not thread-safe: feed it from the bus dispatcher.
 */
class SwitchLearner(private val baselineUs: Long = 3_000_000) {
    private class St(var data: ByteArray, val noisy: MutableSet<Int> = mutableSetOf())
    private val streams = HashMap<Pair<Int, Int>, St>()
    private var startUs: Long? = null
    private val list = ArrayList<LearnCandidate>()
    /** Senders to ignore (the phone's own addresses). */
    var exclude: Set<Int> = emptySet()

    val candidates: List<LearnCandidate> get() = list.toList()

    fun start(nowUs: Long) { streams.clear(); list.clear(); startUs = nowUs }
    fun cancel() { startUs = null; streams.clear(); list.clear() }

    fun step(nowUs: Long): LearnStep {
        val s = startUs ?: return LearnStep.IDLE
        return when {
            nowUs - s < baselineUs -> LearnStep.BASELINE
            list.isEmpty() -> LearnStep.FLIP_ON
            list.none { it.offSeen } -> LearnStep.FLIP_OFF
            else -> LearnStep.DONE
        }
    }

    fun onFrame(f: Frame) {
        val s = startUs ?: return
        if (f.sa in exclude || f.pgn == 60928 || f.pgn == 59904) return
        val key = f.sa to f.pgn
        val st = streams[key]
        val learning = f.tUs - s < baselineUs
        if (st == null) {
            streams[key] = St(f.data.copyOf())
            if (!learning && list.none { it.sa == f.sa && it.pgn == f.pgn })
                list += LearnCandidate(f.sa, f.pgn, f.da, f.priority, ByteArray(0), f.data.copyOf(), f.data.indices.toSet(), f.tUs)
            return
        }
        val diff = (0 until maxOf(st.data.size, f.data.size)).filter { st.data.getOrNull(it) != f.data.getOrNull(it) }.toSet()
        if (learning) { st.noisy += diff; st.data = f.data.copyOf(); return }
        val c = list.firstOrNull { it.sa == f.sa && it.pgn == f.pgn }
        if (c != null) {
            // Back to the "off" bytes on every byte that changed: the switch went off.
            if (c.off.isNotEmpty() && c.changed.all { f.data.getOrNull(it) == c.off.getOrNull(it) }) c.offSeen = true
            st.data = f.data.copyOf()
            return
        }
        val steady = diff - st.noisy
        if (steady.isNotEmpty()) list += LearnCandidate(f.sa, f.pgn, f.da, f.priority, st.data.copyOf(), f.data.copyOf(), steady, f.tUs)
        st.data = f.data.copyOf()
    }
}

/** Key under which a binding's confirmation is saved for one make of vehicle. */
fun confirmKey(make: String, id: String) = "$make|$id"
