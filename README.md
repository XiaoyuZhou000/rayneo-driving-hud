# Google Map HUD for RayNeo iO

A driving HUD for RayNeo iO glasses, built with the official RayNeo iO SDK (`@rayneo/rapp-pack`
1.0.0) and an Android companion app.

- **Phase 1 (GPS speedometer)** is done.
- **Phase 2** is in progress. Opening the HUD shows the **Basic view**: speed, time, phone battery
  and 8-point direction. A Google Maps route switches it to the **Navigation view**: speed beside
  the maneuver arrow and its distance, plus distance left and ETA. The HUD shows "Arrived" at the
  destination, then returns to Basic. When the HUD has been closed for 2 minutes the phone goes to
  **Standby** with GPS off.

Never test while driving. On-road tests need a separate person driving.

## Layout

- `src/hud/`: the HUD rapp (TypeScript). `SpeedHudScene.ts` draws speed, unit, "--" when
  unavailable, the phone battery and SIM/TEST markers. `hudLink.ts` connects to the phone on
  `ws://127.0.0.1:8765/hud`. `hudState.ts` is the pure display logic, tested with `node --test`.
  `maneuverArrows.ts` draws a stroked arrow per maneuver, and a neutral diamond for unknown ones.
- `android/`: the companion app (Kotlin, `dev.googlemaphud.companion`). A foreground service waits
  for the HUD; opening the HUD starts a session. It reads native GPS (no Google Play Services),
  checks and smooths the speed, sends it to the HUD at 1–2 Hz, alerts when the HUD disconnects, and
  keeps a short summary per session. Unit (mph/km/h) and test mode are set in the app.
  - **Phase 2 additions:**
    - a mode machine (Standby, Basic, Navigation);
    - a notification listener that reads Google Maps' route notification. Only numbers, times and
      the exit number are kept; the text is never stored;
    - a maneuver icon table in `android/app/src/main/assets/maneuver-icons.json`. In test mode
      the companion saves every unknown icon as a picture (a plain arrow). After a drive,
      `node tools/companion-adb.mjs pull` copies them to `probe-data/icons-new/`,
      `node tools/icons.mjs list` shows them, and `node tools/icons.mjs add <hash> <id>` labels one
      after you have looked at it (Phase 2 quickstart V8). Until then the HUD shows a neutral marker.
- `tools/`: `analyze-speed.mjs` (Phase 1 and 2 metrics from test logs), `companion-adb.mjs` (drive the
  companion's debug adb commands), `icons.mjs` (label new maneuver icons), `build-release.mjs` (release HUD build), and the Phase 0 tools
  `probe-run.mjs` and `analyze-probe.mjs`.
- `android-probe/`: the Phase 0 probe, kept as the record of Phase 0.
- `specs/`: spec-kit documents. Phase 0 feasibility report:
  [specs/001-phase0-feasibility/report/feasibility-report.md](specs/001-phase0-feasibility/report/feasibility-report.md).
  Phase 1: [specs/002-gps-speedometer/](specs/002-gps-speedometer/).

## Build and test

Requires Node.js 22.18+ or 24.11+, JDK 17 and the Android SDK, and the RayNeo AI app with
developer mode enabled.

```powershell
npm install
npm run check
npm test
npm run build
```

```powershell
cd android; .\gradlew.bat testDebugUnitTest assembleDebug
```

Install `android/app/build/outputs/apk/debug/app-debug.apk` and open **HUD Companion**. Allow:
- location "all the time";
- the HarmonyOS launch settings;
- **notification access**, which the navigation guide needs.

Run the HUD with `npm run dev -- --network` and pair it in the RayNeo AI app (DevTool). The Host refuses hot updates pushed over a running HUD, so deploy changes with
`rapp stop`, `rapp push` and `rapp restart` (see the Phase 1 quickstart).

Hardware validation procedures: Phase 1
[specs/002-gps-speedometer/quickstart.md](specs/002-gps-speedometer/quickstart.md), Phase 2
[specs/003-app-state-machine/quickstart.md](specs/003-app-state-machine/quickstart.md). Test logs go
to the git-ignored `probe-data/` folder and never contain coordinates.

The HUD's app ID is `dev.googlemaphud.rayneoio` (release builds `dev.googlemaphud.rayneoio.release`).
See the [official RayNeo iO development guide](https://open.rayneo.com/portal/guide/index.html) for
device setup and packaging.
