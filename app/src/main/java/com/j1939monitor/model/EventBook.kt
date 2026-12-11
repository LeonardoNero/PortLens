package com.j1939monitor.model

enum class EventKind(val label: String) { BUS("Bus"), MODULE("Module"), FAULTS("Faults"), ADAPTER("Adapter"), SOURCE("Source"), TRANSMIT("Transmit") }

data class BusEvent(val tUs: Long, val kind: EventKind, val text: String, val sa: Int?)

/** Turns successive snapshots into dated events, newest first. Confine to the bus dispatcher. */
class EventBook(private val cap: Int = 500) {
    private val list = ArrayDeque<BusEvent>()
    private var present: Map<Int, Boolean>? = null
    private var codes = emptySet<Triple<Int, Int, Int>>()
    private var lamps = emptySet<String>()
    private var loadHigh = false
    private var conflicts = 0
    private var lost = 0
    private var first = true

    /** Newest first. */
    val events: List<BusEvent> get() = list.toList()

    /** Events added since the last call, oldest first (for the events log file). */
    private val fresh = mutableListOf<BusEvent>()
    fun drainNew(): List<BusEvent> = fresh.toList().also { fresh.clear() }

    private fun add(e: BusEvent) {
        list.addFirst(e); fresh += e
        while (list.size > cap) list.removeLast()
    }

    /** A one-off event from outside the books, such as a Playground send. */
    fun note(tUs: Long, kind: EventKind, text: String) = add(BusEvent(tUs, kind, text, null))

    fun source(tUs: Long, label: String) = add(BusEvent(tUs, EventKind.SOURCE, "Connected to $label", null))

    fun update(nowUs: Long, modules: List<ModuleCard>, faults: FaultState, health: HealthState) {
        val before = present.orEmpty()
        for (m in modules.sortedBy { it.sa }) {
            val was = before[m.sa]
            when {
                was == null -> add(BusEvent(nowUs, EventKind.MODULE, "${m.name} (SA ${m.sa}) joined", m.sa))
                was && !m.present -> add(BusEvent(nowUs, EventKind.MODULE, "${m.name} (SA ${m.sa}) went silent", m.sa))
                !was && m.present -> add(BusEvent(nowUs, EventKind.MODULE, "${m.name} (SA ${m.sa}) came back", m.sa))
            }
        }
        present = before + modules.associate { it.sa to it.present }

        val now = faults.active.flatMap { m -> m.codes.map { Triple(m.sa, it.spn, it.fmi) } }.toSet()
        if (!first || now.isNotEmpty()) {
            (now - codes).forEach { (sa, spn, fmi) -> add(BusEvent(nowUs, EventKind.FAULTS, "New code SA $sa SPN $spn FMI $fmi", sa)) }
            (codes - now).forEach { (sa, spn, fmi) -> add(BusEvent(nowUs, EventKind.FAULTS, "Code cleared SA $sa SPN $spn FMI $fmi", sa)) }
        }
        codes = now
        if (faults.lamps != lamps && !(first && faults.lamps.isEmpty())) {
            add(BusEvent(nowUs, EventKind.FAULTS, "Lamps: ${faults.lamps.sorted().joinToString(", ").ifEmpty { "all off" }}", null))
        }
        lamps = faults.lamps

        if (health.loadNow >= LOAD_HIGH && !loadHigh) add(BusEvent(nowUs, EventKind.BUS, "Bus load high (%.0f %%)".format(health.loadNow), null))
        if (health.loadNow < LOAD_HIGH && loadHigh) add(BusEvent(nowUs, EventKind.BUS, "Bus load back to normal", null))
        loadHigh = health.loadNow >= LOAD_HIGH

        if (health.conflictTotal < conflicts) conflicts = 0
        if (health.lostTotal < lost) lost = 0
        health.conflicts.takeLast(health.conflictTotal - conflicts).forEach {
            add(BusEvent(it.tUs, EventKind.MODULE, "Address conflict on SA ${it.sa}: ${it.after}", it.sa))
        }
        health.lost.takeLast(health.lostTotal - lost).forEach {
            add(BusEvent(it.tUs, EventKind.MODULE, "Address lost on SA ${it.sa}: ${it.after}", it.sa))
        }
        if (health.conflictTotal > conflicts && health.conflicts.isEmpty()) {
            add(BusEvent(nowUs, EventKind.MODULE, "Address conflict (${health.conflictTotal - conflicts})", null))
        }
        conflicts = health.conflictTotal; lost = health.lostTotal
        first = false
    }

    companion object { const val LOAD_HIGH = 70.0 }
}
