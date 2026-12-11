package com.j1939monitor.sim

import com.j1939monitor.bus.Frame
import com.j1939monitor.decode.encode

enum class BusProfile(val label: String) {
    IH_CE_B67("International CE · Cummins B6.7"),
    IH_CE_DT("International CE · MaxxForce DT"),
}

/** One periodic message: [build] gets the route state and the time in seconds. */
class Broadcast(
    val periodMs: Int, val sa: Int, val pgn: Int, val priority: Int,
    val da: Int = 255,
    /** Sent only while this is true for the time in seconds. */
    val active: (Double) -> Boolean = { true },
    val build: (RouteState, Double) -> ByteArray,
)

private const val F = 0xFF.toByte()
private val DM1_CLEAR = byteArrayOf(0x00, F, 0, 0, 0, 0, F, F)

private fun le32(v: Long) = ByteArray(4) { i -> (v ushr (8 * i)).toByte() }

/** Address-claim NAME; manufacturer and function codes here are made up for the simulator. */
private fun name(mfr: Int, func: Int, ident: Int): ByteArray {
    val v = ident.toLong() or (mfr.toLong() shl 21) or (func.toLong() shl 40) or (1L shl 63)
    return le32(v) + le32(v ushr 32)
}

private fun text(s: String) = s.toByteArray(Charsets.ISO_8859_1)

// All identifiers below are simulated, not real vehicles or parts.
private const val VIN = "4DRBUC8N7LB123456*"

fun broadcasts(profile: BusProfile, faults: Boolean): List<Broadcast> {
    val b67 = profile == BusProfile.IH_CE_B67
    val engineCi = if (b67) "CMMNS*B6.7*73581234*SIM*" else "NAV*MAXXFORCE DT*470HM2U1234567*SIM*"
    val engineDm1: ByteArray = when {
        !faults -> DM1_CLEAR
        b67 -> byteArrayOf(0x04, F, 0x9A.toByte(), 0x0C, 0x02, 0x04, F, F)   // SPN 3226 FMI 2, amber
        else -> byteArrayOf(0x04, F, 0xB3.toByte(), 0x0C, 0x00, 0x02, F, F)  // SPN 3251 FMI 0, amber
    }
    val list = mutableListOf(
        Broadcast(20, 0, 61444, 3) { s, _ -> encode(61444, mapOf(190 to s.rpm, 513 to s.loadPct, 512 to s.loadPct, 1483 to 0.0)) },
        Broadcast(50, 0, 61443, 3) { s, _ -> encode(61443, mapOf(91 to s.loadPct, 92 to s.loadPct)) },
        Broadcast(1000, 0, 65262, 6) { s, _ -> encode(65262, mapOf(110 to s.coolantC, 174 to 35.0, 175 to s.oilTempC)) },
        Broadcast(500, 0, 65263, 6) { s, _ -> encode(65263, mapOf(100 to s.oilKpa, 98 to 95.0, 111 to 100.0)) },
        Broadcast(500, 0, 65270, 6) { s, _ -> encode(65270, mapOf(102 to s.boostKpa, 105 to s.intakeC, 173 to s.exhaustC)) },
        Broadcast(100, 0, 65266, 6) { s, _ ->
            val econ = if (s.speedKmh > 1) s.speedKmh / s.fuelRateLph else 0.0
            encode(65266, mapOf(183 to s.fuelRateLph, 184 to econ, 51 to s.loadPct))
        },
        Broadcast(100, 0, 65265, 6) { s, _ -> encode(65265, mapOf(70 to if (s.parked) 1.0 else 0.0, 84 to s.speedKmh)) },
        Broadcast(1000, 0, 65271, 6) { s, _ -> encode(65271, mapOf(167 to s.batteryV, 168 to s.batteryV - 0.1, 158 to s.batteryV - 0.2)) },
        Broadcast(1000, 0, 65253, 6) { _, t -> encode(65253, mapOf(247 to 4812.5 + t / 3600)) },
        Broadcast(1000, 0, 65226, 6) { _, _ -> engineDm1 },
        Broadcast(500, 0, 64946, 6) { s, _ -> encode(64946, mapOf(3251 to 0.5 + s.loadPct / 100 * 4)) },
        Broadcast(500, 0, 64948, 6) { s, _ -> encode(64948, mapOf(3242 to s.exhaustC - 20)) },
        Broadcast(5000, 0, 65260, 6) { _, _ -> text(VIN) },
        Broadcast(5000, 0, 65259, 6) { _, _ -> text(engineCi) },
        Broadcast(5000, 0, 65242, 6) { _, _ -> byteArrayOf(1) + text("SIM-ECM-1.0*") },
        Broadcast(5000, 0, 60928, 6) { _, _ -> name(if (b67) 15 else 18, 0, 0x1E240) },

        Broadcast(10, 3, 61442, 3) { s, _ -> encode(61442, mapOf(191 to s.outputShaftRpm, 161 to s.rpm)) },
        Broadcast(100, 3, 61445, 6) { s, _ -> encode(61445, mapOf(524 to s.gear.toDouble(), 523 to s.gear.toDouble(), 526 to 1.0)) },
        Broadcast(1000, 3, 65272, 6) { s, _ -> encode(65272, mapOf(177 to s.transOilC)) },
        Broadcast(1000, 3, 65226, 6) { _, _ -> DM1_CLEAR },
        Broadcast(5000, 3, 65259, 6) { _, _ -> text("ALLSN*3000PTS*6510987654*SIM*") },
        Broadcast(5000, 3, 60928, 6) { _, _ -> name(33, 3, 0x0A1F3) },
        // Shift torque management: TSC1 to the engine, speed control at current rpm, for 0.5 s every 20 s.
        Broadcast(10, 3, 0, 3, da = 0, active = { t -> t % 20 < 0.5 }) { s, _ ->
            val r = (s.rpm / 0.125).toInt()
            byteArrayOf(0x01, r.toByte(), (r shr 8).toByte(), F, F, F, F, F)
        },

        Broadcast(100, 11, 61441, 6) { s, _ -> encode(61441, mapOf(521 to s.brakePct)) },
        Broadcast(100, 11, 65215, 6) { s, _ -> encode(65215, mapOf(904 to s.speedKmh)) },
        Broadcast(1000, 11, 65226, 6) { _, _ -> DM1_CLEAR },
        Broadcast(5000, 11, 65259, 6) { _, _ -> text("BNDX*EC-80*SIM0001*SIM*") },
        Broadcast(5000, 11, 60928, 6) { _, _ -> name(113, 9, 0x00B21) },

        Broadcast(1000, 23, 65276, 6) { s, _ -> encode(65276, mapOf(96 to s.fuelPct)) },
        Broadcast(1000, 23, 65269, 6) { _, _ -> encode(65269, mapOf(108 to 99.0, 170 to 21.0, 171 to 8.0)) },
        Broadcast(1000, 23, 65226, 6) { _, _ -> DM1_CLEAR },
        Broadcast(5000, 23, 60928, 6) { _, _ -> name(18, 23, 0x00C77) },
        // The cluster asks the engine for the VIN every 30 s (the engine also broadcasts it every 5 s).
        Broadcast(30000, 23, 59904, 6, da = 0) { _, _ -> byteArrayOf(0xEC.toByte(), 0xFE.toByte(), 0) },

        Broadcast(100, 33, 65313, 6) { s, _ -> byteArrayOf(0x21, F, 0x21, 0x11, (s.fuelPct * 2.55).toInt().toByte(), 0, 0x3F, 0xC5.toByte()) },
        Broadcast(1000, 33, 65226, 6) { _, _ -> DM1_CLEAR },
        Broadcast(5000, 33, 60928, 6) { _, _ -> name(18, 33, 0x00D12) },
    )
    if (b67) {
        list += Broadcast(1000, 0, 65110, 6) { s, _ -> encode(65110, mapOf(1761 to s.defPct, 3031 to 25.0)) }
        list += Broadcast(50, 81, 61454, 6) { s, _ -> encode(61454, mapOf(3216 to intakeNox(s))) }
        list += Broadcast(50, 82, 61455, 6) { s, _ ->
            encode(61455, mapOf(3226 to if (s.coolantC > 70) 5 + s.loadPct * 0.35 else intakeNox(s)))
        }
    }
    return list
}

private fun intakeNox(s: RouteState) = 150 + s.loadPct / 100 * 750

/** Every frame due in [fromUs, toUs), in time order. Pure and deterministic. */
fun simulate(profile: BusProfile, faults: Boolean, fromUs: Long, toUs: Long): List<Frame> {
    val list = broadcasts(profile, faults)
    val out = mutableListOf<Frame>()
    list.forEachIndexed { idx, b ->
        val period = b.periodMs * 1000L
        val offset = period * idx / list.size
        var k = if (fromUs <= offset) 0L else (fromUs - offset + period - 1) / period
        while (true) {
            val t = offset + k * period
            if (t >= toUs) break
            k++
            if (t < fromUs) continue
            val tSec = t / 1e6
            if (faults && b.sa == 33 && (tSec % Route.LOOP_S) in 200.0..230.0) continue
            if (!b.active(tSec)) continue
            out += Frame(t, b.pgn, b.priority, b.sa, b.da, b.build(Route.at(tSec), tSec))
        }
    }
    if (faults) out += healthEvents(fromUs, toUs)
    out.sortBy { it.tUs }
    return out
}

/**
 * Faults scenario, once per route loop: another module (higher NAME) claims the body controller's SA 33,
 * the body controller defends it with its own claim, the intruder gives up with a cannot-claim from SA 254,
 * then the engine aborts a transport session.
 */
private fun healthEvents(fromUs: Long, toUs: Long): List<Frame> {
    val loopUs = (Route.LOOP_S * 1_000_000).toLong()
    val out = mutableListOf<Frame>()
    var k = fromUs / loopUs
    while (k * loopUs < toUs) {
        val base = k * loopUs
        listOf(
            Frame(base + 300_000_000, 60928, 6, 33, 255, name(18, 33, 0x0BEEF)),
            Frame(base + 300_250_000, 60928, 6, 33, 255, name(18, 33, 0x00D12)),
            Frame(base + 300_500_000, 60928, 6, 254, 255, name(18, 33, 0x0BEEF)),
            Frame(base + 310_000_000, 60416, 7, 0, 33, byteArrayOf(-1, 3, -1, -1, -1, 0xE3.toByte(), 0xFE.toByte(), 0)),
        ).filter { it.tUs in fromUs until toUs }.forEach { out += it }
        k++
    }
    return out
}

private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

/** Answers a diagnostic request as the simulated modules would, 30 ms after [tUs]. Pure. */
fun simAnswer(profile: BusProfile, faults: Boolean, req: Frame, tUs: Long): List<Frame> {
    if (req.pgn != 59904 || req.data.size < 3) return emptyList()
    val pgn = (req.data[0].toInt() and 0xFF) or ((req.data[1].toInt() and 0xFF) shl 8) or ((req.data[2].toInt() and 0xFF) shl 16)
    val at = tUs + 30_000
    val b67 = profile == BusProfile.IH_CE_B67
    fun from(sa: Int) = req.da == 255 || req.da == sa
    return when (pgn) {
        65227 -> if (!from(0)) emptyList() else listOf(Frame(at, 65227, 6, 0, 255,
            if (b67) b(0x00, 0xFF, 0x0C, 0x11, 0x12, 0x03, 0x90, 0x0C, 0x02, 0x01)      // 4364/18 OC 3, 3216/2 OC 1
            else b(0x00, 0xFF, 0xE7, 0x0A, 0x07, 0x02, 0xB3, 0x0C, 0x10, 0x01)))       // 2791/7 OC 2, 3251/16 OC 1
        65229 -> if (!from(0)) emptyList() else listOf(Frame(at, 65229, 6, 0, 255, when {
            !faults -> ByteArray(8)
            // length, DTC, torque mode, boost 120 kPa, 1,412 rpm, load 41 %, coolant 88 °C, 62 km/h
            b67 -> b(12, 0x9A, 0x0C, 0x02, 0x04, 0x00, 0x3C, 0x20, 0x2C, 0x29, 0x80, 0x00, 0x3E)
            else -> b(12, 0xB3, 0x0C, 0x00, 0x02, 0x00, 0x3C, 0x20, 0x2C, 0x29, 0x80, 0x00, 0x3E)
        }))
        else -> broadcasts(profile, faults).filter { it.pgn == pgn && from(it.sa) }.distinctBy { it.sa }
            .map { Frame(at, it.pgn, it.priority, it.sa, 255, it.build(Route.at(at / 1e6), at / 1e6)) }
    }
}
