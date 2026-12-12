# Architecture

## Stack

| Item | Version or setting |
|---|---|
| Kotlin | 2.2.10 |
| Android Gradle Plugin | 9.5.3 |
| Gradle | 9.6.0 |
| Jetpack Compose | BOM 2025.05.01, Material3 |
| Settings storage | DataStore |
| Concurrency | coroutines |
| SDK levels | compileSdk and targetSdk 35, minSdk 26 |
| Application id | `com.j1939monitor` (single module, `:app`) |
| Native code | NDK 27.2.12479018, CMake 3.22.1, `-DANDROID_STL=none` |
| Page alignment | the bridge links with `-Wl,-z,max-page-size=16384` (16 KB pages) |

## Data flow

```
FrameSource ──frames()──▶ BusViewModel pipeline (busDispatcher) ──▶ BusModel + books ──▶ StateFlows ──▶ Compose screens
  SimSource                 │                                       FaultBook, HealthBook, LinkBook,
  AdapterSource             ├─ Emulator.tick → FrameSource.send     EventBook (Timeline), LogBuffer,
  ReplaySource              ├─ CaptureBook / SwitchLearner          CaptureBook
                            └─ LogWriter (files)
```

- **`bus/`** holds the shared types. `Frame(tUs, pgn, priority, sa, da, data)` is one message. `FrameSource` has three methods: `frames(): Flow<List<Frame>>`, `request(pgn, da)` and `send(f)`. `TOOL_SA = 249` is the address the app sends diagnostic requests from.
- **`sim/`** is the simulated vehicle. It has two hand-built profiles: an International CE bus with a Cummins B6.7 (the default) and a MaxxForce DT. It runs a looping route, has a fault-scenario switch, and answers requests.
  - The vehicle is parked for the first 60 s after the app starts, then it drives. Keep this in mind when you test transmit on the emulator: the interlocks block sends once it moves.
  - `pull(sa)` takes one simulated module off the bus so the phone can emulate it.
- **`adapter/`** talks to the NEXIQ hardware.
  - `AdapterSource` drives the RP1210 driver through the JNI bridge. All native calls run on one dedicated thread, named `nexiq`.
  - Connecting tries Auto baud, then 250 kbit/s, then 500. It sets all filters to pass and does no address claim to read.
  - It polls hardware status every second and reconnects after 20 read failures.
  - `send()` queues frames. An address claim (60928) becomes RP1210 command 19 (Protect J1939 Address), and `release(sa)` becomes command 31. What goes out is echoed locally, because the driver's echo is off.
  - `Rp1210Codec` holds the message layouts. Receive: timestamp 4 bytes big-endian µs, PGN 3 bytes little-endian, priority, SA, DA, data. Send: PGN 3 bytes little-endian (low byte 0 for PDU1), priority, SA, DA, data.
- **`cpp/nexiq_bridge.c`** is plain C JNI. It `dlopen`s `libnuln2r32.so` and wraps these calls: `Ioctl 0x102` (data path), `Ioctl 0x103` (select device by MAC), `ClientConnect`, `SendCommand`, a batched non-blocking `ReadMessage`, `SendMessage`, hardware status, versions and error text.
- **`decode/`** turns raw data into readable values.
  - `SpnTable` lists PGN → SPN layouts (a J1939-71 subset). Some entries were added from memory and are unverified; see 04.
  - `Decode` extracts the values, `Units` converts metric and US units, `SaNames` gives source-address names, and `Fmi` gives failure-mode text.
- **`model/`** keeps the decoded state.
  - `BusModel` holds per-SA and per-PGN state: the latest value of each SPN, its min/max (the "seen" trail), and rates.
  - Five books sit alongside it:
    - `FaultBook`: DM1, DM2 and DM4.
    - `HealthBook`: bus load, missed periodic messages, transport-protocol aborts, adapter status.
    - `LinkBook`: directed PDU1 traffic, used for the bus map.
    - `EventBook`: the Timeline.
    - `LogBuffer`: the Log screen.
- **`recording/`** handles recordings: the CSV recording format, candump import, replay, `TpAssembler` (BAM and RTS/CTS), and `Baseline` compare.
- **`dash/`** builds the dashboard. It has the gauge catalog, generic normal ranges, and the double-double-tap that resets a gauge.
- **`playground/`** holds the transmit tools:
  - `TransmitGate` and `Safety` (blocklist groups): the safety gate in front of sends.
  - `CaptureBook`, which hides steady traffic.
  - `ToggleFinder` (auto-find a switch).
  - `Library`, a TSV file of labelled messages per make, with the make taken from the VIN WMI.
  - `ClearCodes` and `ResetField`.
- **`emulate/`** is module emulation:
  - `Emulator` claims an address, waits 250 ms, then sends. It backs off on any foreign claim and stops on the interlocks.
  - Sources: `RecordingEmu`, `ProfileEmu`, `SwitchPanel`.
  - `Switches` (catalog, readback), `Learner` (learn a switch from the truck) and `Cluster` (the ClusterView model).
- **`settings/AppSettings.kt`** is everything stored in DataStore. That includes the safety settings, the adapter MAC and name, and the switch confirmations per make (`confirmed_bindings`, saved as `"make|id"`).

## Threading (important)

- `BusModel`, every book, the `Emulator`, the `SwitchPanel`, the `SwitchLearner` and the `CaptureBook` are touched **only** on `busDispatcher = Dispatchers.Default.limitedParallelism(1)`, which lives in `ui/BusViewModel.kt`. None of them is thread-safe.
- The library is touched only on `libDispatcher`.
- Native adapter calls run only on the single `nexiq` executor.
- The pipeline restarts, through `collectLatest`, when the data source, profile, fault scenario, adapter or Bluetooth permission changes. `BusViewModel.quit()` cancels the pipeline, and the adapter flow's `finally` block disconnects.

## UI

- `ui/App.kt` holds the scaffold and the bottom bar (Live, Dashboard, Faults, Log, Health), plus the ⋮ menu with the other screens and "Quit and disconnect".
- Every screen has a settings button that opens the one grouped Settings screen at its own group.
- An amber banner reads "Phone is sending as SA x" whenever the phone is emulating.
- A lifecycle `ON_STOP` stops emulation and disarms Transmit, except during configuration changes.
- Back from a main tab means quit. It asks once if the adapter is connected, and twice if the phone is emulating.
- `ui/emulate/` contains:
  - `EmulateScreen` with the Module, Cluster and Switches tabs, and `ClusterB` (digital bars with flat ISO icons).
  - `PhoneCluster`: a full-screen view whose layout depends on orientation (`QuadGauge`). It has a "Stand in · SA 23" button.
  - `SwitchScreen`: rocker packs, Use / Learn & confirm modes, and a grey X on unconfirmed rockers.
  - `BindSheet`, `LearnPanel`, `IsoIcons`, and `SquircleDial` (the squircle math in `squirclePoint` and `squircleAt`).
- The palette lives in `ui/theme/` and is dark only.
