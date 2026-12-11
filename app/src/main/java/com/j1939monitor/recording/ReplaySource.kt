package com.j1939monitor.recording

import com.j1939monitor.bus.Frame
import com.j1939monitor.bus.FrameSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow

/** Shared between the replay and the banner: [speed] 0 = paused, 1 or 4. */
class ReplayControl {
    val speed = MutableStateFlow(1)
    internal val _position = MutableStateFlow(0L)
    val positionUs: StateFlow<Long> = _position.asStateFlow()
}

/**
 * Plays [rec] from [startUs] in recording time, paced by [control]'s speed. Frames before [startUs] are
 * sent unpaced first. At the end it pauses there.
 * Frame times stay as recorded, so every pane shows recording time.
 */
class ReplaySource(private val rec: Recording, private val startUs: Long, private val control: ReplayControl, private val tickMs: Long = 50) : FrameSource {
    override val label = "Replay · ${rec.source}"

    override fun frames(): Flow<List<Frame>> = flow {
        val frames = rec.frames
        var i = frames.binarySearchBy(startUs) { it.tUs }.let { if (it < 0) -it - 1 else it }
        // Step back over frames sharing the start time.
        while (i > 0 && frames[i - 1].tUs >= startUs) i--
        var pos = startUs
        control._position.value = pos
        // Feed what came before the seek point at once (even when paused), so messages sent only
        // once or rarely (VIN, component IDs, codes) are there. Times only move forward.
        frames.subList(0, i).chunked(5000).forEach { emit(it) }
        while (true) {
            delay(tickMs)
            val speed = control.speed.value
            if (speed <= 0) continue
            pos += tickMs * 1000 * speed
            val from = i
            while (i < frames.size && frames[i].tUs <= pos) i++
            if (i >= frames.size) pos = frames.lastOrNull()?.tUs ?: pos
            control._position.value = pos
            if (i > from) emit(frames.subList(from, i).toList())
            if (i >= frames.size) control.speed.value = 0
        }
    }
}
