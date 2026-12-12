# Transmit safety

The app started as listen-only. Daniel then asked for sends: first to the simulator, then onto the real bus ("I had intended live module emulation to be the goal"). Every send path goes through a gate. Daniel accepted every guard listed here ("dont want to break anything"). **Do not loosen a default without his explicit ask.**

## The gate: `playground/TransmitGate.check`

It refuses a send in each of these cases, in order:
1. A replay is running.
2. Transmit is **not armed** for this session (`armRequired`).
3. The message is over 8 bytes, or an address or the priority is out of range.
4. The PGN is in a **blocked group**. By default every group is blocked: brakes (XBR, EBC1), steering (VDC2), TSC1, TC1, DM3/DM11, DM14 to DM16, and address claim.
5. **Speed is not zero.** The speed comes from CCVS, excluding the phone's own SAs, and unknown speed fails the check.
6. The **parking brake is not set**, or its state is unknown.
7. The **rate limit** is hit: one send per second.

## Arming

- Arming is per session, with the switch in the Playground.
- On the adapter, arming shows a "Transmit to the real vehicle?" confirmation.
- Leaving the app (`ON_STOP`), quitting, or changing the data source disarms Transmit and stops emulation.

## Settings › Playground safety

- The interlocks (speed zero, park brake, rate limit) and the blocked groups are checkboxes.
- **Loosening** a setting asks twice.
- Arm-per-session and hold-to-send look locked. A hidden **5 s press-and-hold** reveals their switches, and loosening them still asks twice. A red banner shows on the Playground while either is off.
- The settings persist across sessions.

## The send paths

| Path | From SA | Gate | Extra |
|---|---|---|---|
| Diagnostic requests (59904) on Faults and Modules, for DM2, freeze frames, component ID and so on | 249, unclaimed | none (Daniel chose this) | Logged; can be turned off in Settings (`allowRequests`) |
| Playground fire | the captured SA | full gate | 1 s hold-to-send; every send goes on the Timeline |
| Module emulation (Emulate › Module, Switches, phone cluster stand-in) | chosen SA (not 249) | arming at start; interlocks checked **every tick** with the live safety settings | Claims the address (60928) through the driver's Protect Address. **Any** foreign claim for that SA, or traffic from it during the 250 ms claim window, makes it stop and back off. It refuses an SA heard in the last 3 s. On a truck, unplug the real module first. Pull-from-sim exists only on the simulator. |
| Switch rockers | the panel's SA | emulation's gate | Guarded switches (Force regen) need a 1 s hold. Blocked switches (stop arm, crossing arm, entry door) are watch-only. Read faults obeys `allowRequests`. |
| Clear codes (Faults: per module, or all) | 249 | gate with **DM3/DM11 lifted** from the blocklist (only for these buttons) and no rate limit | 1 s hold. Sends DM11 then DM3 as requests, and reports the active codes still showing 3 s later. |
| Reset (Faults › Reset…) | 249 | same as clear codes | PGN 56832 with SPN 988 or 989 set to 01. It is a counter reset, not a reboot. **Unconfirmed.** |

## Adapter specifics

- `AdapterSource.send` returns false unless the link is CONNECTED.
- If the driver refuses a send or a claim, a "Transmit problem" note goes on the Timeline. If that SA is being emulated, emulation stops.
- An emulated SA is released (command 31) when emulation ends.
- **Open question:** does the NEXIQ driver accept Playground sends from an SA the phone hasn't claimed? Requests from 249 work. Emulation claims its address first.
