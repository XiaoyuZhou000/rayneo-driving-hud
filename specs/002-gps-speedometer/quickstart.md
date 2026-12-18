# Quickstart: Phase 1 — GPS Speedometer

How to build, install and validate the speedometer on hardware. Every procedure names the spec
criteria it proves. Message and log formats: [contracts/hud-link.md](contracts/hud-link.md),
[contracts/session-records.md](contracts/session-records.md). Rules: [data-model.md](data-model.md).

> **Safety (spec FR-021)**: every on-road procedure has a separate person driving. The tester is
> a passenger, on foot or on a bicycle. Nobody looks at or touches the phone or the HUD menu while
> driving. Stop the test if the driver is distracted.
>
> **Privacy (FR-024)**: test logs, reference CSVs and videos stay on the owner's devices or in
> the git-ignored `probe-data/phase1/`. Videos showing the map are never copied into the repo.

## Prerequisites

- RayNeo iO glasses paired with the RayNeo AI app (Host) 1.1.2, developer mode on.
- The HUAWEI ALT-AL10 phone (HarmonyOS 4.2, microG, Google Maps), with USB debugging on and adb
  on the PC. On this machine adb uses `ANDROID_ADB_SERVER_PORT=15037`, as in Phase 0.
- Node.js ≥ 22.18, JDK 17 and the Android SDK, the same toolchain that built the Phase 0 probe.
- For outdoor validation: a reference GPS speed source (a separate GPS device, or a second phone
  with a GPS speedometer app), and a camera or third phone to film it.

## Build and install

```powershell
npm run check
```

```powershell
node --test tests/rapp/
```

```powershell
npm run build
```

```powershell
cd android; .\gradlew.bat testDebugUnitTest assembleDebug
```

```powershell
adb install -r android\app\build\outputs\apk\debug\app-debug.apk
```

- **Dev HUD**: `npm run dev -- --network`, then pair it in the RayNeo AI app (DevTool), as in
  Phase 0.
- **Release HUD** (FR-019): `node tools/build-release.mjs` writes `build/signed/*.rpk` under
  `dev.googlemaphud.rayneoio.release`. Import it in the RayNeo AI app (DevTool → 导入 RPK) and
  open it from 进入 Park. The signing passphrase is typed only by the owner.
- **First run of the companion**:
  - Open the app.
  - Grant location "Allow all the time" and notifications.
  - Allow the HarmonyOS launch settings the app lists: switch HUD Companion to manual management
    and turn on auto-launch, launch by other apps and background activity. **Without these and
    location "all the time", HarmonyOS freezes the companion** (system log `SWAP_Scene ...
    FREEZE`) and the HUD stops updating (validation report, FR-016).
  - The ongoing "Waiting for HUD" notification appears (research R4).

### Deploying a HUD change during device testing

The Host refuses hot updates pushed over a running HUD (`FIRST_FRAME_TIMEOUT`, then
`ROLLBACK_FAILED` and `HOST_ERROR`). Deploy each change fresh instead:

```powershell
npx --no-install rapp stop; npx --no-install rapp push "build/Google Map HUD on RayNeo iO.rpk"; npx --no-install rapp restart
```

Check `npx --no-install rapp devices`: `activeDigest` must start with the new build's hash.

## Hardware checks (run on the first build)

| Check | Steps | Expected | If not |
|---|---|---|---|
| **H1** Glasses input (research R2) | Done 2026-12-17 | Only SDK Buttons receive Confirm, single taps were unreliable, and the double tap is reserved for the RayNeo assistant | Resolved by owner decision: no HUD controls for now; the unit is set in the phone app |
| **H2** `.onDispose()` on exit (R3) | Test mode on. (a) Exit the HUD through the Host. (b) Reopen it, then turn the phone's Bluetooth off for 30 s. | (a) The log shows `cmd end reason:dispose` and the session ends. (b) No `cmd end`: the session keeps running and the alert fires | If (b) also sends `dispose`, disable the dispose path. If (a) never does, record "exiting through the Host gives a disconnection alert" as a known limitation |

## Validation procedures

Turn on test mode for every procedure, and enter the travel mode and "separate driver" in the
test-mode panel. Copy logs off afterwards:

```powershell
adb pull /sdcard/Android/data/dev.googlemaphud.companion/files/testlogs probe-data/phase1/
```

```powershell
node tools/analyze-speed.mjs probe-data/phase1/<sessionId>.jsonl
```

### V1 — Bench: start, units, battery, markers (stationary, indoors)

Proves: SC-009, SC-010, US1 scenarios 1, 6, 7 and 9, FR-009a, the SIM marker.

1. With the companion waiting, open the HUD. **Expect**: within 30 s, the HUD shows `--` or a
   speed, and the phone's notification changes to "Speedometer running" (SC-009, 1 action).
2. **Expect** the unit `mph` on a fresh install (US1 s6).
3. In the phone app choose km/h. **Expect** `km/h` on the HUD within 2 s. End the session, reopen
   the HUD, and **expect** `km/h` again. Switch back to mph in the app, and **expect** `mph` within
   2 s (US1 s7, FR-009a).
4. Compare the HUD's phone-battery marker with the phone's status bar at the start and after
   30 min. **Expect** them within 2 points (SC-010).
5. Start a simulated drive (debug build: adb `mock-start`). **Expect** the `SIM` marker while it
   runs, and no marker after `mock-stop`.

### V2 — No valid fix and frozen sources (stationary)

Proves: SC-003, US1 scenarios 4, 5 and 8, US2 scenario 4, US3 scenario 4, the companion-not-running
edge case.

1. Indoors, away from windows, start a session. **Expect** `--`, never `0`, while only assisted
   positions arrive. The log shows `noSatellites` or `accuracy` rejections (US1 s8).
2. Outdoors with a fix, cover the phone with a metal tin. **Expect** `--` within 3 s of the last
   accepted fix. Uncover it, and **expect** a speed within 3 s of the next accepted fix (SC-003,
   US1 s4–s5).
3. Force-stop the companion (`adb shell am force-stop dev.googlemaphud.companion`). **Expect** the
   HUD to show `--` within 3 s, then "Open the phone app" (US2 s4, US3 s4, Edge Cases).

### V3 — Outdoor on foot or by bicycle: fix rate, background, lock, stops (C07)

Proves: SC-004, SC-006 (closes C07), US2 scenarios 1–2, US4 scenario 1.

1. Outdoors with open sky, walk or cycle for 35 minutes, glasses worn.
2. Minutes 0–5: companion in front. Minutes 5–20: Google Maps in front (background period).
   Minutes 20–35: phone locked.
3. Stop for 5 minutes at least once.
4. **Expect**:
   - accepted fixes at ≥ 1 Hz for ≥ 95% of each 15-minute period (SC-006);
   - the HUD updating throughout;
   - `0` within 3 s of each stop, and the session still running after the 5-minute stop (SC-004).

### V4 — Passenger drive: accuracy, steadiness, delay, Google Maps comparison

Proves: SC-001, SC-002, SC-002a, SC-011. **Separate driver required.**

1. The tester (passenger) wears the glasses. The companion phone shows Google Maps in driving
   navigation with its speedometer on.
2. A camera or third phone films the reference speed display and the companion phone's screen,
   with the phone's clock visible.
3. Drive at least 15 minutes, including steady stretches at 20 km/h (12 mph) or more and a few
   changes of speed.
4. Afterwards, from the video, write `probe-data/phase1/<sessionId>-reference.csv` (format in
   contracts/session-records.md), with a row about every 10 s on steady stretches.
5. Run `node tools/analyze-speed.mjs probe-data/phase1/<sessionId>.jsonl --reference
   probe-data/phase1/<sessionId>-reference.csv`.
6. **Expect**:
   - HUD within ±3 km/h (±2 mph) of the reference for ≥ 95% of samples (SC-001);
   - refresh ≥ 1 Hz for ≥ 95% of the drive, and fix-to-display p95 ≤ 500 ms (SC-002);
   - steady display, and quick response to changes (SC-002a);
   - the report table of HUD and Maps against the reference (SC-011).

### V5 — 60-minute run with the HUD worn: persistence and battery (C11)

Proves: SC-005, SC-007 (closes C11), US4 scenario 2.

1. Charge both devices fully, then unplug the phone. Note the glasses battery from the RayNeo AI
   app.
2. Run a 60-minute session with the HUD worn: Google Maps in front for at least 20 minutes and
   the phone locked for at least 15 minutes. It can be combined with V3 or V4.
3. **Expect** the HUD visible and updating throughout with no driver action, other than reopening
   after any link drop (SC-005).
4. Record phone and glasses battery at the start and end, plus the waiting-mode drain over 60
   minutes with no session (research R4). Report percentage points per hour (SC-007, no target).

### V6 — Glasses disconnection and recovery (stationary)

Proves: SC-008, US3 scenarios 1–3 and 5, FR-017, FR-018.

1. With a session running and the HUD worn, turn the phone's Bluetooth off for 30 s, then on.
2. **Expect**:
   - within 10 s, one short sound with vibration, and the notification "HUD disconnected — reopen
     when stopped";
   - the session and location still running (log: `link close`, then `alert`).
3. Reopen the HUD. **Expect** speed (or `--` indoors) within 5 s, the notification cleared, no
   second sound, and the same `sessionId`.
4. Repeat 3 times. **Expect** the alert within 10 s every time (SC-008).

### V7 — Release build (FR-019)

1. Install the release-signed HUD (`.release` package) and the companion APK as above.
2. Repeat V1 steps 1–3 and V6 once on the release build. **Expect** the same results. Record the
   build stamp shown in `hello`.

## Recording results

Write each result to `report/validation-report.md`: the criterion, value, sample count, run id,
verdict (`met` / `not met` / `reported`) and the full test conditions (FR-020, data-model
ValidationResult). Copy no raw log lines containing place names; use `redact()` output only.
