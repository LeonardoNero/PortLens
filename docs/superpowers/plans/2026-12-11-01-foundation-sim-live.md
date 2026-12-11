# J1939 Monitor, plan 1 of 8: foundation, simulated school bus, Live pane

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An Android app that installs on Daniel's phone, runs the simulated International CE school bus, and shows it decoded in the Live pane, with the unified Settings screen in place.

**Architecture:** Pure-Kotlin core (frame model, PGN/SPN tables, decoder, bus model, simulator) with no Android imports, unit-tested on the JVM. A `FrameSource` hands batches of frames to a `BusModel` on one single-threaded dispatcher; a ViewModel snapshots the model every 250 ms into immutable UI state for Compose.

**Tech Stack:** Kotlin 2.2.10, AGP 9.5.3, Gradle 9.6.0, Jetpack Compose (BOM 2025.05.01, Material 3), coroutines 1.10.2, DataStore Preferences, JUnit 4. Same toolchain as `C:\Users\abran\OneDrive\Documents\Claude\Code\Decelerometer`, which already builds on this machine.

**Spec:** Claude Doc "J1939 Android bus monitor: design", https://claude.ai/artifact/9EWPcWvZKSLhFKQzRDunkr (approved by Daniel 2026-12-11). Decoding reference: `C:\Users\abran\Downloads\j1939_debugger.py`. Mockups: https://claude.ai/artifact/GhYVZnwBn6hYpbxQbXM8bG

## The eight plans

Each plan ends with an app that runs on the phone.

1. **This plan:** foundation, simulated bus, Live pane, Settings shell.
2. NEXIQ adapter: native C++ bridge, Bluetooth scan/pair, connection settings, adapter info.
3. Dashboard: thermometer gauges, picker, system chips, normal ranges.
4. Fault codes pane and Log pane, diagnostic requests (DM2/DM4/CI/SOFT).
5. Health pane and file logging.
6. Module inventory with bus map, Event timeline.
7. Recordings (record, replay, candump import) and Baseline compare.
8. Playground and Playground safety settings.

## Global Constraints

- Project root: `C:\Users\abran\Coding Projects\J1939Android`. Git repo, private, never pushed to a public remote.
- `applicationId` and `namespace`: `com.j1939monitor`. App label: `J1939 Monitor`.
- `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`, Java/JVM target 17.
- Core packages (`bus`, `decode`, `model`, `sim`) import nothing from `android.*` or `androidx.*`.
- NEXIQ driver `.so`, ini and firmware files are never committed (plan 2 adds them via a gitignored path).
- Dark theme only. Colours from the mockups: background `#0F1419`, surface `#161C24`, divider `#263040`, accent `#4FC3F7`, amber `#F5B041`, red `#EF5350`, green `#66BB6A`, primary text `#E6EDF3`, secondary text `#9AA7B4`. Monospace (`FontFamily.Monospace`) for every number, address, PGN and byte.
- Touch targets at least 48 dp.
- The simulator is read-only: nothing in this plan transmits.

## Review Focus

1. **J1939 "not available" bytes (0xFF / 0xFE ranges).** Must show as "n/a" or "error", never as a huge number like 8031 rpm. Owned by Task 2 (`rawStatusFlagsNotAvailableAndError`).
2. **Messages longer than 8 bytes** (VIN, component ID, DM1 with several codes) arrive already reassembled. Decoder and model must accept any length up to 1785 bytes. Owned by Task 3 (`ingestsLongMessage`).
3. **A module that goes silent.** Its rate must fall to 0 msg/s within about 3 s, not freeze at its last rate. Owned by Task 3 (`rateDropsToZeroWhenSilent`).
4. **Units switch while running.** Min/max must convert with the current value, not stay in old units. Owned by Task 5 (`usUnitsConvertMinMaxToo`).
5. **Rotating the phone or leaving the app.** The simulation keeps running in the ViewModel and the Live list keeps its expanded rows. Owned by Task 6 (manual check step).

---

### Task 1: Project scaffold that installs and opens

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `.gitignore`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/java/com/j1939monitor/MainActivity.kt`, `app/src/main/java/com/j1939monitor/ui/theme/Theme.kt`, `app/src/main/res/values/strings.xml`
- Copy from Decelerometer: `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`, `local.properties` (its `sdk.dir` line only)

**Interfaces:**
- Produces: `J1939Theme(content: @Composable () -> Unit)` and `object Palette { val Bg; val Surface; val Divider; val Accent; val Amber; val Red; val Green; val Text; val TextDim }` (all `Color`).

- [ ] **Step 1: `git init`, then create the Gradle files.** Mirror Decelerometer's `settings.gradle.kts`, root `build.gradle.kts` and `app/build.gradle.kts` with `rootProject.name = "J1939Monitor"`, namespace/applicationId `com.j1939monitor`, and these extra dependencies: `androidx.datastore:datastore-preferences:1.1.1`, `androidx.compose.material:material-icons-extended` (from the BOM), `testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")`. `.gitignore`: `.gradle/`, `build/`, `local.properties`, `.idea/`, `*.iml`, `app/src/main/jniLibs/`, `app/src/main/assets/nexiq/`.
- [ ] **Step 2: Manifest and activity.** One activity, `android:theme="@android:style/Theme.Material.NoActionBar"`, no permissions yet. `MainActivity` calls `enableEdgeToEdge()` and `setContent { J1939Theme { Text("J1939 Monitor") } }`.
- [ ] **Step 3: Build.** Run `.\gradlew.bat :app:assembleDebug`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 4: Install on the phone.** Run `.\gradlew.bat :app:installDebug`, then `adb shell am start -n com.j1939monitor/.MainActivity`. Expected: the phone shows "J1939 Monitor" on a dark background. (`adb` is in `%LOCALAPPDATA%\Android\Sdk\platform-tools`.)
- [ ] **Step 5: Commit.** `git add -A && git commit -m "chore: scaffold J1939 Monitor app"`

---

### Task 2: Frame model, PGN/SPN tables and decoding

**Files:**
- Create: `app/src/main/java/com/j1939monitor/bus/Frame.kt`, `.../decode/SpnTable.kt`, `.../decode/SaNames.kt`, `.../decode/Decode.kt`, `.../decode/Units.kt`
- Test: `app/src/test/java/com/j1939monitor/decode/DecodeTest.kt`

**Interfaces:**
- Produces:
  - `data class Frame(val tUs: Long, val pgn: Int, val priority: Int, val sa: Int, val da: Int, val data: ByteArray)` (equals/hashCode over content). `companion fun fromCanId(tUs: Long, id: Int, data: ByteArray): Frame`. `val isPdu1: Boolean` (PF < 240).
  - `data class SpnDef(val spn: Int, val name: String, val startBit: Int, val nbits: Int, val scale: Double, val offset: Double, val unit: String)` and `fun sp(spn, name, byte, nbytes, scale, offset, unit): SpnDef` (byte is 1-based, as in the Python).
  - `data class PgnDef(val pgn: Int, val acronym: String, val name: String, val spns: List<SpnDef>)`; `object SpnTable { val pgns: Map<Int, PgnDef>; fun info(pgn: Int): Pair<String, String> }`.
  - `object SaNames { fun name(sa: Int): String }`.
  - `fun extract(data: ByteArray, startBit: Int, nbits: Int): Long?`, `fun rawStatus(raw: Long, nbits: Int): String?` ("n/a", "error" or null), `fun physical(def: SpnDef, data: ByteArray): Double?` (null for short data or n/a/error).
  - `data class Dtc(val spn: Int, val fmi: Int, val oc: Int)`; `data class Dm1(val lamps: Set<String>, val dtcs: List<Dtc>)`; `fun parseDm1(data: ByteArray): Dm1` (lamp names `MIL`, `RedStop`, `Amber`, `Protect`).
  - `data class J1939Name(val manufacturer: Int, val function: Int, val functionInstance: Int, val identity: Int)`; `fun parseName(data: ByteArray): J1939Name?`.
  - `fun decodeAscii(data: ByteArray): String` (split on `*`, trim, join with `" * "`).
  - `fun encode(pgn: Int, values: Map<Int, Double>, length: Int = 8): ByteArray`: fills 0xFF, writes each SPN's raw value `round((v - offset) / scale)` clamped to the valid range.
  - `object Units { fun show(v: Double?, unit: String, scale: Double, us: Boolean): Pair<String, String> }` (value text, unit text).

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun fromCanIdSplitsPdu1AndPdu2() {
    val eec1 = Frame.fromCanId(0, 0x0CF00400, ByteArray(8))
    assertEquals(61444, eec1.pgn); assertEquals(3, eec1.priority); assertEquals(0, eec1.sa); assertEquals(255, eec1.da)
    val rq = Frame.fromCanId(0, 0x18EA00F9, ByteArray(3))
    assertEquals(59904, rq.pgn); assertEquals(0, rq.da); assertEquals(249, rq.sa); assertTrue(rq.isPdu1)
}
@Test fun engineSpeedDecodes() {
    val d = byteArrayOf(0xF0.toByte(), 125, 140.toByte(), 0x80.toByte(), 0x25, 0, 0xFF.toByte(), 0xFF.toByte())
    val rpm = SpnTable.pgns.getValue(61444).spns.first { it.spn == 190 }
    assertEquals(1200.0, physical(rpm, d)!!, 0.01)
}
@Test fun rawStatusFlagsNotAvailableAndError() {
    assertEquals("n/a", rawStatus(0xFFFF, 16)); assertEquals("error", rawStatus(0xFE00, 16))
    assertEquals("n/a", rawStatus(0x3, 2)); assertEquals("error", rawStatus(0x2, 2)); assertNull(rawStatus(0x1F40, 16))
}
@Test fun dm1ParsesLampsAndCodes() {
    val dm1 = parseDm1(byteArrayOf(0x04, 0xFF.toByte(), 0x9A.toByte(), 0x0C, 0x02, 0x04, 0xFF.toByte(), 0xFF.toByte()))
    assertEquals(setOf("Amber"), dm1.lamps); assertEquals(listOf(Dtc(3226, 2, 4)), dm1.dtcs)
}
@Test fun encodeRoundTrips() {
    val d = encode(65262, mapOf(110 to 88.0, 175 to 101.5))
    val defs = SpnTable.pgns.getValue(65262).spns.associateBy { it.spn }
    assertEquals(88.0, physical(defs.getValue(110), d)!!, 0.5); assertEquals(101.5, physical(defs.getValue(175), d)!!, 0.05)
    assertEquals(0xFF.toByte(), d[1])
}
@Test fun usUnitsConvert() {
    assertEquals("190" to "°F", Units.show(88.0, "°C", 1.0, true))
    assertEquals("62.137" to "mph", Units.show(100.0, "km/h", 1.0 / 256, true))   // fmt_value: 3 decimals for scale 1/256
}
```

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "*DecodeTest*"`. Expected: FAIL (unresolved references).
- [ ] **Step 3: Implement.** Port `SA_NAMES`, `PGNS`, `extract`, `raw_status`, `fmt_value`, `parse_dm1`, `decode_name`, `decode_ascii`, `US_UNITS` and `show` from `j1939_debugger.py` lines 77–390, keeping every PGN and SPN it lists. Add these entries the simulator needs:
  - SPN 70 Parking Brake Switch in CCVS (65265): `SpnDef(70, "Parking Brake Switch", startBit = 2, nbits = 2, 1.0, 0.0, "")`
  - 61454 `AT1IG1` "Aftertreatment 1 Intake Gas 1": `sp(3216, "Aftertreatment 1 Intake NOx", 1, 2, 0.05, -200.0, "ppm")`
  - 61455 `AT1OG1` "Aftertreatment 1 Outlet Gas 1": `sp(3226, "Aftertreatment 1 Outlet NOx", 1, 2, 0.05, -200.0, "ppm")`
  - 64946 `AT1IMG` "Aftertreatment 1 Intermediate Gas": `sp(3251, "Aftertreatment 1 DPF Differential Pressure", 3, 2, 0.1, 0.0, "kPa")`
  - 64948 `AT1IG2` "Aftertreatment 1 Intake Gas 2": `sp(3242, "Aftertreatment 1 DPF Intake Temperature", 1, 2, 0.03125, -273.0, "°C")`
  - `SaNames`: 81 "NOx Sensor - Intake", 82 "NOx Sensor - Outlet" (overrides the generic name).
- [ ] **Step 4: Run** the same command. Expected: PASS, 6 tests.
- [ ] **Step 5: Commit.** `git commit -am "feat: J1939 frame model, SPN tables and decoding"` (add new files first).

---

### Task 3: Bus model

**Files:**
- Create: `app/src/main/java/com/j1939monitor/model/BusModel.kt`
- Test: `app/src/test/java/com/j1939monitor/model/BusModelTest.kt`

**Interfaces:**
- Consumes: Task 2 (`Frame`, `SpnTable`, `physical`, `rawStatus`, `parseDm1`, `parseName`, `decodeAscii`).
- Produces: `class BusModel(val baud: Int = 250_000)` with
  - `fun ingest(frames: List<Frame>)`
  - `val addrs: Map<Int, AddrStat>`; `class AddrStat(sa) { first; last; count; name: J1939Name?; fun rate(nowUs: Long): Double }`
  - `val streams: Map<Pair<Int, Int>, Stream>` keyed `(sa, pgn)`; `class Stream { data: ByteArray; changedAtUs: LongArray; count; last; destinations: Set<Int>; fun rate(nowUs: Long): Double }`
  - `val params: Map<Pair<Int, Int>, ParamStat>` keyed `(sa, spn)`; `class ParamStat(def: SpnDef, sa: Int) { cur: Double?; min: Double?; max: Double?; status: String?; tUs: Long }`
  - `val dm1: Map<Int, Dm1>`, `val texts: Map<Pair<Int, Int>, String>` (PGNs 65259, 65260, 65242; for 65242 skip byte 0)
  - `fun busLoadPct(nowUs: Long): Double` and `fun framesPerSec(nowUs: Long): Double` over the last 2 s, using the Python `frame_bits`: `67 + 8n` for n ≤ 8, else `(ceil(n / 7) + 1) * 131`
  - `fun best(spn: Int): ParamStat?` (most recent valid value from any SA)
  - `fun resetMinMax()`

`rate()` follows the Python `rate_of`: last 50 timestamps; returns 0 when `now - last > 3 * meanInterval + 2 s`.

- [ ] **Step 1: Write the failing tests.**

```kotlin
private fun eec1(tUs: Long, rpm: Double) = Frame(tUs, 61444, 3, 0, 255, encode(61444, mapOf(190 to rpm)))
@Test fun tracksCurrentMinMax() {
    val m = BusModel(); m.ingest(listOf(eec1(0, 700.0), eec1(20_000, 1500.0), eec1(40_000, 900.0)))
    val p = m.params.getValue(0 to 190); assertEquals(900.0, p.cur!!, 0.2); assertEquals(700.0, p.min!!, 0.2); assertEquals(1500.0, p.max!!, 0.2)
}
@Test fun notAvailableKeepsPreviousMinMax() {
    val m = BusModel(); m.ingest(listOf(eec1(0, 800.0), Frame(20_000, 61444, 3, 0, 255, ByteArray(8) { 0xFF.toByte() })))
    val p = m.params.getValue(0 to 190); assertNull(p.cur); assertEquals("n/a", p.status); assertEquals(800.0, p.max!!, 0.2)
}
@Test fun ingestsLongMessage() {
    val vin = "4DRBUC8N7LB123456*".toByteArray()
    val m = BusModel(); m.ingest(listOf(Frame(0, 65260, 6, 0, 255, vin)))
    assertEquals("4DRBUC8N7LB123456", m.texts.getValue(0 to 65260))
}
@Test fun rateDropsToZeroWhenSilent() {
    val m = BusModel(); m.ingest((0 until 50).map { eec1(it * 20_000L, 700.0) })
    assertEquals(50.0, m.streams.getValue(0 to 61444).rate(1_000_000), 2.0)
    assertEquals(0.0, m.streams.getValue(0 to 61444).rate(4_000_000), 0.0)
}
@Test fun marksChangedBytes() {
    val m = BusModel(); m.ingest(listOf(eec1(0, 700.0), eec1(20_000, 800.0)))
    val ch = m.streams.getValue(0 to 61444).changedAtUs
    assertEquals(20_000L, ch[3]); assertEquals(0L, ch[0])
}
@Test fun busLoadFromFrameBits() {
    val m = BusModel(250_000); m.ingest((0 until 500).map { eec1(it * 4_000L, 700.0) })   // 250 frames/s of 131 bits
    assertEquals(13.1, m.busLoadPct(2_000_000), 0.3)
}
```

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "*BusModelTest*"`. Expected: FAIL.
- [ ] **Step 3: Implement `BusModel`.** Not thread-safe by design; Task 6 confines it to one dispatcher.
- [ ] **Step 4: Run.** Expected: PASS, 6 tests.
- [ ] **Step 5: Commit.** `git commit -m "feat: bus model with rates, min/max and bus load"`

---

### Task 4: Simulated International CE school bus

**Files:**
- Create: `app/src/main/java/com/j1939monitor/sim/Route.kt`, `.../sim/BusProfiles.kt`, `.../sim/SimSource.kt`, `.../bus/FrameSource.kt`
- Test: `app/src/test/java/com/j1939monitor/sim/SimTest.kt`

**Interfaces:**
- Consumes: Task 2 (`Frame`, `encode`).
- Produces:
  - `interface FrameSource { val label: String; fun frames(): Flow<List<Frame>> }`
  - `data class RouteState(val speedKmh: Double, val rpm: Double, val loadPct: Double, val coolantC: Double, val oilTempC: Double, val oilKpa: Double, val boostKpa: Double, val intakeC: Double, val exhaustC: Double, val fuelRateLph: Double, val gear: Int, val brakePct: Double, val parked: Boolean, val batteryV: Double, val fuelPct: Double, val defPct: Double, val transOilC: Double)`; `object Route { const val LOOP_S = 600.0; fun at(tSec: Double): RouteState }`
  - `enum class BusProfile(val label: String) { IH_CE_B67("International CE · Cummins B6.7"), IH_CE_DT("International CE · MaxxForce DT") }`
  - `data class Broadcast(val periodMs: Int, val sa: Int, val pgn: Int, val priority: Int, val build: (RouteState, Double) -> ByteArray)`; `fun broadcasts(profile: BusProfile, faults: Boolean): List<Broadcast>`
  - `fun simulate(profile: BusProfile, faults: Boolean, fromUs: Long, toUs: Long): List<Frame>`: every broadcast due in `[fromUs, toUs)`, sorted by time. Pure and deterministic.
  - `class SimSource(profile: BusProfile, faults: Boolean) : FrameSource`: emits `simulate(...)` for each elapsed 50 ms window, timed from `System.nanoTime()`.

**Route (600 s loop, values chosen to be plausible for a 6.7 L school bus):**

| Phase | Time (s) | Behaviour |
|---|---|---|
| Cold start, idle | 0–60 | Parked, speed 0, rpm 900 falling to 700 by 60 s |
| Stop-and-go pickups | 60–360 | Ten 30 s cycles: 8 s accelerate to 40 km/h, 8 s cruise, 6 s brake to 0, 8 s door stop (parked false, brake 30 %) |
| Highway | 360–540 | Ramp to 90 km/h over 20 s, hold; rpm about 1,900 in top gear |
| Return and idle | 540–600 | Slow to 0 by 570 s, idle 700 rpm, parked at 580 s |

Warm-up: coolant rises from 10 °C at 0 s to 85 °C at 300 s, then wanders 85–92 °C. Oil temperature lags coolant by 5 °C and peaks near 100 °C on the highway. Oil pressure about 140 kPa at idle up to 380 kPa at 2,000 rpm. Boost 0 at idle up to about 180 kPa under load. Battery 14.1 V running. Fuel and DEF fall 0.5 % per loop. Allison gears 1 to 6 by speed.

**Profiles:** both have Engine (0), Transmission (3), ABS (11), Instrument Cluster (23), Body Controller (33). B6.7 adds NOx sensors (81, 82) and DEF/SCR PGNs. MaxxForce DT has the DPF PGNs but no DEF and no NOx sensors. Broadcasts and periods:

| SA | PGNs (period ms) |
|---|---|
| 0 | EEC1 61444 (20), EEC2 61443 (50), ET1 65262 (1000), EFL/P1 65263 (500), IC1 65270 (500), LFE 65266 (100), CCVS 65265 (100), VEP1 65271 (1000), HOURS 65253 (1000), DM1 65226 (1000), AT1IMG 64946 (500), AT1IG2 64948 (500); B6.7 only: AT1T1I 65110 (1000). Every 5000: VI 65260, CI 65259, SOFT 65242, AC 60928 |
| 3 | ETC1 61442 (10), ETC2 61445 (100), TRF1 65272 (1000), DM1 (1000), CI and AC (5000) |
| 11 | EBC1 61441 (100), EBC2 65215 (100), DM1 (1000), CI and AC (5000) |
| 23 | DD 65276 (1000), AMB 65269 (1000), DM1 (1000), AC (5000) |
| 33 | PropB 65313 (100, payload from the Python demo), DM1 (1000), AC (5000) |
| 81 / 82 (B6.7) | AT1IG1 61454 / AT1OG1 61455 (50): intake NOx 150–900 ppm with load, outlet 5–40 ppm once coolant > 70 °C, else equal to intake |

Text payloads (made up, mark as simulated in code comments): VIN `4DRBUC8N7LB123456*`; engine CI `CMMNS*B6.7*73581234*SIM*` (B6.7) or `NAV*MAXXFORCE DT*470HM2U1234567*SIM*` (DT); transmission CI `ALLSN*3000PTS*6510987654*SIM*`; ABS CI `BNDX*EC-80*SIM0001*SIM*`; SOFT `1` + `SIM-ECM-1.0*`.

**Faults scenario (`faults = true`):** engine DM1 reports `Dtc(3226, 2, 4)` with Amber lamp (B6.7) or `Dtc(3251, 0, 2)` (DT); the Body Controller (33) sends nothing between 200 s and 230 s of each loop. With `faults = false` every DM1 is lamps off, no codes: `00 FF 00 00 00 00 FF FF`.

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun routeStartsParkedAtIdle() { val s = Route.at(0.0); assertEquals(0.0, s.speedKmh, 0.0); assertTrue(s.parked); assertTrue(s.rpm in 850.0..950.0) }
@Test fun routeIsOnHighwayAt450() { val s = Route.at(450.0); assertEquals(90.0, s.speedKmh, 3.0); assertTrue(s.rpm in 1700.0..2100.0) }
@Test fun routeLoops() { assertEquals(Route.at(123.0).speedKmh, Route.at(723.0).speedKmh, 1e-9) }
@Test fun coolantWarmsUp() { assertTrue(Route.at(0.0).coolantC < 20); assertTrue(Route.at(300.0).coolantC in 84.0..93.0) }
@Test fun eec1Every20ms() {
    val f = simulate(BusProfile.IH_CE_B67, false, 0, 1_000_000).filter { it.pgn == 61444 }
    assertEquals(50, f.size); assertTrue(f.all { it.sa == 0 && it.data.size == 8 })
}
@Test fun dtHasNoNoxSensors() {
    val sas = simulate(BusProfile.IH_CE_DT, false, 0, 6_000_000).map { it.sa }.toSet()
    assertEquals(setOf(0, 3, 11, 23, 33), sas)
}
@Test fun faultScenarioSilencesBodyController() {
    val f = simulate(BusProfile.IH_CE_B67, true, 205_000_000, 225_000_000)
    assertTrue(f.none { it.sa == 33 }); assertTrue(f.any { it.sa == 0 && it.pgn == 65226 && parseDm1(it.data).dtcs.isNotEmpty() })
}
@Test fun simulatedSpeedDecodes() {
    val ccvs = simulate(BusProfile.IH_CE_B67, false, 450_000_000, 450_200_000).first { it.pgn == 65265 }
    assertEquals(90.0, physical(SpnTable.pgns.getValue(65265).spns.first { it.spn == 84 }, ccvs.data)!!, 3.0)
}
```

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "*SimTest*"`. Expected: FAIL.
- [ ] **Step 3: Implement** `Route.at` as piecewise-linear segments over `tSec % LOOP_S`, payloads via `encode(pgn, mapOf(spn to value))`, DM1 and AC bytes as in the Python `DemoSource`. Each broadcast's first send is at `periodMs * index-in-list / count` microseconds offset so they don't all land on the same instant.
- [ ] **Step 4: Run.** Expected: PASS, 8 tests.
- [ ] **Step 5: Commit.** `git commit -m "feat: simulated International CE school bus"`

---

### Task 5: Live snapshot (model to UI state)

**Files:**
- Create: `app/src/main/java/com/j1939monitor/model/LiveSnapshot.kt`
- Test: `app/src/test/java/com/j1939monitor/model/LiveSnapshotTest.kt`

**Interfaces:**
- Consumes: Task 3 (`BusModel`), Task 2 (`Units`, `SaNames`, `SpnTable`).
- Produces:
  - `data class SpnRow(val spn: Int, val name: String, val value: String, val min: String, val max: String, val unit: String, val available: Boolean)`
  - `data class PgnRow(val pgn: Int, val acronym: String, val name: String, val hz: Double, val bytes: List<Int>, val changed: List<Boolean>, val alsoFrom: List<Int>, val spns: List<SpnRow>)`
  - `data class ModuleRow(val sa: Int, val name: String, val msgPerSec: Double, val pgns: List<PgnRow>)`
  - `data class LiveSnapshot(val sourceLabel: String, val vin: String?, val make: String?, val rpm: String?, val speed: String?, val coolant: String?, val dtcCount: Int, val lamps: Set<String>, val fps: Double, val busLoadPct: Double, val modules: List<ModuleRow>)`
  - `fun BusModel.snapshot(nowUs: Long, sourceLabel: String, us: Boolean, showNa: Boolean): LiveSnapshot`
  - `fun makeFromVin(vin: String): String?`: WMI `4DR` → "IC Bus (International)", `1HT`/`3HS`/`3HA` → "International", `1XK`/`2NK` → "Kenworth", `1XP` → "Peterbilt", `1FU`/`3AK` → "Freightliner", `4V4` → "Volvo", `1M1`/`1M2` → "Mack", `5KJ` → "Western Star", `4UZ` → "Freightliner Custom Chassis"; else null.

Rules: modules sorted by SA; PGNs by PGN number; a byte is "changed" if it changed in the last 1 s; `alsoFrom` lists other SAs sending the same PGN; SPN rows with status "n/a"/"error" are dropped unless `showNa`, then shown with `available = false` and the status as `value`.

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun headerValuesFromSimulatedBus() {
    val m = BusModel(); m.ingest(simulate(BusProfile.IH_CE_B67, false, 440_000_000, 450_000_000))
    val s = m.snapshot(450_000_000, "Simulated", us = false, showNa = false)
    assertEquals("4DRBUC8N7LB123456", s.vin); assertEquals("IC Bus (International)", s.make)
    assertEquals(listOf(0, 3, 11, 23, 33, 81, 82), s.modules.map { it.sa }); assertEquals(0, s.dtcCount)
}
@Test fun usUnitsConvertMinMaxToo() {
    val m = BusModel(); m.ingest(simulate(BusProfile.IH_CE_B67, false, 440_000_000, 450_000_000))
    val row = m.snapshot(450_000_000, "", us = true, showNa = false).modules.first { it.sa == 0 }
        .pgns.first { it.pgn == 65262 }.spns.first { it.spn == 110 }
    assertEquals("°F", row.unit); assertTrue(row.min.replace(",", "").toDouble() > 150)
}
@Test fun naHiddenUnlessAsked() {
    val m = BusModel(); m.ingest(simulate(BusProfile.IH_CE_B67, false, 0, 2_000_000))
    val hidden = m.snapshot(2_000_000, "", false, showNa = false).modules.first { it.sa == 0 }.pgns.first { it.pgn == 65262 }.spns
    val shown = m.snapshot(2_000_000, "", false, showNa = true).modules.first { it.sa == 0 }.pgns.first { it.pgn == 65262 }.spns
    assertTrue(hidden.all { it.available }); assertTrue(shown.size > hidden.size)
}
@Test fun faultsCountedInHeader() {
    val m = BusModel(); m.ingest(simulate(BusProfile.IH_CE_B67, true, 0, 3_000_000))
    val s = m.snapshot(3_000_000, "", false, false); assertEquals(1, s.dtcCount); assertEquals(setOf("Amber"), s.lamps)
}
```

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "*LiveSnapshotTest*"`. Expected: FAIL.
- [ ] **Step 3: Implement** `snapshot` and `makeFromVin`. Header values use `best(190)`, `best(84)`, `best(110)` through `Units.show`.
- [ ] **Step 4: Run** all unit tests: `.\gradlew.bat :app:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat: live snapshot for the UI"`

---

### Task 6: Settings store, ViewModel, navigation and the Live pane

**Files:**
- Create: `app/src/main/java/com/j1939monitor/settings/AppSettings.kt`, `.../ui/BusViewModel.kt`, `.../ui/App.kt`, `.../ui/live/LiveScreen.kt`, `.../ui/live/LiveHeader.kt`, `.../ui/settings/SettingsScreen.kt`, `.../ui/Placeholder.kt`
- Modify: `MainActivity.kt` (`setContent { J1939Theme { App() } }`)

**Interfaces:**
- Consumes: Tasks 3–5.
- Produces:
  - `data class Settings(val source: DataSource = DataSource.SIMULATED, val profile: BusProfile = BusProfile.IH_CE_B67, val faultScenario: Boolean = false, val usUnits: Boolean = false, val keepScreenOn: Boolean = true, val showNa: Boolean = false, val highlightChanged: Boolean = true)`; `enum class DataSource { SIMULATED, ADAPTER }`
  - `class SettingsStore(context: Context) { val settings: Flow<Settings>; suspend fun update(transform: (Settings) -> Settings) }` backed by DataStore Preferences file `settings`.
  - `class BusViewModel(app: Application) : AndroidViewModel(app) { val live: StateFlow<LiveSnapshot?>; val settings: StateFlow<Settings>; fun updateSettings(transform: (Settings) -> Settings) }`. When `source`, `profile` or `faultScenario` changes it cancels the old source, starts a new `SimSource`, and replaces the `BusModel`. Ingest and snapshot both run on `Dispatchers.Default.limitedParallelism(1)`; snapshot every 250 ms. `ADAPTER` shows "Adapter support arrives in the next build" and no data.
  - `enum class SettingsGroup { CONNECTION, DISPLAY, LIVE, DASHBOARD, HEALTH, PLAYGROUND, LIBRARY, ABOUT }`; `@Composable fun SettingsScreen(start: SettingsGroup, vm: BusViewModel, onBack: () -> Unit)`.

**Screens:**
- `App()`: bottom bar with Live, Dash, Faults, Log, Health (icons: `Sensors`, `Speed`, `ReportProblem`, `ListAlt`, `MonitorHeart`). Top bar has a gear button (opens Settings at the current tab's group: Live → LIVE, Dash → DASHBOARD, Health → HEALTH, others → CONNECTION) and an overflow menu: Modules, Timeline, Baseline, Recordings, Playground. Every pane except Live shows `Placeholder("Arrives in plan N")` with N from the plan list above. Navigation is a simple state holder (`var screen by rememberSaveable`); no navigation library.
- `LiveScreen`: mockup board "Tree" plus the "Dash" header (artboards `Tree.dc.html`, `Dash.dc.html`). `LazyColumn` of module cards; tap expands to PGN rows; tap a PGN expands its SPN rows. Expanded keys kept in `rememberSaveable` sets. PGN row: acronym (accent, mono), name, Hz, then 8 hex bytes in mono, changed bytes amber when `highlightChanged`. SPN row: name, value + unit large, then "min … max" small. A search field at the top filters modules, PGNs and SPNs by name, number or acronym.
- `LiveHeader`: VIN and make, source label with a green dot, three key values (RPM, speed, coolant) and the DTC count, plus a red/amber fault banner when `dtcCount > 0` naming the lamps. It collapses to one line (make · rpm · speed · DTCs) once `listState.firstVisibleItemIndex > 0`.
- `SettingsScreen`: mockup board `Settings.dc.html`. Jump chips at the top (`LazyListState.animateScrollToItem` to the group header). Built now: Connection (Data source radio: Simulated vehicle / Adapter; Simulated vehicle picker with both profiles; Fault scenario switch), Display (US units switch, keep screen on switch), Live decoding (show n/a SPNs, highlight changed bytes). Dashboard, Health & logging, Playground safety, Library, About headers show one dim line: "Arrives in a later build". Keep-screen-on applies `FLAG_KEEP_SCREEN_ON` through `LocalView.current.keepScreenOn`.

- [ ] **Step 1: Implement `SettingsStore` and `BusViewModel`.**
- [ ] **Step 2: Implement `App`, `Placeholder`, `LiveHeader`, `LiveScreen`, `SettingsScreen`.**
- [ ] **Step 3: Build and run unit tests.** `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 4: Install and check on the phone.** `.\gradlew.bat :app:installDebug`, launch. Expected, checked by eye:
  - Live shows modules 0, 3, 11, 23, 33, 81, 82 within 6 s; the header reads "4DRBUC8N7LB123456 · IC Bus (International)"; RPM moves.
  - Expanding Engine #1 → EEC1 shows Engine Speed changing, with its EEC1 bytes flashing amber.
  - The gear button on Live opens Settings scrolled to Live decoding; switching US units turns coolant into °F, min/max included.
  - Turning on Fault scenario shows the amber fault banner with 1 DTC.
  - Switching profile to MaxxForce DT drops modules 81 and 82.
  - Rotate the phone and come back from the home screen: expanded rows stay expanded and the data keeps flowing.
- [ ] **Step 5: Take a phone screenshot for Daniel.** `adb exec-out screencap -p > docs/screens/plan1-live.png`.
- [ ] **Step 6: Commit.** `git add -A && git commit -m "feat: Live pane, settings and simulated bus on device"`
