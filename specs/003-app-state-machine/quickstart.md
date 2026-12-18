# Quickstart: Phase 2 — HUD Modes, State Management and Navigation Guide

Build, set up and validate Phase 2. The Phase 1 quickstart
([002 quickstart](../002-gps-speedometer/quickstart.md)) still applies for build commands, deploys
(stop → push → restart), the release build and logs. Formats:
[contracts/hud-link-v1.1.md](contracts/hud-link-v1.1.md),
[contracts/nav-parsing.md](contracts/nav-parsing.md). Rules: [data-model.md](data-model.md).

> **Safety (FR-022)**: navigation is validated on the bench with simulated drives. Any on-road
> check has a separate person driving.
>
> **Privacy (FR-015)**: logs must never contain road or destination names, notification text or
> coordinates. V7 checks this.

## Setup (once)

1. Install the Phase 2 companion. The HUD version is now **0.3.0+3** (bump it for every release
   import).
2. In HUD Companion, grant:
   - location "all the time";
   - the HarmonyOS launch settings (Phase 1);
   - **Notification access**, through the button that opens the system page.

   The app shows each as allowed or missing.
3. Google Maps driving navigation on the bench uses the debug simulated drive:

```powershell
node tools/companion-adb.mjs mock-start route1 40 60
```

   Mock-location permission is granted once over adb. Route files stay in the git-ignored
   `probe-data/routes/`.

## Hardware check

| Check | Steps | Expected | If not |
|---|---|---|---|
| **H3** Layout readability (research R9) | Open the HUD in each view (Basic; Navigation with a simulated route; Arrived; Standby) | Speed, and in navigation the arrow plus distance, readable at a glance; the 20 px top and bottom lines legible; nothing overlaps | Adjust sizes (≥ 18 px rule) and record the change |

## Validation procedures

Turn test mode on. Copy logs with `node tools/companion-adb.mjs pull`, then run
`node tools/analyze-speed.mjs <log>`; it reports the new mode, nav and latency rows.

### V1 — Basic view on opening (SC-001, SC-006)

1. Companion waiting, no map app open. Open the HUD. **Expect** the Basic view within 2 s: speed
   (or `--` indoors), time, phone battery, direction `--` indoors. Repeat 10 times.
2. **Expect** the HUD time to match the phone clock, in the phone's 12/24-hour format, and to roll
   over within about 1 s of the minute. **Expect** the battery within 2 points of the phone.

### V2 — Navigation view on a simulated drive (SC-002, SC-009, SC-010)

1. HUD in the Basic view. Start Google Maps driving navigation and a simulated drive on a route with
   several turns.
2. **Expect** the Navigation view within 2 s of navigation starting:
   - speed on the left, arrow plus distance on the right at the same size;
   - distance left and ETA on the bottom line;
   - time, direction and battery on the top line.
3. Every ~10 s, compare the HUD with Maps' own screen (next distance, maneuver, distance left, ETA),
   for example from screenshots. **Expect** a match in ≥ 95% of samples, and each Maps change on the
   HUD within 2 s (log: `nav` `postMono` → `state` with the new values → `ack`).
4. **Expect** each maneuver shown with its icon, or the neutral marker if it isn't in the table yet.
   Never a wrong arrow.

### V3 — Navigation precedence (SC-003)

During V2, put another app in front for 10 minutes, then lock the phone for 10 minutes. **Expect** the
Navigation view to stay and keep updating, with no `mode` change in the log.

### V4 — Arrival and early stop (FR-006a)

1. Let the simulated drive reach the destination and leave Maps' arrival screen open. **Expect**
   "Arrived" with the arrive icon about 5 s after Maps' last update (Maps stops updating at the
   destination), then the Basic view, while Maps still shows its arrival screen; exiting Maps
   afterwards changes nothing on the HUD. Log: `nav` `end` with `frozen: true`.
2. Start a new route and stop navigation half-way. **Expect** the Basic view within 2 s and no
   "Arrived".

### V5 — Standby after the HUD is closed (SC-007, US3)

1. In the Basic view, close the HUD (✕ in the RayNeo AI app).
   - **Expect** the Phase 1 disconnection alert after about 5 s.
   - **Expect** the log `mode CRUISING→IDLE trigger hudAbsentGrace` at 120 s.
   - **Expect** no `fix` records after that.
2. Reopen the HUD. **Expect** the Basic view within 2 s, and speed within 2 s of the first valid fix.
3. Repeat with navigation running: close the HUD, wait for 120 s, reopen. **Expect** the Navigation
   view directly.

### V6 — No unwanted transitions (SC-004)

A 30-minute bench session (simulated drive where needed) with stops of at least 5 minutes, app
switches, and the phone locked for 10 minutes. **Expect** only the transitions the procedure causes.

### V7 — Privacy audit (SC-008)

Search every Phase 2 test log, and the HUD state messages captured in it:
- **coordinates** — numbers with five or more decimals;
- **Chinese place-text characters** — 路, 街, 道, 号 beyond the exit number;
- **English street words** — St, Ave, Rd;
- **the account email**;
- **the destination name**.

**Expect** no match outside allowed fields.

### V8 — Extend the maneuver table (R3)

Owner decision (2026-12-18): learn the missing maneuvers on real drives instead of building route
files. Keep test mode on during passenger drives; each unknown icon is saved as a picture (no text,
no location). After a drive:

```powershell
node tools/companion-adb.mjs pull
node tools/icons.mjs list
node tools/icons.mjs add <hash> <id>
```

Look at each picture (and, if you can, the maneuver on the phone at that time, matched by the
`icon known:false` time in the log) before labelling it; when unsure, leave it out, since the HUD
then shows the neutral marker rather than a wrong arrow. Rebuild and install the companion, and
confirm the arrow on the next drive. Still missing after Phase 2 bench drives: slight and sharp
turns, U-turns, keep left/right, left exits, other roundabout exits.

### V9 — Direction outdoors (SC-005)

Walking or as a passenger (separate driver), with known straight stretches. **Expect** the 8-point
direction to match the direction of travel in ≥ 90% of moving samples, to be kept while stopped, and
to show `--` without GPS.

## Recording results

Write each result in `report/validation-report.md` with criterion, value, sample count, run id,
verdict and test conditions, as in Phase 1.
