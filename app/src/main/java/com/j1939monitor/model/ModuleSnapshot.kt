package com.j1939monitor.model

import com.j1939monitor.decode.SaNames

class ModuleCard(
    val sa: Int, val name: String, val present: Boolean, val lastSeen: Long,
    val componentId: String?, val softwareId: String?, val nameRaw: ByteArray?, val nameText: String?,
    val conflict: Boolean, val msgPerSec: Double,
)

/** A module is missing once it has been silent this long. */
const val MISSING_US = 3_000_000L

fun BusModel.moduleSnapshot(nowUs: Long): List<ModuleCard> {
    val conflicted = health.conflicts.map { it.sa }.toSet()
    return addrs.values.filter { it.sa != 254 && it.sa != com.j1939monitor.bus.TOOL_SA }.map { a ->
        val raw = health.holderName(a.sa)
        ModuleCard(
            sa = a.sa, name = SaNames.name(a.sa), present = nowUs - a.last < MISSING_US, lastSeen = a.last,
            componentId = texts[a.sa to 65259], softwareId = texts[a.sa to 65242],
            nameRaw = raw, nameText = a.name?.let { "mfr ${it.manufacturer} · fn ${it.function} · inst ${it.functionInstance} · id ${it.identity}" },
            conflict = a.sa in conflicted, msgPerSec = a.rate(nowUs),
        )
    }
}
