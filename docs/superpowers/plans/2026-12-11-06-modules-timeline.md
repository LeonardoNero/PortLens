# Module Inventory, Bus Map and Event Timeline Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the Modules screen (one card per address, plus a bus map of who talks to whom) and the Timeline screen (bus, module, fault and adapter events on one time axis).

**Architecture:** Pure Kotlin books inside `BusModel`: `LinkBook` records directed messages, `moduleSnapshot` builds the cards from data already kept (texts, health holders, rates), and `EventBook` diffs successive snapshots into events. The ViewModel publishes snapshots every 250 ms. The Compose screens only draw.

**Tech Stack:** Kotlin 2.2, Compose Material3 (Canvas for the map), JUnit4.

**Spec:** Claude Doc "J1939 Android bus monitor: design" (42abe3f3-d975-416d-a95e-3ccb0ee908e3), "Module inventory" and "Event timeline".

## Global Constraints

- Listen-only. Dark theme, monospace for data, amber warnings, red fired errors, green good, grey not fired or stale.
- A module is missing when it was seen this session and has been silent 3 s or more. (Baseline-based "missing" comes in step 7.)
- Two NAMEs on one address are flagged as a conflict (from `HealthBook`).
- Map: modules off a backbone line; a line between two modules appears the first time one sends the other a directed message (PDU1 with DA ≠ 255). Lines thicken with traffic and go dashed grey when not seen for 10 s; tap a line for its PGNs and counts. The pane says that broadcast listeners and modules behind gateways can't be seen.
- Timeline categories: Bus, Module, Faults, Adapter, Source. Filter chips per category. Newest first. At most 500 events kept.

## Review Focus

1. A module that goes silent and comes back gives one "went silent" and one "came back" event, not one per tick.
2. Requests from the app itself (SA 249) draw a line from "This app" so the user sees their own traffic, labelled as such.
3. Global requests (DA 255) are not links.
4. A profile switch starts a new map and timeline (the timeline keeps a "Source changed" first event).
5. Many modules (20+) still lay out without overlapping boxes.

---

### Task 1: Links and module cards

**Files:** create `model/LinkBook.kt`, `model/ModuleSnapshot.kt`; modify `model/BusModel.kt`, `model/HealthBook.kt` (expose `holderName(sa)`). Test `model/ModuleTest.kt`.

**Interfaces — Produces:**
- `data class Link(val from: Int, val to: Int, val count: Int, val ratePerSec: Double, val lastUs: Long, val pgns: List<Pair<Int, Int>> /* pgn to count */)`; `LinkBook.onFrame(f)`, `links(nowUs): List<Link>`.
- `data class ModuleCard(val sa: Int, val name: String, val present: Boolean, val lastSeen: Long, val componentId: String?, val softwareId: String?, val nameRaw: ByteArray?, val nameText: String?, val conflict: Boolean, val msgPerSec: Double)`; `fun BusModel.moduleSnapshot(nowUs: Long): List<ModuleCard>`.

- [ ] Step 1: failing tests `directedMessageMakesLink` (PDU1 59904 from 23 to 0 → one link 23→0 with pgn 59904 count 1), `globalRequestNoLink` (DA 255), `broadcastNoLink` (PDU2), `linkGoesStale` (`links(now)` keeps it, `stale` when now − last > 10 s), `moduleCardsFromSim` (B6.7 10 s: SA 0 card has component ID "CMMNS*B6.7…", software ID, decoded NAME), `silentModuleMissing` (SA 33 silent 3 s → present=false), `conflictFlagged`.
- [ ] Steps 2–4: FAIL, implement, PASS. Step 5: commit `feat: module cards and directed-message links`.

### Task 2: Directed traffic in the simulator

**Files:** modify `sim/BusProfiles.kt`; test `sim/SimTest.kt`.

Add: instrument cluster (23) requests VIN (65260) from the engine (0) every 30 s, and the engine answers 30 ms later; transmission (3) sends TSC1 (PGN 0, priority 3) to the engine every 10 ms for 0.5 s every 20 s (shift torque reduction), engine speed limit at current rpm.

- [ ] Step 1: failing test `simHasDirectedLinks` (60 s → links 23→0 and 3→0). Existing tests stay green.
- [ ] Steps 2–4. Step 5: commit `feat: simulated requests and TSC1 for the bus map`.

### Task 3: Event book

**Files:** create `model/EventBook.kt`; test `model/EventBookTest.kt`.

**Interfaces — Produces:** `enum class EventKind(val label: String) { BUS("Bus"), MODULE("Module"), FAULTS("Faults"), ADAPTER("Adapter"), SOURCE("Source") }`; `data class BusEvent(val tUs: Long, val kind: EventKind, val text: String, val sa: Int?)`; `class EventBook(cap = 500)` with `source(tUs, label)`, `update(nowUs, modules: List<ModuleCard>, faults: FaultState, health: HealthState)`, `events: List<BusEvent>` newest first.

Diff rules: module present→missing "went silent", missing→present "came back", first seen "joined"; a new conflict or lost (by total count); fault code added "new code SPN x FMI y", removed "code cleared"; lamp set change "lamps: …"; bus load crossing 70 % up "bus load high", down "back to normal".

- [ ] Step 1: failing tests `silentThenBackIsTwoEvents`, `newCodeAndCleared`, `lampChange`, `capped`, `sourceFirst`.
- [ ] Steps 2–4. Step 5: commit `feat: event book`.

### Task 4: Modules and Timeline screens

**Files:** create `ui/modules/ModulesScreen.kt`, `ui/modules/BusMap.kt`, `ui/timeline/TimelineScreen.kt`; modify `ui/BusViewModel.kt`, `ui/App.kt`.

Modules: cards (SA, name, present/missing chip, component ID, software ID, NAME raw + decoded, conflict flag, msg/s), then the bus map (backbone, boxes alternating above and below, wrapping to more rows past 8 modules; links as curves, stroke 1–5 dp by rate, dashed grey when stale; "This app" box for SA 249; tap near a line's middle → sheet with PGNs and counts), the gateway note, and a tappable list of links under the map. Timeline: chips per kind, list newest first (time, coloured dot, text), tapping a module event opens the Log filtered to that SA.

- [ ] Step 1: build; emulator: Modules shows cards and the map with 23→0 and 3→0; Timeline shows "Source", "joined", and with Faults on "went silent"/"came back" for SA 33. Screenshots `docs/screens/plan6-modules.png`, `plan6-map.png`, `plan6-timeline.png`.
- [ ] Step 2: commit `feat: Modules with bus map, and Timeline`.
