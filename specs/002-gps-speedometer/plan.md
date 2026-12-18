# Implementation Plan: Phase 1 — GPS Speedometer

**Branch**: `002-gps-speedometer` | **Date**: 2026-12-17 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/002-gps-speedometer/spec.md`

## Summary

Phase 1 turns the Phase 0 probes into the first real product slice: a GPS speedometer on the
RayNeo iO glasses.

- **Companion app** (new Android project `android/`, Kotlin):
  - A foreground service waits for the HUD on a loopback WebSocket.
  - When the HUD says hello, it starts a session. It reads native satellite fixes from
    `LocationManager`, keeps only valid ones (research R5), smooths and normalizes the speed
    (R6), and sends a small speed state to the glasses at 1–2 Hz (R7).
  - It also handles the unit setting (mph by default), the phone battery marker, the
    disconnection alert, session summaries and an optional test-mode log.
- **HUD** (the rapp at the repository root, TypeScript, official SDK):
  - Replaces the probe scene with a speed display: a large number, its unit, "--" when
    unavailable, a small phone-battery marker and a test marker for simulated drives.
  - A Confirm press opens a two-item menu ("mph / km/h", "End session").
  - It acks every state and shows "--" on its own if updates stop for 3 s.
- **Validation**: hardware procedures in [quickstart.md](quickstart.md) cover every success
  criterion. They include the outdoor satellite test (C07), the battery measurement (C11) and the
  Google Maps comparison (SC-011). Results go to `report/validation-report.md`.

Key research findings that shape the design:
- The SDK has no glasses-battery API (R1), so only the phone percentage is shown.
- The SDK has no reliable "app closed" event (R3), so only the HUD menu's "End session" is a sure
  end.
- Opening the HUD can only start a session if the phone is already listening, so a lightweight
  waiting service is needed (R4).

## Technical Context

**Language/Version**:
- Companion: Kotlin 2.x, Android minSdk 26, targetSdk 34, JVM 17. Built with the Gradle setup
  Phase 0 already proved on this machine (offline build).
- HUD: TypeScript in the rapp's restricted JS runtime (`@rayneo/rapp-pack` 1.0.0, API level 1).
- Tools: Node.js (installed, ≥ 22.18).

**Primary Dependencies**:
- Companion: AndroidX core and appcompat, `org.java-websocket:Java-WebSocket` 1.5.7 (proven in
  Phase 0). No Google Play Services (constitution §3.3). `nanohttpd` is dropped: SSE and polling
  are blocked (C03).
- HUD: the SDK only.
- Tools: Node built-ins only.

**Storage**:
- Companion: `SharedPreferences` for settings (unit, test mode, start at boot); one JSON file of
  session summaries (newest 100); test-mode JSONL logs in app-private storage.
- HUD: none. The unit comes from the phone in every state message.

**Testing**:
- Kotlin JVM unit tests (JUnit 4): speed validity and smoothing, session controller, battery
  staleness, alert timing, summary retention. Clock and sources are injected.
- `node --test` for the HUD's pure state module (`src/hud/hudState.ts`).
- `npm run check` / `npm run build` for the rapp, and `assembleDebug` / `testDebugUnitTest` for
  the companion.
- Hardware validation per quickstart (spec FR-020).

**Target Platform**:
- RayNeo iO glasses (Strix OS 1.0.8.13) through the RayNeo AI app 1.1.2 (Host).
- HUAWEI ALT-AL10 on HarmonyOS 4.2 (API 31) with microG.

**Project Type**: two cooperating device apps (glasses rapp + Android companion) plus host-side
test tools.

**Performance Goals**:
- Shown speed refreshes ≥ 1 Hz while fixes are valid.
- Fix to display ≤ 500 ms for 95% of updates (SC-002).
- "Unavailable" within 3 s of the last valid fix or update (SC-003).
- Alert ≤ 10 s after a disconnection, and speed back ≤ 5 s after reopening (SC-008).

**Constraints**:
- No cloud, paid APIs, root, modified firmware or reverse-engineered protocols (§4.5).
- Native `LocationManager` only (§3.3).
- Loopback-only link.
- Glasses canvas 540 × 220, `#44FF66` on black, text ≥ 18 px (SDK glasses UI guide).
- No positions in any log (FR-024).
- No test while the tester drives (FR-021).

**Scale/Scope**:
- One phone, one pair of glasses, one driver.
- About 10 Kotlin classes and 3 rapp modules.
- About 8 hardware procedures.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

Constitution version 1.1.0.

| Article | Requirement | Plan status |
|---|---|---|
| §1.2 Cruising Mode | Continuous GPS speed without a route | ✅ The speed display needs no navigation; Phase 1 is the Cruising speed display, started by hand |
| §1.4 UX | Persistent, low clutter, readable, both unit systems | ✅ Speed dominant; controls hidden until Confirm (R2); mph and km/h |
| §1.4 UX | Automatic mode transitions | ⏳ Phase 2 (state machine). Phase 1 starts on HUD open, which is allowed by the phased plan (§7.2) |
| §3.1 Independent data | Speed must not depend on navigation | ✅ Location only; no notification access in Phase 1 |
| §3.3 Native Android | LocationManager, no Play Services | ✅ GPS provider only (R5) |
| §3.4 Data integrity | Unavailable ≠ 0; freshness; reject invalid; no inferred data | ✅ Validity rules R5; 3 s expiry R6; "--" vs "0"; no position-derived speed |
| §4.1 / §4.2 Architecture | Companion modules; logic on the phone | ✅ Location Service, HUD State Manager, Communication Service as separate packages. Navigation Parser and Application State Monitor come in later phases |
| §4.3 Bridge | Lightweight messages, minimal data, recovery, no stale display, no external network | ✅ Small `state` message (contract), sent on change plus a 1 Hz heartbeat, reconnect back-off, HUD-side 3 s staleness, loopback only |
| §4.4 rapp | Presentation only; recover from interruptions | ✅ The HUD renders and acks. Recovery is reconnect while alive, and reopen after a platform close (amended §5.3) |
| §4.5 Constraints | Official SDK; no cloud, root, firmware mods or reverse-engineering | ✅ The glasses battery is not read (R1); the deliberate-close check uses only the documented `.onDispose()` (R3) |
| §5.3 Runtime behavior | Stop → 0; GPS lost → unavailable; disconnected → suspend; reconnected → restore or alert | ✅ R6, R7; alert per FR-017 |
| §5.4 Background | Foreground service; manufacturer battery rules | ✅ `HudService` foreground service (R4); the app names the HarmonyOS setting if needed (FR-016) |
| §6.1 Targets | 1–2 Hz, ≤ 500 ms, 3 s expiry, mph and km/h | ✅ R6, R7 |
| §6.2 Efficiency | Avoid unchanged sends when practical; suspend in standby | ✅ Change-driven sends with a 1 Hz heartbeat (needed for the freshness rule); location off while waiting |
| §6.3 Fault tolerance | GPS loss, restarts, disconnection | ✅ Edge cases mapped to FR-006/007/012/017 |
| §6.4 Safety | No interaction needed while driving | ✅ The menu is for use when stopped; the alert needs no interaction; tests use a separate driver |
| §7.1 No assumed capabilities | Unverified features are risks | ✅ H1 (Confirm on a bare root) and H2 (`.onDispose()`) are hardware checks with fallbacks |
| Governance | Deviations need owner approval | ✅ None planned |

**Result**: PASS, with no violations.

**Post-design re-check** (after data-model, contracts and quickstart): still PASS.
- The `state` message carries no position, only speed, unit, validity, battery and markers
  (§4.3, FR-024).
- `speed.value: null` is the only way to say unavailable, and the HUD renders it as "--", never
  "0" (§3.4).
- The HUD holds no settings or business logic. Unit changes and "end" are commands to the phone
  (§4.4).
- The waiting service keeps location off. Its battery cost is measured, not assumed (§6.2, SC-007).
- The quickstart allows on-road procedures only with a separate driver (§6.4, FR-021).

## Requirement Coverage

| Spec requirements | Where the design covers them |
|---|---|
| FR-001–FR-003 (session) | data-model SpeedometerSession; contract `hello` / `cmd` / `session`; `HudService` notification with an End action (FR-002) |
| FR-004–FR-009a (speed) | research R5 (GPS provider at 500 ms request interval, FR-004/005), R6; data-model LocationFix / SpeedState / Settings |
| FR-010–FR-013 (delivery) | research R7; contract `state` pacing and HUD-side staleness; loopback-only bind (FR-013) |
| FR-014–FR-015a (HUD) | `SpeedHudScene` (persistent scene, `"scenes": {"glasses": "always"}`, FR-014); research R1, R2; data-model BatteryLevel |
| FR-016 (background) | research R4; quickstart first-run settings; V3 |
| FR-017–FR-018 (recovery) | research R3, R7; data-model HudLinkState; quickstart V6 |
| FR-019–FR-023 (release, validation) | research R9, R10; quickstart V1–V7 (FR-023 battery = V5) |
| FR-024–FR-024b (records) | contracts/session-records.md; research R8 |

## Project Structure

### Documentation (this feature)

```text
specs/002-gps-speedometer/
├── plan.md                 # This file
├── research.md             # Research decisions R1–R10
├── data-model.md           # Entities, validity rules, state transitions
├── quickstart.md           # Build, install and hardware validation procedures
├── contracts/
│   ├── hud-link.md         # Phone ↔ HUD messages (replaces the Phase 0 probe protocol)
│   └── session-records.md  # Session summary and test-mode log formats
├── checklists/
│   └── requirements.md
├── report/                 # Created during validation
│   └── validation-report.md
└── tasks.md                # Created by /speckit-tasks
```

### Source Code (repository root)

```text
manifest.json               # rapp manifest (dev package); release package set by tools/build-release.mjs
src/
├── main.ts                 # Entry: runs the speed HUD scene (replaces the probe)
└── hud/
    ├── SpeedHudScene.ts    # Layout: speed, unit, "--", battery marker, SIM marker, Confirm menu
    ├── hudLink.ts          # ws client to 127.0.0.1:8765/hud, reconnect, ack, hello, commands
    └── hudState.ts         # Pure state: apply message, 3 s staleness, display strings (no SDK imports)
tests/
└── rapp/
    └── hudState.test.ts    # node --test

android/                    # Companion app (Gradle, Kotlin), applicationId dev.googlemaphud.companion
├── settings.gradle.kts
├── build.gradle.kts
├── keystore.properties     # git-ignored, optional release signing
└── app/src/
    ├── main/
    │   ├── AndroidManifest.xml
    │   └── java/dev/googlemaphud/companion/
    │       ├── MainActivity.kt              # Setup, permissions, unit, test mode, start at boot, summaries
    │       ├── HudService.kt                # Foreground service: waiting ↔ session modes
    │       ├── BootReceiver.kt              # Optional start at boot
    │       ├── location/LocationSource.kt   # LocationManager GPS + GnssStatus (Location Service)
    │       ├── location/SpeedNormalizer.kt  # Validity R5, smoothing/standstill/expiry R6 (pure)
    │       ├── session/SessionController.kt # Session lifecycle, unit, commands (HUD State Manager)
    │       ├── session/SessionSummaryStore.kt
    │       ├── link/HudLinkServer.kt        # Loopback ws server, pacing, acks (Communication Service)
    │       ├── link/LinkMonitor.kt          # Disconnect detection and alert timing (pure)
    │       ├── alert/DisconnectNotifier.kt  # Sound + vibration + self-clearing notification
    │       ├── battery/BatteryMonitor.kt    # Phone level, 5 min staleness
    │       ├── log/TestLog.kt               # Test-mode JSONL (no coordinates)
    │       └── debug/AdbControlActivity.kt  # Debug builds only: adb commands for the test runner
    ├── debug/                               # Debug-only: mock route for simulated drives (from the probe)
    └── test/java/dev/googlemaphud/companion/ # JVM unit tests

tools/
├── build-release.mjs       # Release rapp build with the .release package, restores the manifest
├── analyze-speed.mjs       # Phase 1 metrics from test logs + reference CSV (reuses redact())
├── probe-run.mjs           # Phase 0 runner, adapted to the companion's adb commands
└── analyze-probe.mjs       # Phase 0 analyser (kept; source of redact())

android-probe/              # Phase 0 probe, kept unchanged as the record of Phase 0
probe-data/phase1/          # git-ignored test logs, reference CSVs, videos stay off-repo (FR-024)
```

**Structure Decision**:
- The repository root stays the rapp project, as the SDK expects. `src/probe/` is replaced by
  `src/hud/`. The probe remains in git history, in commit `39424d8`.
- The companion is a new Gradle project, `android/`, so the Phase 0 probe (`android-probe/`) stays
  intact as evidence, and the product doesn't inherit probe-only code.
- Parts reused from the probe, per the Phase 0 reusable-parts table, are copied in and reviewed:
  the location provider setup, the WebSocket server and hub, the foreground-service skeleton, the
  rapp link client, and the mock route (debug only).
- The Navigation Parser and Application State Monitor packages arrive in Phases 3 and 2.

## Complexity Tracking

No constitution violations. Nothing to justify.
