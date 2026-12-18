# Phase 1 Validation Report — GPS Speedometer

**Status**: Phase 1 validation closed for now (2026-12-17) by owner decision: bench checks, V3
(partial, accepted) and V4 (qualitative) done; V5 deferred until the full function is delivered.
**Spec**: [../spec.md](../spec.md) | **Procedures**: [../quickstart.md](../quickstart.md) |
**Record format**: [../data-model.md](../data-model.md) → ValidationResult

> Raw test logs stay in the git-ignored `probe-data/phase1/` (spec FR-024). Results here quote
> only numbers; no coordinates, place names or account details.

## Test conditions (bench, 2026-12-17)

| Item | Value |
|---|---|
| Phone | HUAWEI ALT-AL10, HarmonyOS 4.2.0 (Android 12, API 31), microG |
| Glasses | RayNeo iO (ARGF30), Strix OS 1.0.8.13 |
| Host | RayNeo AI app 1.1.2, developer mode, dev build over Wi-Fi (`rapp dev --network`) |
| SDK | `@rayneo/rapp-pack` 1.0.0 |
| Companion | `dev.googlemaphud.companion` 0.1.0-phase1, debug build, test mode on |
| HUD builds | `p1-hud-0.1.0-b1` … `-b7` (b7: no controls) |
| Travel mode | Stationary, indoors, phone on the desk and charging over USB |
| Phone settings | Location "all the time" granted and HarmonyOS launch settings for the companion set to manual (auto-launch, launch by other apps, background activity on), both shortly before 19:24 (run 20261217-192410 onwards) |

## Results

| Criterion / check | Run | Value | Samples | Verdict | Notes |
|---|---|---|---|---|---|
| H1 glasses input | b5–b6 | Only SDK `Button.onClick` received Confirm; single taps unreliable; double tap reserved by the RayNeo assistant | — | resolved by decision | Owner decision: no HUD controls for now; unit in the phone app, end from the phone (spec Clarifications) |
| SC-009 start by opening the HUD | 20261217-184432 | Session started from the HUD `hello` with no phone step | 1 | met (bench) | Re-check in V1 with a stopwatch |
| US1 s6 default unit | b2–b7 | HUD shows `mph` on a fresh install | — | met | |
| US1 s8 indoors, no satellites | 20261217-192410 | 20 of 20 fixes rejected `noSatellites` (0 used in fix); HUD showed `--`, never `0` | 20 | met | Matches the Phase 0 QUICKGPS finding (C07) |
| Link delivery (bench) | 20261217-192410 | 192 states, 192 acks, longest gap between states 1.03 s, ack round trip 5–18 ms | 192 | — | Supports SC-002; the delay criterion needs moving fixes (V4) |
| V1 s3 / US1 s7 unit from the phone app | 20261217-193519, -193539 | km/h reached the HUD 0.5 s after the change (acked visible, round trip 4 ms); a new session kept km/h; owner confirmed `km/h` on the HUD | 2 | met | Changed through the app's unit path (adb `unit`, same service action as the app) |
| SC-010 phone battery marker | 20261217-193539 | HUD sent 60%, phone reported 60% (`dumpsys battery`); owner confirmed the phone icon with 60% | 1 | met (start) | Second comparison after 30 min still due |
| V1 s5 SIM marker, simulated drive | 20261217-193539 | Mock fixes (route 1, 40 km/h) all accepted; HUD showed `40 km/h` and `SIM TEST` (owner confirmed); fix-to-send about 10 ms; SIM cleared when the drive stopped | 54 | met | Mock-location permission granted over adb for the debug build only |
| SC-003 "--" after the last fix | 20261217-193539, then fixed build | 3213 ms on the first try (expiry checked only every 250 ms); after scheduling a check at the moment the newest fix turns 3 s old: 3003 ms | 2 | met (after fix) | Re-check outdoors in V2 step 2 |
| V2 s3 companion force-stopped (US2 s4, US3 s4, Edge Cases) | 20261217-194016 → -194454 | HUD showing 40 km/h (simulated) went to `--` at once when the companion was force-stopped, then "Open the phone app" after about 5 s; after a restart 13 s later it reconnected by itself and its hello started a new session (`startedBy: hud`) | 1 | met | Owner watched the HUD on the rerun. The force-stop left the debug simulated GPS registered until it was removed (about 40 s); debug tool only |
| H2 exit signal (research R3) | 20261217-194454, HUD b8 | `.onDispose()` sent nothing on a dev-tool restart, on closing the HUD with ✕ in the RayNeo AI app, or on a Bluetooth drop | 4 | resolved: known limitation | Closing the HUD on purpose looks like a drop: the session keeps running and the alert fires; end the session from the phone. `DISPOSE_ENDS_SESSION` stays true (harmless, never triggered) in case a later Host delivers it |
| SC-008 / FR-017 disconnection alert | 20261217-194454 | Alert after the drop: ✕ close 5.1 s after the close; Bluetooth off cycle 1: 5.5 s after the last ack (about 6 s after Bluetooth off); cycle 2: 6.1 s. Owner felt one sound and vibration each time; session and GPS kept running | 3 | met | Limit 10 s |
| SC-008 / FR-018 recovery after reopening | 20261217-194454 | After reopening the HUD by hand: first state 3 ms after its hello, first visible update 1.3 s, alert cleared at the hello, same session | 1 | met | Further reopen checks skipped by owner decision (2026-12-17): reopening is manual by design (constitution 1.1.0 §5.3) |
| V7 / FR-019 release build | 20261217-194454 | Release-signed HUD `dev.googlemaphud.rayneoio.release` 0.2.0+2, imported via DevTool → 导入 RPK and opened from 进入 Park, connected to the companion: 22 states, 22 acks (21 visible) | 22 | met (link) | The first import was refused because the Phase 0 release build had the same version (0.1.0+1); the HUD version is now 0.2.0+2. Bump it for every release import |
| FR-016 background on HarmonyOS | 20261217-191739, -192410 | Without location permission and launch settings, HarmonyOS **froze** the companion (system log `SWAP_Scene ... FREEZE`) and updates stopped. With location "all the time" and the three launch settings: no freeze over 193 s in a session and 150 s in waiting mode | — | met with settings | The app already names these settings (MainActivity); the quickstart first-run steps must be followed |

## Outdoor run V3 (partial), 2026-12-17

Run `20261217-204123`: release HUD 0.2.0+2 worn, companion debug build, test mode on, on foot or by
bicycle outdoors (the app's travel mode was left on "stationary"), unplugged until 10.5 min, phone
in the background and locked for most of it. About 11 minutes, not the 35-minute procedure, and
no 5-minute stop. An earlier session (`20261217-200722`, 6.8 min) had 0 satellites in all 41 fixes
and is not evidence (it ran before the phone had a fix, most likely indoors).

| Criterion | Value | Samples | Verdict | Notes |
|---|---|---|---|---|
| First fix | under 1 s after the session started | — | — | Median 47 satellites used, accuracy median 4.7 m (max 22.7 m), 483 of 487 fixes accepted (4 rejected for accuracy) |
| SC-002 refresh | 98.2% of seconds with valid speed had a displayed update | 501 s | met | |
| SC-002 delay p95 | 416 ms, new fix to display | 482 | met | |
| SC-002a steadiness | 96.4% of consecutive updates changed by ≤ 1 mph | 56 | met | Speeds up to 22 mph |
| SC-003 "--" after the last fix | 3003 ms worst case | 5 | met | |
| SC-004 0 after stopping | 491 ms worst case | 18 | met | Stops were short; the 5-minute stop is still to do |
| SC-006 fix rate | background 83.8%, locked 60.9% of seconds with an accepted fix | 371 s, 281 s | not met (inconclusive) | Every gap (48, 39, 63, 17 s) had 45–54 satellites visible and 0 used: the chip lost lock. One gap was with the screen on, so it is not HarmonyOS throttling the locked phone; owner confirmed the gaps happened near buildings. Environmental, not the app; needs a run under open sky |
| HUD visible | 97.9% of acks with the glasses scene visible | 676 | — | |
| Locked phone | updates kept flowing with the screen off (no gap over 1.5 s apart from one HUD reconnect) | — | met | Companion not frozen while unplugged and locked |
| SC-007 phone battery | 23.7 points/hour over 10 min | 19 | reported | Too short for a battery figure; V5 measures 60 minutes |

Analyser corrections made from this run: SC-003 skips stretches where the HUD link was down;
SC-002 delay counts only the first update carrying each new fix, and refresh counts only seconds
with valid speed; battery uses only the unplugged stretch; a GNSS-lock share was added.

## Owner decisions, 2026-12-17

- **V3 accepted as run.** The partial outdoor run stands for V3. SC-006 was not met near buildings
  (GPS lost lock, not the app); the owner waived the 35-minute open-sky rerun for Phase 1.
- **V4 judged against the car's speedometer.** The owner compared the HUD with the car's
  speedometer and found a lag of about 1–2 s, acceptable for now. No test-mode log or reference
  video was recorded, so SC-001 (±3 km/h against a GPS reference) and SC-011 (Google Maps
  comparison) were not measured. The car speedometer reads high by design (spec Assumptions), so
  this is a qualitative check. Separate driver: not recorded; FR-021 requires one for on-road tests.
- **V5 deferred.** The 60-minute battery run (SC-005, SC-007, C11) moves to after the full function
  (navigation) is delivered.
- Likely sources of the 1–2 s lag, for Phase 4: the GNSS chip's own filtering (about 1 s), the
  2-second smoothing window (about 0.5–1 s when speed changes), and delivery (p95 416 ms measured).

## Success criteria summary (T054)

| Criterion | Result | Verdict |
|---|---|---|
| SC-001 accuracy ±3 km/h vs GPS reference | Owner's comparison with the car speedometer, 1–2 s lag accepted; not measured | accepted by owner, not measured |
| SC-002 refresh and delay | 98.2% refresh; p95 416 ms (V3) | met |
| SC-002a steadiness and response | 96.4% steady (V3); response 1–2 s by the owner's comparison | met |
| SC-003 "--" within 3 s | 3.0 s (bench and V3) | met |
| SC-004 0 within 3 s, session through stops | 0.5 s (V3); 5-minute stop not tested | met (short stops) |
| SC-005 60 min persistent | Not run (part of V5) | deferred |
| SC-006 fix rate ≥ 1 Hz background / locked | 84% / 61% near buildings (lost lock) | not met, accepted by owner |
| SC-007 battery per hour | Not run (V5) | deferred |
| SC-008 alert ≤ 10 s, speed back ≤ 5 s | 5–6 s (3/3); 1.3 s | met |
| SC-009 speed on the glasses by opening the HUD | Session started by the HUD hello, no phone step | met (bench) |
| SC-010 battery marker within 2 points | 60% vs 60% at start; 30-minute recheck not done | met (start) |
| SC-011 HUD and Maps vs reference | Not measured | deferred |

## Findings during the bench session

1. **Link server bound to IPv6.** `InetAddress.getLoopbackAddress()` returned `::1` on this phone,
   which the HUD's `ws://127.0.0.1` can't reach. Fixed: the server binds `127.0.0.1` explicitly.
2. **`seq` restart per session.** The phone restarted `seq` at each new session on the same
   connection, so the HUD dropped every message as old. Fixed on both ends (contract: `seq`
   restarts per connection; the HUD also resets on a new `sessionId`).
3. **Hot updates refused.** Pushing a HUD build over a running HUD fails (`FIRST_FRAME_TIMEOUT`,
   `ROLLBACK_FAILED`, then `HOST_ERROR`). Deploy with `rapp stop` → `rapp push` → `rapp restart`
   (quickstart).
4. **Glasses input.** See H1 above.
5. **HarmonyOS freezer.** See FR-016 above. Phase 0 (C08) had shown the probe surviving a locked
   phone, but only while it was actively using GPS; an app with no active location work is frozen
   despite its foreground service.
6. **Late "--".** Expiry was only checked on the 250 ms tick, so "--" could arrive up to 3.25 s
   after the last fix. The service now schedules a check for the exact moment the newest fix turns
   3 s old.

## Still to run

- V5 (SC-005, SC-007, C11) after the full function is delivered.
- Optional: quantitative V4 with a GPS reference and a separate driver (SC-001, SC-011).
