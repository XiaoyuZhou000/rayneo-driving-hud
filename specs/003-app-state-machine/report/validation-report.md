# Phase 2 Validation Report — HUD Modes, State Management and Navigation Guide

**Status**: In progress (started 2026-12-18). V1 closed by owner decision after 6 openings (all met). V2 and H3 done on a simulated drive; arrival fix (T045) and per-item units (T046) added after V2; V4 step 1 rerun met. V1 clock check and V3, V5–V9 open.
**Spec**: [../spec.md](../spec.md) | **Procedures**: [../quickstart.md](../quickstart.md) |
**Record format**: [../data-model.md](../data-model.md) → ValidationResult

> Raw test logs stay in the git-ignored `probe-data/` (spec FR-021). Results here quote only
> numbers; no coordinates, place names, road or destination names, notification text or account
> details.

## Test conditions (bench, 2026-12-18)

| Item | Value |
|---|---|
| Phone | HUAWEI ALT-AL10, HarmonyOS 4.2.0 (Android 12, API 31), microG |
| Glasses | RayNeo iO (ARGF30), Strix OS 1.0.8.13 |
| Host | RayNeo AI app 1.1.2, developer mode, dev build over Wi-Fi (`rapp dev --network`) |
| SDK | `@rayneo/rapp-pack` 1.0.0 |
| Companion | `dev.googlemaphud.companion` 0.2.0-phase2, debug build, test mode on, notification access granted |
| HUD build | `p2-hud-0.3.0b` (manifest 0.3.0+3) |
| Travel mode | Stationary, indoors, phone on the desk and charging over USB |
| Phone settings | Location "all the time" and HarmonyOS launch settings set to manual, as in Phase 1 |

## Results

| Criterion / check | Run | Value | Samples | Verdict | Notes |
|---|---|---|---|---|---|
| HUD first frame (build 0.3.0) | dev log | `p2-hud-0.3.0` drew nothing: one `NativeMicroCommandSink:emit status=-4` at each start, no first frame, HUD blank, and the HUD never connected to the companion | 2 starts | fixed | Cause: the guide column, exit text and bound arrow `Custom` started at 0 × 0 outside navigation. Hidden parts now shrink to 2 px (`SpeedHudScene.ts`, `HIDDEN`). `p2-hud-0.3.0b`: first frame submitted, no error, link up |
| SC-001 Basic view on opening (V1 s1) | 20261218-003704 | Session started by the HUD hello with no phone step (`startedBy: hud`). Hello → first state 2–3 ms; hello → first drawn update (visible ack) 1.15–1.20 s. Owner confirmed the Basic view: time with TEST, direction `--`, phone icon and battery, speed `--` and `mph` | 1 opening (2 hellos timed) | met | Indoors, no satellites used in a fix (16 of 16 fixes rejected `noSatellites`), so speed stays `--` as expected |
| SC-001 Basic view on opening (V1 s1), repeats | 20261218-004323 | Cold start after the companion update: IDLE → CRUISING on `hudHello`, state 39 ms after the trigger. Then 5 close (✕) and reopen cycles, closed 2.2–14.7 s each: hello → first state 0–2 ms, hello → first drawn update 1.08–1.24 s, view `basic` every time | 6 openings in all (1 + 5) of the planned 10 | met | Owner stopped after 5 repeats (2026-12-18): enough. Reopens were inside the 120 s grace period, so they joined the running session; the cold start (IDLE → CRUISING) was seen twice |
| SC-006 phone battery (V1 s2) | 20261218-003704, -004323 | HUD sent 50% in every state, phone reported 50% (`dumpsys battery`) at both checks | 2 | met (battery) | Time-to-the-minute comparison not done yet (phone charging, level steady) |
| Log: mode change on opening | 20261218-003704 | The IDLE → CRUISING `mode` record was written before the session log opened, so it was missing from the log | — | fixed | Record now written after the session starts; unit test `startingAndEndingModeChangesAreBothInTheSessionLog`. Installed; run 20261218-004323 shows the record |
| SC-008 privacy scan (bench logs) | 20261218-003704, -004323 | No coordinates, emails or place text | 344 + 1014 records | met | `tools/analyze-speed.mjs` scan |
| H3 layout readability (navigation view) | 20261218-004323 | Owner: all readable during the simulated drive: speed left, arrow and distance right, distance left and ETA on the bottom line, nothing overlapping | 1 drive | met | Basic view confirmed in V1. Arrived and Standby views still to be looked at |
| SC-002 Navigation view on start (V2 s2) | 20261218-004323 | Maps navigation start → Navigation view state 2 ms (`navStart`, twice: start and the second leg after the owner's stop). Every mode change reached the HUD within 39 ms | 2 starts | met | Route with a stop: Maps ends the first leg and starts the second 0.1 s later; the HUD showed the arrived view for 0.1 s and went on |
| SC-009 / FR-010d nav updates ≤ 2 s (V2 s3) | 20261218-004323 | 204 of 204 Maps updates followed by a state within 2 s (about one Maps update per second); 0 parse failures | 204 | met | |
| SC-010 / FR-010a maneuver icons (V2 s4) | 20261218-004323 | All icons in the table: turn-right, turn-left, straight, destination-ahead, arrive-right. No wrong arrow (owner compared with Maps). 4 brief `unknown` posts with no icon (navigation starting, two short transient posts) showed the neutral marker | 204 | met | |
| HUD vs Maps comparison (V2 s3) | 20261218-004323 | Owner: arrow, next distance, distance left and ETA matched Maps except the items below | owner check | met | Owner looked through the drive; no screenshot count |
| Speed vs Maps (owner note) | 20261218-004323 | HUD 25 mph vs Maps 39 at 40 km/h simulated | — | not a defect | Units: Maps shows km/h on this phone; 40 km/h = 25 mph. Led to the per-item Units section (T046, FR-010b) |
| V4 s1 arrival at the destination | 20261218-004323 | Missed while Maps showed arrival: Maps' last update at 90 m left (arrive-right), car stopped 4 s later short of Maps' destination, notification frozen for 19 s until the owner exited; the HUD kept the frozen guide, then showed "Arrived" for 5.4 s after the exit | 1 | not met → fixed in code | Fix T045 (FR-006a): arrive or destination icon, ≤ 100 m left, 5 s without an update → Arrived. Rerun due (T047) |
| V4 s1 arrival, rerun with T045 (T047) | 20261218-012329 | Maps' last update at 90 m left (arrive-right, "now"), then frozen with its arrival screen open. HUD: `nav` `end` `frozen: true` 5.1 s after that update, "Arrived" with the arrive icon for 5.1 s, then the Basic view, while Maps still showed its arrival screen. Owner confirmed "arrived" | 1 | met | Route again with a stop: leg 1 ended by removal and leg 2 started 0.4 s later, as in V2. Companion 0.2.0-phase2 with T045/T046 |
| FR-010b per-item units | 20261218-012329 | Speed mph, next-turn and distance-left set to metric (`distance-unit` debug command, same settings as the app's Units section): HUD showed e.g. `25 mph`, `300 m`, `1.3 km`, `150 m` | 1 drive | met | Units recorded in run-start conditions |
