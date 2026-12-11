# Module Emulation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Put a stand-in module on the bus from the phone, either by replaying one source address from a recording, by generating it from a simulator profile, or as an on-screen instrument cluster or switch panel. All of it runs behind the Playground's safety model.

**Architecture:**
- A pure-Kotlin `Emulator` runs on `busDispatcher`:
  - It claims the address, then each tick asks an `EmuSource` for the frames that are due.
  - It checks every frame against the gate (blocked groups), and checks the interlocks every tick.
  - It hands the frames to `FrameSource.send`.
- Sources are recording replay, profile generation, and the switch panel.
- The cluster is a display module: it shows what the bus says and sends the cluster's own PGNs from the profile.
- The UI follows the mockups Daniel picked: Cluster B (digital bars and flat ISO icons) and switch pack A (rocker packs with the readback above each switch). Any dial uses the squircle scale that follows the outline.

**Tech Stack:** Kotlin, Compose (Canvas for dials), coroutines, JUnit4.

**Spec:** Claude Doc "J1939 Android bus monitor: design", section "Module emulation (planned as step 9)" (https://claude.ai/artifact/9EWPcWvZKSLhFKQzRDunkr). Mockups: https://claude.ai/artifact/GhYVZnwBn6hYpbxQbXM8bG, boards ClusterB, Dial, SwitchA, BindSheet, Telltales.

## Global Constraints

- Runs only from the Playground, armed for the session. Start takes the same 1 s hold as a send. A large Stop button stays on screen while it runs.
- Claims its address with a NAME (PGN 60928). If the real module is still on the bus, it backs off and stops instead of fighting. Health shows the contention.
- The blocked groups still apply to every frame. A blocked frame is dropped and counted, never sent.
- The interlocks (speed zero, parking brake, from CCVS; missing counts as failed) are checked continuously. A failure stops emulation at once.
- Every frame it sends is logged. The Live tab marks the emulated address as "from phone". Start, stop and the reason for stopping go on the Timeline.
- With the simulated bus as the source, the emulated module joins the simulated bus only. Replay as the source: no emulation.
- Diagnostic requests (59904) from a switch, such as "Read faults", stay harmless reads with no confirmation (Daniel).
- Moving parts (stop arm, crossing arm, entry door) are shown on the panel read-only and are never sent.
- The emulator's tool NAME: identity number 0x1F9 (an arbitrary choice), manufacturer code 0 (reserved/unknown), function 129 (off-board diagnostic tool), arbitrary-address-capable 0.

## Review Focus

1. The real module answers our claim with a lower (higher-priority) NAME, or keeps sending from the address during the 250 ms claim window. Emulation must back off and never send its first data frame.
2. An interlock fails mid-run (the sim route starts moving). Emulation stops within one tick (50 ms), and the Stop reason shows.
3. A recording of the module contains blocked PGNs (TSC1 from the transmission). They are dropped and counted, not sent.
4. Source change, replay start, disarm or leaving the app: emulation stops and doesn't come back on its own.
5. Readback mismatch: a switch is on, but the bus readback still says off after 1.5 s. The switch shows MISMATCH, not ON ✓.

---

### Task 1: Emulator core (claim, gate, stop)

**Files:**
- Create: `app/src/main/java/com/j1939monitor/emulate/Emulator.kt`
- Test: `app/src/test/java/com/j1939monitor/emulate/EmulatorTest.kt`

**Interfaces:**
- Produces:
  - `interface EmuSource { val sa: Int; val label: String; fun due(fromUs: Long, toUs: Long): List<Frame> }`. Frames carry our SA, and time is set by the caller.
  - `sealed class EmuState`:
    - `Idle`
    - `Claiming(sinceUs)`
    - `Running(sinceUs, sent: Long, dropped: Long)`
    - `Stopped(reason: String)`
  - `class Emulator(source: EmuSource, safety: Safety, name: ByteArray = TOOL_NAME)` with:
    - `start(nowUs): List<Frame>`, which returns the claim frame
    - `onBus(f: Frame)` for every received frame
    - `tick(nowUs, armed, replaying, ccvs): List<Frame>`, which returns frames to send
    - `stop(reason)`
    - `state`
  - `const val CLAIM_WAIT_US = 250_000`
  - `fun nameLess(a, b)`: J1939 priority, where the NAME read as a 64-bit little-endian unsigned number wins when lower.

- [ ] Step 1: Write the failing tests:
  - `claimsBeforeSending`: `start` returns one 60928 frame with our SA and NAME, and `tick` at +100 ms returns nothing.
  - `runsAfterClaimWindow`: `tick` at +260 ms is Running and returns the source's due frames.
  - `backsOffOnLowerName`: `onBus` gets a 60928 from our SA with a lower NAME during the claim, so the state is Stopped("Address N is held by another module").
  - `backsOffOnTrafficDuringClaim`: any non-claim frame from our SA that we did not send, so Stopped.
  - `higherNameYields`: the competitor has a higher NAME, so we send our claim again and keep claiming.
  - `stopsOnInterlock`: Running, then ccvs moving, so Stopped containing "moving", and no frames returned.
  - `stopsWhenDisarmedOrReplaying`.
  - `blockedFramesDropped`: the source emits TSC1 (pgn 0) and EEC1, so only EEC1 is returned and `dropped` is 1.
  - `conflictWhileRunningStops`: a lower-NAME claim arrives while Running, so Stopped.
- [ ] Step 2: Run `bash $W/g.sh :app:testDebugUnitTest`. Expected: compile failure (RED).
- [ ] Step 3: Implement. Reuse `TransmitGate`'s blocked/interlock rules through a shared `fun Safety.blockedFor(f: Frame): BlockGroup?` (PDU1 low byte masked, as in the gate) and a helper for interlocks that returns a reason or null. Skip the rate limit for emulation: it sends continuously by design.
- [ ] Step 4: Run the suite. Expected: PASS.
- [ ] Step 5: Commit "feat: emulator core with address claim and continuous gate".

### Task 2: Sources (recording, profile) and pulling a sim module

**Files:**
- Create: `emulate/Sources.kt`
- Modify: `sim/SimSource.kt` (pulled addresses), `sim/BusProfiles.kt` (expose `broadcastsFor(profile, sa)`)
- Test: `emulate/SourcesTest.kt`, `sim/SimTest.kt`

**Interfaces:**
- Produces:
  - `class RecordingEmu(rec: Recording, sa: Int): EmuSource`. Per PGN, it loops that SA's frames at their recorded intervals. Values are replayed in order. 60928 frames are left out (the claim is the emulator's job).
  - `class ProfileEmu(profile: BusProfile, sa: Int, faults: Boolean): EmuSource`. It uses that SA's broadcasts, without 60928.
  - `fun emulatableAddresses(rec: Recording): List<Pair<Int, Int>>` gives (sa, frame count).
  - `SimSource.pull(sa: Int?)`: frames from a pulled SA are no longer generated, which stands in for a missing module.
- [ ] Tests:
  - `recordingKeepsRates`: a module at 100 ms and 1 s gives 10 and 1 frames over 1 s.
  - `recordingLoops`: past the end, it starts again from the first value.
  - `recordingSkipsClaims`.
  - `profileMatchesSim`: ProfileEmu for SA 23 over 1 s gives the same PGNs as `simulate` filtered to SA 23, minus 60928.
  - `pulledModuleSilent`: SimSource with `pull(33)` has no SA 33 frames.
- [ ] RED, implement, GREEN, then commit "feat: emulation sources and pulled sim modules".
- Ruling at plan time: "follow the live bus where a signal depends on it" is deferred. Recorded values replay as they are, and a deferred minor is noted in the ledger.

### Task 3: Switch panel model and bindings

**Files:**
- Create: `emulate/Switches.kt`
- Test: `emulate/SwitchesTest.kt`

**Interfaces:**
- Produces:
  - `data class Bits(pgn: Int, startBit: Int, len: Int)`, where startBit is 0-based in the 8-byte payload, LSB first.
  - `data class SwitchDef(id, name, icon, tx: Bits?, onValue: Int, offValue: Int, readback: Pair<Int /*sa or -1 any*/, Bits>?, momentary: Boolean, guard: Boolean, blocked: Boolean, learnedFrom: LibEntry?)`
  - `object Catalog { val switches: List<SwitchDef> }` with exactly:
    - Regen inhibit: CM1 57344 bits 40..41 = 01. Readback DPFC1 64892 SPN 3703 from SA 0.
    - Force regen: CM1 57344 bits 42..43 = 01. Guard, momentary.
    - PTO enable: PTO 65264 SPN 980. Readback CCVS 65265 SPN 976.
    - Read faults: momentary, a request (59904 for 65226), no confirm.
    - Stop arm, crossing arm and entry door: blocked, readback only.
    - Library entries for the current make with a name become learned switches: send the stored data when on, and offValue = the captured "before" data if known, else none.
  - `class SwitchPanel(sa: Int, defs: List<SwitchDef>): EmuSource` with:
    - `set(id, on, nowUs)`
    - `readback(model: BusModel, nowUs): Map<id, Readback>`, where `Readback(text, state: ON_OK | OFF | MISMATCH | LOCKED | UNKNOWN)`
    - It sends on change and then every 1 s while on. Off sends once.
- Bit positions are from the Danfoss DP200 and Basler DGC-2020 manuals (SPN 3695 byte 6 bit 1, SPN 3696 byte 6 bit 3). The binding sheet marks them "unverified" until a readback confirms them.
- [ ] Tests:
  - `inhibitSetsBits`: byte index 5 == 0b01 in bits 0..1, and the rest are 0xFF (not-available filler).
  - `repeatsEverySecondWhileOn`.
  - `offSendsOnce`.
  - `mismatchAfterGrace`: on, no readback for 1.5 s, so MISMATCH.
  - `readbackOk`.
  - `blockedNeverSends`.
  - `requestSwitchSendsRequest`.
- [ ] RED, implement, GREEN, then commit "feat: switch panel model and bindings".

### Task 4: Cluster model (display module)

**Files:**
- Create: `emulate/Cluster.kt`
- Test: `emulate/ClusterTest.kt`

**Interfaces:**
- Produces:
  - `data class ClusterView(speed: Gauge, rpm: Gauge, tiles: List<Tile>, lamps: List<Lamp>, alerts: List<Alert>, odometer: String?, hours: String?)`
  - `Gauge(value?, min, max, lo?, hi?, red?, seen: ClosedRange?)`
  - `Tile(label, icon, text, fraction?, bind)`
  - `Lamp(icon, color, on)`
  - `Alert(icon, title, text, bind)`
  - `fun BusModel.cluster(nowUs, faults: FaultState, usUnits: Boolean): ClusterView`
- Content follows mockup ClusterB (same signals as the ClusterD data list):
  - Speed is SPN 84 and RPM is SPN 190.
  - Tiles:
    - Coolant SPN 110
    - Oil SPN 100
    - Air 1|2 SPN 117/118
    - Volts SPN 168
    - Fuel SPN 96
    - DEF SPN 1761
  - Lamps are turn L/R, stop, warn, WTS, park brake (SPN 70), brake and ABS, from DM1 lamps where they exist. Missing data shows the lamp off, never invented.
  - Alerts come from active DM1 codes plus the DPF soot level SPN 3719 at 80 % or more.
- [ ] Tests:
  - `readsGaugesFromBus`: sim 10 s gives speed and rpm.
  - `missingShowsDash`.
  - `dm1MakesAlert`.
  - `usUnits`: mph and °F.
- [ ] RED, implement, GREEN, then commit "feat: cluster model".

### Task 5: Wiring and the Emulate screen

**Files:**
- Modify: `ui/BusViewModel.kt`, `ui/App.kt` (Screen.EMULATE from the Playground), `ui/live/*` (from phone tag)
- Create: `ui/emulate/EmulateScreen.kt`

**Interfaces:**
- ViewModel: `emuState: StateFlow<EmuUi>`, `startEmulation(kind, sa, recFile?)`, `stopEmulation(reason)`, `setSwitch(id, on)`.
- The tick loop calls `emulator.onBus` for each frame and `emulator.tick` each batch, then sends the result via `frameSource.send`. A Timeline TRANSMIT note goes out on start and stop.
- `phoneSas: StateFlow<Set<Int>>` drives the Live "PHONE" tag.
- [ ] A ViewModel-free test (EmulatorTest) already covers the rules. Here, verify on the emulator:
  - Pick SA 23, pull it from the sim, then start (hold 1 s).
  - Live shows SA 23 frames tagged PHONE.
  - Leave SA 23 in the sim and start: it backs off and Health shows the conflict.
  - Let the route move: it stops with "moving".
- [ ] Commit "feat: Emulate screen and wiring".

### Task 6: Squircle dial and Cluster B screen

**Files:**
- Create: `ui/emulate/SquircleDial.kt`, `ui/emulate/ClusterScreen.kt`
- Test: `emulate/SquircleTest.kt` (geometry)

**Interfaces:**
- `fun squirclePoint(t: Double, r: Double, n: Double = 4.0): Pair<Double, Double>` on a 200×200 box, centre 100,100.
  - The angle runs from 225° down to −45° (270° sweep).
  - Radius factor k(θ) = 1 / (|cosθ|^n + |sinθ|^n)^(1/n).
- The ticks, numbers, green/amber/red bands and the seen trail all sit on the squircle at radii 81/70/75/58 as in mockup Dial.
- [ ] Tests:
  - `cornersPushOut`: the point at 45° is further from the centre than the point at 0° for the same r.
  - `endsAt225AndMinus45`.
- [ ] The cluster screen is the ClusterB layout (digital bars, flat ISO icons), read from the mockup file when this task starts. The squircle dial is built and tested here for any dial the screen shows, and it stays available to the Dashboard.
- [ ] Emulator screenshot, then commit "feat: cluster display".

### Task 7: Switch panel screen and binding sheet

**Files:**
- Create: `ui/emulate/SwitchScreen.kt`, `ui/emulate/BindSheet.kt`

**Layout:**
- Rocker packs grouped as in mockup SwitchA:
  - Engine and aftertreatment
  - Lighting
  - School bus body
- The readback line sits just above each switch (Daniel).
- LED colours:
  - green: readback OK
  - amber: pending or mismatch
  - grey: off
- Blocked switches are greyed with a "BLOCKED" tag. Guarded switches have a red ring.
- Long-press opens the BindSheet: the Transmit, Readback and Gates sections as in the mockup, with live gate values.
- Daniel picked rocker packs (SwitchA).
- [ ] Emulator check:
  - Regen inhibit sends CM1 every second while on (Live shows 57344 from PHONE).
  - With no ECM readback it shows MISMATCH after 1.5 s.
  - Stop arm can't be toggled.
- [ ] Commit "feat: switch panel".
