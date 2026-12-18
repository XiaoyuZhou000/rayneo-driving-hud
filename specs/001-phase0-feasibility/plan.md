# Implementation Plan: Phase 0 — Technical Feasibility

**Branch**: `001-phase0-feasibility` | **Date**: 2026-12-16 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/001-phase0-feasibility/spec.md`

## Summary

Phase 0 builds two throwaway probes and one small analysis tool. It uses them to give each of the
11 capabilities in constitution §7.1 a verdict, backed by measurements on the physical RayNeo iO
glasses and the HarmonyOS 4.2 / microG phone.

- **Glasses probe (rapp)**: built with the installed official SDK (`@rayneo/rapp-pack` 1.0.0).
  It shows fixed HUD content, logs every visibility change, and acts as the **client** of the
  local link. It shows each update and sends back an acknowledgment.
- **Phone probe (Android, Kotlin)**: hosts the local link **server**, sends timestamped updates
  at 1 Hz and 2 Hz, and captures Google Maps navigation notifications. It also records
  LocationManager fixes from a foreground service and writes everything to JSONL logs.
- **Analysis tool (Node script)**: turns the logs into the metrics the spec asks for: delivery
  share, delay (half the round trip) at the median and 95th percentile, display uptime, and the
  notification field table.

The main research finding shapes the design: the rapp SDK offers only **client** networking
(HTTP, SSE, WebSocket and TCP clients, with an exact host allowlist) and no server. So the
Android probe must host the server and the rapp connects to it. Which address the rapp can reach
depends on where its code runs (phone Host or glasses), and that is the first thing the probe
measures. See [research.md](research.md).

## Technical Context

**Language/Version**: TypeScript (rapp restricted JS runtime, SDK core 1.0.0, API level 1) for
the glasses probe. Kotlin 2.x on Android (minSdk 26, targetSdk 34) for the phone probe. Node.js
26 (installed) for the analysis script.

**Primary Dependencies**: `@rayneo/rapp-pack` 1.0.0 (already installed). Android: AndroidX core,
`org.java-websocket:Java-WebSocket` (WebSocket server), and `org.nanohttpd:nanohttpd` (HTTP and
SSE endpoints). No Google Play Services. The analysis script uses only Node built-ins.

**Storage**: JSONL log files in the phone probe's private storage, copied off with `adb pull`
into the git-ignored `probe-data/`. The glasses probe keeps only in-memory state.

**Testing**: The probes are measurement tools, not products, so there is no unit-test suite
(spec FR-015). The checks are: `npm run check` / `npm run build` for the rapp, a Gradle
`assembleDebug` for the Android probe, and a self-check mode in the analysis script that runs on
a small hand-made log with known answers.

**Target Platform**: Physical RayNeo iO glasses paired through the RayNeo AI app (Host),
developer mode on. Phone: HarmonyOS 4.2 with microG and Google Maps. A standard Android phone
is optional, for comparison.

**Project Type**: Two cooperating device probes (glasses rapp + Android app) plus a
host-computer analysis script.

**Performance Goals**: Updates at 1 Hz and 2 Hz; ≥ 95% of 2 Hz updates delivered; 95th-percentile
delay ≤ 500 ms (SC-004); ≥ 60 minutes of uninterrupted display (SC-003).

**Constraints**: No cloud, root, modified firmware, reverse-engineered protocols or paid APIs
(constitution §4.5). Native Android APIs only (§3.3). Glasses display: 540 × 220 px canvas,
`#44FF66` on black, text ≥ 18 px (SDK glasses UI guide). The rapp may contact only hosts listed
exactly in `networkHosts` (dotted-quad IPv4, no ports). No tests while driving (§6.4).

**Scale/Scope**: One phone, one pair of glasses, one tester. About 6 test procedures, 3 or more
navigation sessions, and log volumes of 10⁴ lines.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Article | Requirement | Plan status |
|---|---|---|
| §3.1 Independent data | Speed must not depend on navigation | ✅ Location probe runs independently of notification capture |
| §3.3 Native Android | LocationManager, no Play Services | ✅ The Android probe uses `LocationManager` (GPS provider) only |
| §3.4 Data integrity | Unavailable ≠ zero; track freshness | ✅ Link messages carry `sentAtMs` and `seq`; null speed is logged as unavailable |
| §4.1 Architecture | Companion → bridge → rapp → HUD | ✅ The probes mirror the three-part flow |
| §4.3 Transport | Evaluate HTTP / WebSocket; choose on evidence | ✅ WebSocket, HTTP SSE and HTTP polling are all measured; raw TCP is optional |
| §4.4 rapp is presentation | Logic stays on the phone | ✅ The rapp only renders and acknowledges |
| §4.5 Constraints | No cloud, root, firmware mods, paid API; official SDK first | ✅ Official SDK only; local addresses only; reverse-engineered channels out of scope |
| §6.4 Safety | No testing as driver | ✅ Quickstart allows only stationary, walking and passenger modes |
| §7.1 No assumed capabilities | Unverified SDK features are risks | ✅ Every unknown in research.md is a probe item, not an assumption |
| Governance | Deviations need owner approval | ✅ No deviations planned |

**Result**: PASS, with no violations.

**Post-design re-check** (after data-model, contracts and quickstart): still PASS.
- The link contract keeps all logic on the phone. The rapp only renders, acknowledges and
  reports visibility (§4.4).
- `speedKmh: null` is shown as `--` (§3.4), and a value gets a stale marker after 3 s (§6.1).
- The quickstart permits only stationary, walking and passenger testing (§6.4).
- Auto-start testing is limited to documented Host settings (§4.5).
- Raw notification data stays in `probe-data/` (spec FR-018).

One limitation is carried into the report rather than treated as a violation: if the rapp runs
on the phone, the echo delay leaves out the Host-to-glasses render hop (research R4).

## Project Structure

### Documentation (this feature)

```text
specs/001-phase0-feasibility/
├── plan.md                # This file
├── research.md            # Phase 0 research decisions
├── data-model.md          # Entities and log record shapes
├── quickstart.md          # Test procedures and expected outcomes
├── contracts/
│   ├── link-protocol.md   # Phone ↔ glasses probe messages
│   └── log-records.md     # JSONL log formats used by the analysis tool
├── checklists/
│   └── requirements.md
├── report/                # Created during execution
│   └── feasibility-report.md
└── tasks.md               # Created by /speckit-tasks
```

### Source Code (repository root)

```text
manifest.json              # rapp manifest: add networkHosts and scenes for the probe
src/
├── main.ts                # Entry: starts the probe scene (replaces the sample contact card)
└── probe/
    ├── HudProbeScene.ts   # Fixed HUD content + live value + status line (540×220, #44FF66)
    ├── linkClient.ts      # WebSocket / SSE / polling clients, reconnect, acknowledgment
    └── probeLog.ts        # Visibility and link events, sent back over the link

android-probe/             # Throwaway Android app (Gradle, Kotlin)
├── settings.gradle.kts
├── build.gradle.kts
└── app/
    └── src/main/
        ├── AndroidManifest.xml
        └── java/dev/googlemaphud/probe/
            ├── ProbeActivity.kt          # Start/stop tests, choose transport and rate
            ├── ProbeService.kt           # Foreground service (location + dataSync types)
            ├── link/LinkServer.kt        # WebSocket, SSE and polling endpoints on one port each
            ├── link/UpdateSender.kt      # 1 Hz / 2 Hz timestamped sender
            ├── location/LocationProbe.kt # LocationManager GPS fixes
            ├── notify/NavCaptureService.kt # NotificationListenerService for Google Maps
            └── log/JsonlLog.kt           # Append-only JSONL writer

tools/
└── analyze-probe.mjs      # Log → metrics and tables for the report

probe-data/                # git-ignored raw logs and notification samples (FR-018)
```

**Structure Decision**: The repository root stays the rapp project, as the SDK expects
(`manifest.json`, `src/`). The glasses probe replaces the sample scene in `src/`. Phase 1 will
replace the probe code, so it isn't kept as a separate package. The Android probe gets its own
Gradle project in `android-probe/`, so it never mixes with the rapp build. Raw device logs go to
a git-ignored `probe-data/` folder, and only redacted tables reach the report (FR-018).

## Complexity Tracking

No constitution violations. Nothing to justify.
