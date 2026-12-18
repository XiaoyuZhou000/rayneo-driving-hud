# Phase 1 Validation Report — GPS Speedometer

**Status**: In progress (started 2026-12-17). Bench checks under way; outdoor runs (V3, V4, V5)
not started.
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
| FR-016 background on HarmonyOS | 20261217-191739, -192410 | Without location permission and launch settings, HarmonyOS **froze** the companion (system log `SWAP_Scene ... FREEZE`) and updates stopped. With location "all the time" and the three launch settings: no freeze over 193 s in a session and 150 s in waiting mode | — | met with settings | The app already names these settings (MainActivity); the quickstart first-run steps must be followed |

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

## Still to run

- V1 steps 3–5 (unit change from the phone app, SC-010 battery comparison, SIM marker with a
  simulated drive).
- V2 steps 2–3 (GPS blocked outdoors, companion force-stopped).
- H2 and V6 (disconnection alert), after T041.
- V3 outdoors on foot or bicycle (SC-004, SC-006, closes C07).
- V4 passenger drive with a separate driver (SC-001, SC-002, SC-002a, SC-011).
- V5 60-minute run off the charger (SC-005, SC-007, closes C11).
- V7 release build.
