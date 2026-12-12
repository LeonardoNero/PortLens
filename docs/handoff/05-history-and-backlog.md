# History and backlog

## How it was built (2026-12-11 to 12)

The work ran in this order: design, then mockups, then an approved design doc, then plans 01 to 09, each executed with test-first development and a whole-branch review. The plans and rulings are in `docs/superpowers/plans/`.

| Step | What was built |
|---|---|
| 01 | Foundation, simulator, Live screen |
| 03 | Dashboard: thermometer gauges, picker, normal-range bar, seen-range trail |
| 04 | Faults (DM1, DM2, DM4) and Log |
| 05 | Health and file logging |
| 06 | Modules with the bus map, and the Timeline |
| 07 | Recordings, replay, candump import, Baseline compare |
| 08 | Playground: capture, library by make, sends, safety settings |
| 02 | NEXIQ adapter. It was built after 08, once the hardware was there. |
| 09 | Module emulation: Module, Cluster B and Switches tabs. Rulings and deferred items are in `2026-12-11-09-rulings.md`. |

## Versions

| Version | Changes |
|---|---|
| 0.2.0 | Adapter, listen-only; emulation on the simulator only |
| 0.3.0 | Live transmit through the USB-Link 2 (Playground and emulation) |
| — (no version bump) | Native bridge aligned for 16 KB pages; transmit hardening (live safety settings, requests setting, SA 249 reserved, faster reads, native cleanups) |
| 0.4.0 | Learn & confirm switches, grey X on unconfirmed rockers, phone cluster (portrait quad gauge, landscape dense), stand in as SA 23 |
| 0.4.1 | Quit and disconnect, with confirmations |
| 0.5.0 | Capture filters and pause, auto-find a switch, clear codes per module or all, Reset… |
| 0.5.1 | Port lens app icon (adaptive, themed, PNG fallbacks) |

## Known issues and deferred items

- `RecordingEmu.due` scans every frame each tick. That's slow for long recordings.
- Adapter throughput is about 2,500 msg/s at most when batches aren't full: it uses a fixed 50 ms delay, skipped when a batch fills.
- Emulated values are replayed as recorded. They don't follow the live bus (for example, a recorded cluster doesn't react to a live speed change).
- No lighting switches are in the catalog yet. They need the body controller's (ESC) proprietary frames, learned on the truck.
- Stop arm, crossing arm and entry door have no readback binding.
- On the Faults screen, Clear and Reset sit on modules that show codes, but there is no per-module Reset for a module without codes.
- The SquircleDial composable exists but isn't shown on any screen. QuadGauge uses the same squircle math.
- The simulator doesn't clear its codes on DM11.

## Open questions for Daniel

- Should the **Home** button disconnect too? Today it stops emulation and disarms, but keeps the link up.
- Which bytes does his ESC (body controller) use for the 8-way lights, strobe, beacon and fast idle? Learn them on the truck.

## Ideas raised but not built

- Editable normal ranges per gauge, saved per VIN.
- Engine-specific normal ranges, with the engine identified from the J1939 component ID.

## License

The GitHub repo was created with a **GPL-3.0** LICENSE. That's fine while the repo stays private. It conflicts with distributing the app linked to the closed NEXIQ driver, so choose another license before sharing or publishing.
