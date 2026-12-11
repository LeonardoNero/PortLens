package com.j1939monitor.sim

import kotlin.math.sin

data class RouteState(
    val speedKmh: Double,
    val rpm: Double,
    val loadPct: Double,
    val coolantC: Double,
    val oilTempC: Double,
    val oilKpa: Double,
    val boostKpa: Double,
    val intakeC: Double,
    val exhaustC: Double,
    val fuelRateLph: Double,
    val gear: Int,
    val brakePct: Double,
    val parked: Boolean,
    val batteryV: Double,
    val fuelPct: Double,
    val defPct: Double,
    val transOilC: Double,
    /** Allison output shaft speed. */
    val outputShaftRpm: Double,
)

/**
 * A plausible school-bus duty cycle for a 6.7 L diesel with an Allison 6-speed.
 * Speed, gear and load repeat every [LOOP_S]; warm-up, fuel and DEF follow absolute time.
 */
object Route {
    const val LOOP_S = 600.0
    private val RATIOS = doubleArrayOf(0.0, 3.10, 1.81, 1.41, 1.00, 0.71, 0.61)
    private const val AXLE = 4.33
    private const val REVS_PER_KM = 500.0
    private const val IDLE = 700.0

    private data class Drive(val speed: Double, val load: Double, val brake: Double, val parked: Boolean, val coldIdle: Double?)

    private fun drive(t: Double): Drive = when {
        t < 60 -> Drive(0.0, 8.0, 0.0, true, 900 - 200 * t / 60)
        t < 360 -> {
            val c = (t - 60) % 30
            when {
                c < 8 -> Drive(40 * c / 8, 70.0, 0.0, false, null)
                c < 16 -> Drive(40.0, 35.0, 0.0, false, null)
                c < 22 -> Drive(40 * (1 - (c - 16) / 6), 0.0, 35.0, false, null)
                else -> Drive(0.0, 8.0, 30.0, false, null)
            }
        }
        t < 540 -> {
            val ramp = (t - 360) / 20
            if (ramp < 1) Drive(90 * ramp, 75.0, 0.0, false, null) else Drive(90.0, 55.0, 0.0, false, null)
        }
        t < 570 -> Drive(90 * (1 - (t - 540) / 30), 0.0, 20.0, false, null)
        else -> Drive(0.0, 8.0, if (t < 580) 30.0 else 0.0, t >= 580, null)
    }

    fun at(tSec: Double): RouteState {
        val t = ((tSec % LOOP_S) + LOOP_S) % LOOP_S
        val d = drive(t)
        val wheelRpm = d.speed * REVS_PER_KM / 60
        val output = wheelRpm * AXLE
        var gear = if (d.parked) 0 else 1
        var rpm = d.coldIdle ?: IDLE
        if (d.speed > 0.5) {
            gear = (6 downTo 1).first { g -> output * RATIOS[g] >= 1300 || g == 1 }
            rpm = maxOf(IDLE, output * RATIOS[gear])
        }
        val warm = minOf(tSec, 300.0) / 300
        val coolant = if (tSec < 300) 10 + 75 * warm else 85 + 3.5 * (1 + sin(tSec / 40))
        val highway = if (t in 380.0..540.0) 1.0 else 0.0
        val load = d.load
        return RouteState(
            speedKmh = d.speed,
            rpm = rpm,
            loadPct = load,
            coolantC = coolant,
            oilTempC = coolant - 5 + 13 * highway,
            oilKpa = 140 + (rpm - IDLE) / 1300 * 240,
            boostKpa = load / 100 * 180 * (if (rpm > 1000) 1.0 else 0.4),
            intakeC = 25 + load * 0.2,
            exhaustC = 180 + load * 4,
            fuelRateLph = 2 + load / 100 * rpm / 2000 * 45,
            gear = gear,
            brakePct = d.brake,
            parked = d.parked,
            batteryV = 14.1,
            fuelPct = 62.4 - 0.5 * tSec / LOOP_S,
            defPct = 78.0 - 0.5 * tSec / LOOP_S,
            transOilC = 40 + minOf(1.0, tSec / 400) * 45 + 5 * highway,
            outputShaftRpm = output,
        )
    }
}
