# Field status: what has been proven on a real truck

The test vehicle is an IC Bus school bus (International CE) with a Cummins engine, read through a USB-Link 2 over Bluetooth.

## Confirmed on the truck

- **Adapter connect and read:** connection was "effortless and it picked up the datastream immediately" (2026-12-11). The Auto baud path works.
- **Live transmit:** the **Regen inhibit** rocker works. It sends CM1, PGN 57344, with bits 40-41 = 01 (SPN 3695), from an emulated switch panel through the adapter. Daniel: "The inhibit switch worked great!"
- **Field feedback that led to changes:** Playground capture scrolled too fast on a real bus. That led to the module and PGN filters, the pause, and the toggle auto-find in 0.5.0.

## Built but not proven on the truck

| Feature | Why it's unproven |
|---|---|
| Force regen (CM1 bits 42-43), PTO enable (65264 bits 48-49) | Bit positions follow J1939-71 but haven't been tried |
| Readback bits: DPFC1 SPN 3703 at bit 18, PTO SPN 980 at bit 48, CCVS SPN 976 at bit 48 len 5 | Not found in public sources and placed by best guess. Readback may show a mismatch until it's corrected. |
| SpnTable additions: B 65274 (116-118), AT1S 64891 (3719), OEL 64972 (2876), SHUTDN 65252 (1081) | Added from memory of the J1939-71 layouts |
| Learn & confirm (switch learner) | Unit-tested only. The "It worked ✓" confirm was checked on the emulator. |
| Auto-find a switch (toggle 2 or 3 times) | Unit-tested only |
| Clear codes (DM11 + DM3) | Not yet run on hardware. Some modules ignore it. |
| Reset (PGN 56832) | A counter reset only. What each module does with it is up to its maker. |
| Phone cluster stand-in as SA 23 | Not run on a truck. It only runs while parked. |
| Quit and disconnect, double caution while emulating | Built in 0.4.1 but not seen on screen |
| Driver behaviour: unclaimed sends, error codes the USB-Link 2 actually raises | Unknown |

## Lamps and tiles that stay dark

These have no decoded source on the bus yet, so they never light. That's deliberate: values are never invented.
- Lamps: hest, dpfx, wif, hibeam and pto.
- The odometer shows "—" until SPN 917 or 245 is seen.
