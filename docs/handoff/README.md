# Handoff: PortLens

These docs let a maintainer, person or Claude, pick up the app cold. They describe the app as of **0.5.1 (2026-12-12)**.

| Doc | What it covers |
|---|---|
| [01-architecture.md](01-architecture.md) | Packages, data flow, threading, the screens |
| [02-build-and-install.md](02-build-and-install.md) | Toolchain, NEXIQ driver setup, building, installing over adb, testing on the emulator |
| [03-transmit-safety.md](03-transmit-safety.md) | Every path that sends onto the bus, and the gates in front of each |
| [04-field-status.md](04-field-status.md) | What has been confirmed on a real truck and what has not |
| [05-history-and-backlog.md](05-history-and-backlog.md) | Version history, known issues, deferred items, open ideas, the license question |
| [06-owner-preferences.md](06-owner-preferences.md) | How Daniel likes to work and what the app should look and feel like |

## The short version

- **Owner:** Daniel (GitHub `LeonardoNero`). He's a heavy-vehicle technician who tests on real school buses.
- **Hardware:** a NEXIQ USB-Link 2 over Bluetooth, paired as `USBL2-132651`, and an Android phone, serial `R5CW1297VBK` (arm64-v8a).
- **Data sources:** a simulated vehicle (always available), the NEXIQ adapter, and replay of a recording.
- **Main screens:** Live, Dashboard, Faults, Log, Health.
- **More screens (⋮ menu):** Modules (with the bus map), Timeline, Baseline, Recordings, Playground, Emulate.
- **Transmit** goes onto the real bus through the adapter. Every path is gated (see doc 03).

## Design references (claude.ai, Daniel's account)

- Design doc: https://claude.ai/artifact/9EWPcWvZKSLhFKQzRDunkr
- Mockups, including layouts, dashboard, health, playground, Cluster B, switch pack A and the squircle dial: https://claude.ai/artifact/GhYVZnwBn6hYpbxQbXM8bG
- Screenshots in the repo: `docs/screens/`
- App icon ("Port lens"): `docs/icon/`
