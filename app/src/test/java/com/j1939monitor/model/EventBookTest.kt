package com.j1939monitor.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventBookTest {
    private fun card(sa: Int, present: Boolean) = ModuleCard(sa, "M$sa", present, 0, null, null, null, null, false, 0.0)
    private fun code(sa: Int, spn: Int) = CodeCard(sa, spn, 2, 1, "amber", false, "d", "s", emptyList())
    private fun faults(codes: List<CodeCard> = emptyList(), lamps: Set<String> = emptySet()) =
        FaultState(lamps, codes.groupBy { it.sa }.map { (sa, l) -> ModuleCodes(sa, "M$sa", l) }, emptyList(), codes.size, 0)
    private fun health(load: Double = 10.0, conflicts: Int = 0) =
        HealthState(load, 0.0, 0.0, emptyList(), 0.0, 0.0, 0, 0, 0, 0, emptyList(), emptyList(), emptyList(), conflictTotal = conflicts, lostTotal = 0)

    @Test fun sourceFirst() {
        val b = EventBook(); b.source(0, "Simulated")
        assertEquals(EventKind.SOURCE, b.events.single().kind)
    }

    @Test fun silentThenBackIsTwoEvents() {
        val b = EventBook()
        b.update(0, listOf(card(33, true)), faults(), health())
        repeat(5) { b.update(1_000_000L * it, listOf(card(33, false)), faults(), health()) }
        repeat(5) { b.update(9_000_000L + it, listOf(card(33, true)), faults(), health()) }
        val texts = b.events.filter { it.kind == EventKind.MODULE }.map { it.text }
        assertEquals(3, texts.size)
        assertTrue(texts[0].contains("came back")); assertTrue(texts[1].contains("went silent")); assertTrue(texts[2].contains("joined"))
    }

    @Test fun newCodeAndCleared() {
        val b = EventBook()
        b.update(0, emptyList(), faults(listOf(code(0, 3226))), health())
        b.update(1, emptyList(), faults(listOf(code(0, 3226))), health())
        b.update(2, emptyList(), faults(), health())
        val t = b.events.filter { it.kind == EventKind.FAULTS }.map { it.text }
        assertEquals(2, t.size); assertTrue(t[0].contains("cleared")); assertTrue(t[1].contains("SPN 3226 FMI 2"))
    }

    @Test fun lampChange() {
        val b = EventBook()
        b.update(0, emptyList(), faults(), health())
        b.update(1, emptyList(), faults(lamps = setOf("Amber")), health())
        assertTrue(b.events.first().text.contains("Amber"))
    }

    @Test fun busLoadAndConflict() {
        val b = EventBook()
        b.update(0, emptyList(), faults(), health())
        b.update(1, emptyList(), faults(), health(load = 80.0, conflicts = 1))
        val t = b.events.map { it.kind to it.text }
        assertTrue(t.any { it.first == EventKind.BUS && it.second.contains("high") })
        assertTrue(t.any { it.first == EventKind.MODULE && it.second.contains("conflict") })
    }

    @Test fun capped() {
        val b = EventBook(cap = 10)
        repeat(30) { b.update(it.toLong(), listOf(card(it, true)), faults(), health()) }
        assertEquals(10, b.events.size)
    }

    @Test fun transmitNoteAlwaysRecorded() {
        val b = EventBook()
        b.note(5, EventKind.TRANSMIT, "Fired PGN 65280")
        assertEquals(EventKind.TRANSMIT, b.events.first().kind)
        assertEquals("Fired PGN 65280", b.drainNew().single().text)
    }
}
