# Health Pane and File Logging Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the Health tab (bus load, counters, indicator groups, address events, missed messages by module, adapter info) and logging of frames and events to shareable text files.

**Architecture:** A pure `HealthBook` inside `BusModel` watches every frame: load samples, per-stream gap learning, and address claims. A pure `LogWriter` writes CSV frames and text events with size rotation. The ViewModel publishes a `HealthState` snapshot every 250 ms and owns the writer on the bus dispatcher. The Compose screen only draws.

**Tech Stack:** Kotlin 2.2, Compose Material3, JUnit4, DataStore. Sharing uses `FileProvider`.

**Spec:** Claude Doc "J1939 Android bus monitor: design" (42abe3f3-d975-416d-a95e-3ccb0ee908e3), section Health, Settings › Health and logging, and Simulated vehicle bus (Faults scenario).

## Global Constraints

- Listen-only: nothing in this plan sends a frame.
- Dark theme, monospace for data, amber for warnings, red for fired errors, green for good, grey for not fired.
- "Each indicator is grey until it fires, then red with count and last time; live good states show green."
- Log format (builder's call, in the spec): CSV for frames, plain text for events.
- Settings persist: log frames (on), log events (on), missed-message threshold (3× the learned interval), max log size (50 MB).
- Adapter-only indicators (wiring, bus-off, adapter link, driver errors) show grey with "Needs the adapter" on the simulator; they are wired in plan 2.

## Review Focus

1. A quiet or stopped bus: load, frames/s and trend fall to zero without dividing by zero.
2. Slow PGNs (5 s component ID, address claim) must not count as missed during warm-up.
3. Switching profile or source resets health counters and closes the log file cleanly.
4. A write failure (disk full, folder gone) stops logging and shows the error; it never crashes the bus loop.
5. Rotation keeps the logs folder under the max size by deleting the oldest files.

---

### Task 1: HealthBook

**Files:** Create `model/HealthBook.kt`; modify `model/BusModel.kt` (call `health.onFrame(f)` in `ingestOne`). Test `model/HealthBookTest.kt`.

**Interfaces — Produces:**
- `class HealthBook(var gapFactor: Double = 3.0)` with `onFrame(f: Frame)`, `sample(nowUs: Long, loadPct: Double, fps: Double)` (called by the snapshot each second), `reset()`.
- `data class AddressEvent(val tUs: Long, val sa: Int, val kind: String /* "conflict" | "lost" */, val nameA: ByteArray?, val nameB: ByteArray?, val after: String)`.
- `data class ModuleGaps(val sa: Int, val gaps: Int, val worstJitterMs: Int)`.
- `fun BusModel.healthSnapshot(nowUs: Long): HealthState` with `loadNow, loadAvg, loadPeak, trend: List<Float>, fps, fpsPeak, total, nodes, missed, transportAborts, conflicts: List<AddressEvent>, lost: List<AddressEvent>, gaps: List<ModuleGaps>`.

Rules: a stream (sa, pgn) learns its interval as the median of its first 8 intervals; after that a gap is an interval above `gapFactor ×` learned. Jitter is |interval − learned|. A conflict is an address claim (60928) on an SA that already claimed with a different NAME. "Lost" is a claim from SA 254 (cannot claim). Transport abort is PGN 60416 with first byte 255.

- [ ] Step 1: failing tests `quietBusDecaysToZero`, `slowPgnNotMissedInWarmup` (5 s stream, 3 frames → 0 missed), `gapCounted` (100 ms stream, one 500 ms hole → 1 gap on that SA), `conflictRecorded` (two NAMEs on SA 33 → one conflict with both NAMEs), `cannotClaimIsLost`, `transportAbortCounted`, `resetClears`.
- [ ] Step 2: run → FAIL. Step 3: implement. Step 4: all tests PASS.
- [ ] Step 5: commit `feat: health book with load, gaps and address events`.

### Task 2: Simulated health events

**Files:** modify `sim/BusProfiles.kt`; test `sim/SimTest.kt`.

With Faults on, each route loop: at 300 s a second NAME claims SA 33 (conflict), at 302 s SA 33's original module answers with a claim from SA 254 (lost), and at 310 s one transport abort from SA 0. The existing 200–230 s silence of SA 33 already makes gaps.

- [ ] Step 1: failing test `faultScenarioRaisesHealthEvents` (simulate 0..320 s with faults into a BusModel → 1 conflict, 1 lost, ≥1 transport abort, gaps on SA 33). And `noFaultsNoEvents`.
- [ ] Steps 2–4: FAIL, implement, PASS. Step 5: commit `feat: simulated address conflict and transport abort`.

### Task 3: Log files

**Files:** create `logging/LogWriter.kt`; modify `settings/AppSettings.kt` (+ `logFrames=true, logEvents=true, gapFactor=3.0, maxLogMb=50`); test `logging/LogWriterTest.kt`.

**Interfaces — Produces:** `class LogWriter(dir: File, maxBytes: Long, clock: () -> Long = System::currentTimeMillis)` with `start(frames: Boolean, events: Boolean)`, `frame(f: Frame)`, `event(text: String)`, `stop()`, `val files: List<File>`, `val error: String?`. Frame line: `t_us,prio,pgn,sa,da,len,data_hex`, with that header line. Files `j1939_<yyyyMMdd_HHmmss>_frames.csv` / `_events.txt`. A file rolls over at 10 MB. After each roll the oldest files in `dir` are deleted until the total is under `maxBytes`. An IOException sets `error`, closes files and drops later writes.

- [ ] Step 1: failing tests `writesCsvHeaderAndRows`, `eventsGoToTextFile`, `rotationKeepsUnderMax`, `ioErrorStopsWithoutThrowing` (dir is a file), `settingsRoundTrip` in SettingsStoreTest.
- [ ] Steps 2–4. Step 5: commit `feat: frame and event log files with rotation`.

### Task 4: Health screen

**Files:** create `ui/health/HealthScreen.kt`, `ui/health/AddressSheet.kt`; modify `ui/BusViewModel.kt` (health flow, logging start/stop/elapsed, writer fed on the bus dispatcher, events for conflicts/lost/new DM1 codes/source changes, reset counters, share intent), `ui/App.kt` (Screen.HEALTH), `ui/settings/SettingsScreen.kt` (Health and logging group), `AndroidManifest.xml` + `res/xml/file_paths.xml` (FileProvider).

Layout top to bottom: logging row (switch, elapsed, Share); bus load card (now, avg, peak, 2-minute trend line); tiles (frames/s, peak, total, nodes, missed, transport aborts); indicator groups Bus, Wiring, Addressing, Adapter link, Lost data; missed messages by module; adapter info (source label, connected time); Reset counters. Address conflict / Address lost rows open a sheet: time, SA, both NAMEs raw hex and decoded, what happened after, Show in log (filter `sa=N pgn=60928`), Copy.

- [ ] Step 1: build; emulator: Faults on, wait past 300 s of route (or start the sim offset) → Addressing shows red counts; sheet opens; Share offers the files. Screenshots `docs/screens/plan5-health.png`, `plan5-address.png`.
- [ ] Step 2: commit `feat: Health pane, log files and sharing`.
