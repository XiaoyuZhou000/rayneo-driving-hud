# Implementation Plan: Phase 2 — HUD Modes, State Management and Navigation Guide

**Branch**: `003-app-state-machine` | **Date**: 2026-12-17 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/003-app-state-machine/spec.md`

## Summary

Phase 2 turns the Phase 1 speedometer into the full driving HUD the owner described.

- **Basic view**: opening the HUD shows speed, time, phone battery and 8-point direction at once.
- **Navigation view**: a Google Maps route switches the HUD to the guide by itself. Speed sits on
  the left and the maneuver arrow with its distance on the right, at the same size. Distance left
  and ETA are on a bottom line, and the basic stats are on a small top line.
- **Arrival**: "Arrived" shows for 5 seconds, then the Basic view.
- **Standby**: after the HUD has been absent for 2 minutes, the phone stops GPS.

What gets built:
- **Companion** (`android/`, Kotlin):
  - a notification listener for Maps, and a pure parser that reads only numbers, units, times and
    the exit number;
  - a hash table of maneuver icons;
  - a pure mode machine (IDLE, CRUISING, NAVIGATING with the arrival overlay and grace period);
  - a direction tracker and a time formatter;
  - an extended state message.
- **HUD** (`src/hud/`): three layouts (Basic, Navigation, Arrived) plus Standby, and stroked
  maneuver arrows. It still has no controls.

Key research findings:
- Navigation status and all four guide items are readable from Maps' route notification (R1, R2).
- The maneuver comes only as an icon, so recognition is a hash table that grows as new maneuvers
  are captured (R3).
- Distances are converted and rounded on the phone (R4), and direction comes from GPS bearing with
  hysteresis (R5).

## Technical Context

**Language/Version**: Kotlin 2.x (minSdk 26, targetSdk 34, JVM 17) for the companion; TypeScript
(rapp runtime, `@rayneo/rapp-pack` 1.0.0) for the HUD; Node.js ≥ 22.18 for the tools.

**Primary Dependencies**: as in Phase 1 (AndroidX, Java-WebSocket 1.5.7, JUnit 4, org.json in tests).
Nothing new: the notification listener, `DateFormat` and `Location.bearing` are platform APIs.

**Storage**: the icon table is a JSON asset in the APK (`assets/maneuver-icons.json`). Unknown icon
PNGs go to the test-mode folder. Settings and summaries as in Phase 1.

**Testing**:
- JVM unit tests for `NavParser` (Chinese and English fixtures from Phase 0 formats, with
  placeholder text in place of addresses), `ManeuverTable`, `DistanceFormat`, `HeadingTracker`,
  `ModeMachine` and the extended `SessionController`.
- `node --test` for the extended `hudState.ts`.
- Hardware validation per [quickstart.md](quickstart.md), with simulated drives on the bench.

**Target Platform**: as in Phase 1 (RayNeo iO + RayNeo AI 1.1.2; HUAWEI ALT-AL10, HarmonyOS 4.2,
microG, Google Maps 25.35).

**Project Type**: the Phase 1 apps, extended.

**Performance Goals**:
- Every view change on the HUD within 2 s of its trigger (SC-001, SC-002), including navigation
  updates (FR-010d).
- Direction correct in ≥ 90% of moving samples (SC-005).
- Guide matches Maps in ≥ 95% of samples (SC-009).

**Constraints**:
- No root, no undocumented APIs (§4.5).
- No notification text, destination, road name, account data or coordinates stored or logged
  (FR-015, FR-019).
- Glasses canvas 540 × 220, `#44FF66`, text ≥ 18 px, strokes ≥ 2 px, no fills, no animations,
  no controls.

**Scale/Scope**: about 8 new Kotlin classes, 2 changed; 1 new HUD module (arrows) and 3 changed; about
8 hardware procedures.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

Constitution version **2.0.0**.

| Article | Requirement | Plan status |
|---|---|---|
| §1.1 Navigation Mode | Speed, distance to next maneuver, maneuver icon, remaining distance, ETA, exit number when available; also road name when available and remaining travel time | ✅ for speed, distance, icon, remaining distance, ETA and exit. ⏳ Road name and remaining time are deferred: P1 items per Article II, not in the owner's list for this phase. Remaining time is parsed (R2) |
| §1.2 Cruising Mode (2.0.0) | Speed whenever the HUD is open; MAY add heading, time, battery | ✅ Basic view (R5, R6) |
| §1.3 Standby (2.0.0) | After the HUD is absent for a grace period: no driving info, location off, minimal work | ✅ 120 s grace (R7); location off; navigation tracked only from notifications |
| §1.4 UX | Persistent, automatic transitions, low clutter, readable, both unit systems | ✅ Automatic views; equal-size layout by owner decision; units converted (R4); hardware readability check H3 |
| §3.1 / §3.2 Data sources | Speed and heading from location; navigation from notifications | ✅ |
| §3.3 Native Android | No Play Services | ✅ Platform listener and LocationManager only |
| §3.4 Data integrity | No stale or invented data | ✅ Items hidden when unparsed or when navigation ends; unknown maneuver → neutral marker; heading only while moving, "--" without GPS |
| §4.2 Modules | Location Service, Navigation Parser, Application State Monitor, HUD State Manager, Communication Service | ✅ `notify/` (listener + parser + icon table), `mode/` (mode machine; it monitors HUD use, which replaced app monitoring in 2.0.0), `session/`, `link/` |
| §4.4 rapp presentation only | | ✅ Phone formats all text (time, distances); HUD draws |
| §4.5 Constraints | | ✅ |
| §4.6 Extensibility | Provider adapters | ✅ `NavProvider` interface; `GoogleMapsProvider` is the only implementation |
| §5.1–§5.3 (2.0.0) | Modes follow the HUD; navigation takes precedence | ✅ `ModeMachine` implements the 2.0.0 table (spec FR-006) |
| §6.1 Targets | ≤ 2 s transitions, 1–2 Hz | ✅ |
| §6.3 Fault tolerance | Navigation failure must not break speed | ✅ Parser errors null only their item; speed path unchanged |
| §6.4 Safety | No interaction while driving | ✅ No HUD controls; tests on the bench or with a separate driver |
| §7.1 / §7.2 | Phased, feasibility-first | ✅ Phase 3 merged into this phase by owner decision (order change only, spec Assumptions) |
| Governance | | ✅ Amendment 2.0.0 approved before planning |

**Result**: PASS. Road name and remaining time are deferred P1 items, recorded above, not
violations.

**Post-design re-check** (after data-model, contracts and quickstart): still PASS.
- The `state` message carries only formatted numbers, times, an exit number, a maneuver id and an
  8-point label: no place names (§3.4, FR-015).
- `ModeMachine` has no transition that depends on the foreground app (2.0.0 §5.2).
- The parser contract says unparsed means null means hidden (§3.4).
- The quickstart validates navigation on the bench with simulated drives (§6.4).

## Requirement Coverage

| Spec requirements | Design |
|---|---|
| FR-001–FR-004 (start, FR-002 Standby, grace, manual) | R7; data-model OperatingState; contract `view` |
| FR-005, FR-007 (Basic view, direction) | R5, R6, R9; data-model BasicStats, HeadingTracker |
| FR-006, FR-006a (state table, arrival) | R7; data-model ModeMachine |
| FR-008, FR-009, FR-016 (navigation detection, precedence, adapters) | R1; data-model NavSession; `NavProvider` |
| FR-010–FR-010d, FR-011 (guide items, icons, units, FR-010c ETA format, freshness) | R2, R3, R4; contracts/nav-parsing.md |
| FR-012, FR-013 (latency, robustness) | R7, R8 |
| FR-014, FR-021 (permissions) | R1; quickstart setup |
| FR-015, FR-019 (privacy, records) | R2, R5; contracts/session-records additions |
| FR-017, FR-018 (layout) | R9; HUD check H3 |
| FR-020, FR-022 (validation) | quickstart |

## Project Structure

### Documentation (this feature)

```text
specs/003-app-state-machine/
├── plan.md
├── research.md            # R1–R11
├── data-model.md
├── quickstart.md
├── contracts/
│   ├── hud-link-v1.1.md   # Additions to the Phase 1 link protocol (view, time, heading, nav)
│   └── nav-parsing.md     # Notification fields, patterns, maneuver ids, formatting rules
├── checklists/requirements.md
├── report/validation-report.md   # during validation
└── tasks.md               # /speckit-tasks
```

### Source Code (repository root)

```text
android/app/src/main/
├── assets/maneuver-icons.json                     # hash → maneuver id (R3)
└── java/dev/googlemaphud/companion/
    ├── notify/MapsNotificationListener.kt         # NotificationListenerService (R1)
    ├── notify/NavProvider.kt                      # provider interface (§4.6) + GoogleMapsProvider
    ├── notify/NavParser.kt                        # pure: extras → NavItems (R2)
    ├── notify/ManeuverTable.kt                    # icon hash → maneuver id (R3)
    ├── nav/NavSession.kt                          # active / items / arrival (R1, R7)
    ├── format/DistanceFormat.kt                   # metres → "0.3 mi" / "500 ft" / "1.2 km" (R4)
    ├── format/TimeFormat.kt                       # phone clock, 12/24 h (R6)
    ├── location/HeadingTracker.kt                 # 8-point heading with hysteresis (R5)
    ├── location/LocationSource.kt                 # + bearing (changed)
    ├── mode/ModeMachine.kt                        # IDLE/CRUISING/NAVIGATING, grace, arrival (R7)
    ├── session/SessionController.kt               # driven by ModeMachine; state message extended (changed)
    ├── link/HudMessages.kt                        # view/time/heading/nav fields (changed)
    ├── HudService.kt, MainActivity.kt             # notification-access status, grace timer (changed)
android/app/src/test/java/dev/googlemaphud/companion/
    ├── notify/NavParserTest.kt, notify/ManeuverTableTest.kt
    ├── format/DistanceFormatTest.kt, location/HeadingTrackerTest.kt
    ├── mode/ModeMachineTest.kt, session/SessionControllerTest.kt (extended)
src/hud/
    ├── SpeedHudScene.ts      # Basic / Navigation / Arrived / Standby layouts (changed)
    ├── maneuverArrows.ts     # stroked arrow per maneuver id + neutral marker (new)
    ├── hudState.ts           # view, time, heading, nav (changed; pure)
tests/rapp/hudState.test.ts   # extended
tools/analyze-speed.mjs       # + transition latency, guide match (changed)
```

**Structure Decision**: extend the Phase 1 projects in place. New Kotlin packages (`notify/`,
`nav/`, `format/`, `mode/`) follow the constitution's module split. The Phase 0 probe's capture
code is reused as reference only, because the product listener must not log raw extras.

## Complexity Tracking

No constitution violations. Deferred P1 items (road name, remaining time) are recorded in the
Constitution Check.
