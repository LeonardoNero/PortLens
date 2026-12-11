# Recordings, Replay, candump Import and Baseline Compare Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Record the whole bus to a file, replay a recording through every pane (1×, 4×, paused, scrubber, Back to live), import candump logs, and diff the live bus or a replay against a saved baseline recording.

**Architecture:** Recordings are the same CSV the frame log writes (`t_us,prio,pgn,sa,da,len,data_hex`) plus `#` header and mark lines, so a frame log can be replayed too. `ReplaySource` is a `FrameSource`; the ViewModel's pipeline key gains a replay request (file + start time), so a seek restarts the pipeline with a fresh model from that point. candump import reassembles transport-protocol messages so imported traffic looks like what the RP1210 J1939 channel delivers. `Baseline` is a summary built from a recording (modules, streams with median interval, SPN medians stopped/moving) and diffed against the running `BusModel`.

**Tech Stack:** Kotlin 2.2, coroutines (`kotlinx-coroutines-test` for virtual time), Compose Material3, Storage Access Framework for import, FileProvider for share. JUnit4.

**Spec:** Claude Doc "J1939 Android bus monitor: design" (42abe3f3-d975-416d-a95e-3ccb0ee908e3): "Record and replay", "Baseline compare", "Simulated vehicle" (candump import).

## Global Constraints

- Recordings live in `filesDir/recordings`, never pruned automatically; deleting one asks first.
- File: first lines `# j1939-recording v1`, `# start_wall_ms <ms>`, `# source <label>`; then the CSV header; marks as `# mark <t_us> <text>`. Readers ignore other `#` lines.
- Replay: speeds 1× and 4×, pause; scrubber; a banner on every screen while replaying with Back to live. Transmit is disabled during replay (step 8 reads `replaying`).
- candump formats accepted: `(1530034568.459934) can0 18FEF100#0102030405060708` (candump -l) and `can0  18FEF100   [8]  01 02 03 04 05 06 07 08` (no timestamp → 0 µs steps are not allowed: assume 1 ms per line). Extended (29-bit) IDs only; others skipped and counted.
- Baseline diff groups: Missing modules, New modules, Missing PGNs, New PGNs, Rate changes (median interval differs by more than 25 % and 20 ms), Value shifts (median differs by more than 10 % of the baseline median and 5 × scale, in the same condition: stopped = speed < 1 km/h, moving otherwise). Counts at the top, details grouped below.

## Review Focus

1. A recording with TP messages (DM1 with several codes, component ID) replays with the same decoded texts and codes as live.
2. Seeking backwards does not feed frames with earlier timestamps into an existing model.
3. A candump file with an aborted or incomplete BAM doesn't emit a half message.
4. Replaying while the frame log is on writes the replayed frames, labelled as replay in the events file.
5. A baseline from a different truck spec does not crash; it just shows many differences.

---

### Task 1: Recording files

**Files:** create `recording/RecordingFile.kt`; test `recording/RecordingFileTest.kt`.

**Interfaces — Produces:** `data class Recording(val startWallMs: Long, val source: String, val frames: List<Frame>, val marks: List<Pair<Long, String>>)`; `object RecordingFile { fun read(file: File): Recording; fun header(startWallMs: Long, source: String): String }`; `class RecordingWriter(dir: File, source: String, clock: () -> Long)` with `start(): File`, `frames(List<Frame>)`, `mark(tUs, text)`, `stop()`, `val bytes: Long`, `val error: String?`.

- [ ] Step 1: failing tests `roundTrip` (frames incl. 17-byte data and marks), `readsFrameLog` (a LogWriter frames file with no `#` header → startWallMs from file name or 0), `skipsBadLines` (counted in nothing, no throw), `writerIoErrorSetsError`.
- [ ] Steps 2–4: FAIL, implement, PASS. Step 5: commit `feat: recording files`.

### Task 2: candump import

**Files:** create `recording/Candump.kt`, `recording/TpAssembler.kt`; test `recording/CandumpTest.kt`.

**Interfaces — Produces:** `class TpAssembler { fun onFrame(f: Frame): List<Frame> }` (single-frame passes through; TP.CM/TP.DT frames are also passed through, and a completed BAM or RTS/CTS message is emitted as one frame with the transported PGN at the last packet's time); `object Candump { fun parse(lines: Sequence<String>): Imported }`, `data class Imported(val frames: List<Frame>, val skipped: Int)`; frames rebased so the first is t = 0.

- [ ] Step 1: failing tests `parsesLogFormat`, `parsesPlainFormat`, `bamReassembled` (DM1 with 2 codes from BAM → one 65226 frame, 10 bytes), `rtsCtsReassembled`, `incompleteBamDropped` (abort and timeout >750 ms), `standardIdsSkipped`.
- [ ] Steps 2–4. Step 5: commit `feat: candump import with transport reassembly`.

### Task 3: Replay source

**Files:** create `recording/ReplaySource.kt`; test `recording/ReplayTest.kt`.

**Interfaces — Produces:** `class ReplayControl { val speed: MutableStateFlow<Int> /* 0 paused, 1, 4 */; val positionUs: StateFlow<Long> }`; `class ReplaySource(rec: Recording, startUs: Long, control: ReplayControl, tickMs: Long = 50) : FrameSource` — label "Replay · <source>"; emits frames with `tUs ≥ startUs` paced by speed; when the end is reached it stays paused at the end.

- [ ] Step 1: failing tests (runTest virtual time) `pacedAt1x` (1 s virtual → frames up to ~1 s), `fourTimesFaster`, `pausedEmitsNothing`, `startsAtSeekPoint`, `stopsAtEnd`.
- [ ] Steps 2–4. Step 5: commit `feat: replay source`.

### Task 4: Baseline

**Files:** create `recording/Baseline.kt`; test `recording/BaselineTest.kt`.

**Interfaces — Produces:** `class Baseline(val name: String, val modules: Set<Int>, val streams: Map<Pair<Int, Int>, Long /* median interval µs */>, val values: Map<Triple<Int, Int, Boolean> /* sa, spn, moving */, Double>)`; `fun Baseline.Companion.from(name: String, frames: List<Frame>): Baseline`; `data class BaselineDiff(val missingModules: List<Int>, val newModules: List<Int>, val missingPgns: List<Pair<Int, Int>>, val newPgns: List<Pair<Int, Int>>, val rateChanges: List<RateChange>, val valueShifts: List<ValueShift>)`; `fun BusModel.diff(b: Baseline, nowUs: Long): BaselineDiff` (the live side keeps its own medians in a `ValueBook` added to BusModel).

- [ ] Step 1: failing tests `sameBusNoDiff` (sim 60 s vs sim 60 s → all empty), `missingModuleAndPgn` (baseline with SA 33, live without), `rateChange` (stream at 100 ms vs 200 ms), `valueShiftSameCondition` (coolant 85 °C vs 105 °C while stopped), `otherSpecDoesNotCrash` (B6.7 baseline vs other profile).
- [ ] Steps 2–4. Step 5: commit `feat: baseline compare`.

### Task 5: Screens and wiring

**Files:** create `ui/recordings/RecordingsScreen.kt`, `ui/recordings/ReplayBanner.kt`, `ui/baseline/BaselineScreen.kt`; modify `ui/BusViewModel.kt` (`recording`, `replay`, `baseline` state; `startRecording/stopRecording/mark`, `importCandump(uri)`, `replay(file)`, `seek(us)`, `setSpeed`, `backToLive`, `setBaseline(file)`, `deleteRecording`), `ui/App.kt`, `settings/AppSettings.kt` (`baselineFile: String?`).

Recordings: Record/Stop with elapsed and size, Mark, Import candump (SAF `OpenDocument`), list newest first (name, date, length, frames) with Replay, Set as baseline, Share, Delete (confirm). Banner: "Replay · name", play/pause, 1×/4×, scrubber, Back to live. Baseline: chosen baseline name, counts row, grouped lists. The pipeline key is (source, profile, faults, replay) and a replay overrides the source; events file gets "Replay started/stopped".

- [ ] Step 1: build; emulator: record 30 s, mark, stop; replay at 4× with banner; seek; Back to live; set as baseline and see "0 differences" on the same profile, then many after switching profile. Screenshots `docs/screens/plan7-recordings.png`, `plan7-replay.png`, `plan7-baseline.png`.
- [ ] Step 2: commit `feat: Recordings, replay banner and Baseline screens`.
