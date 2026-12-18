---
description: "Task list for Phase 2 — HUD Modes, State Management and Navigation Guide"
---

# Tasks: Phase 2 — HUD Modes, State Management and Navigation Guide

**Input**: Design documents from `specs/003-app-state-machine/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/hud-link-v1.1.md](contracts/hud-link-v1.1.md),
[contracts/nav-parsing.md](contracts/nav-parsing.md), [quickstart.md](quickstart.md)

**Tests**: Included. The plan's testing stack requires JVM unit tests for every pure phone-side
module and `node --test` for the HUD state. Write each test task first and see it fail.

**Organization**: by user story (US1 Basic view, US2 Navigation guide, US3 Standby, US4
validation).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: can run in parallel (different files, no dependency on unfinished tasks)
- `…/companion/` = `android/app/src/main/java/dev/googlemaphud/companion/`;
  `…/companion-test/` = `android/app/src/test/java/dev/googlemaphud/companion/`

---

## Phase 1: Setup

- [X] T001 Bump the HUD version in `manifest.json` to `0.3.0+3` (research R11: each release import must be newer) and the companion `versionName` in `android/app/build.gradle.kts` to `0.2.0-phase2`
- [X] T002 [P] Declare `notify/MapsNotificationListener` in `android/app/src/main/AndroidManifest.xml` (`android.permission.BIND_NOTIFICATION_LISTENER_SERVICE`, intent filter `android.service.notification.NotificationListenerService`, not otherwise exported) (research R1)
- [X] T003 [P] Create `android/app/src/main/assets/maneuver-icons.json` (`version: 1`, `mapsVersion: "25.35.00.798803015"`) from the full SHA-256 file names in `probe-data/icons/` and the maneuver mapping of research R3 (contracts/nav-parsing.md → Icon table). The asset holds hashes and ids only, no images.

---

## Phase 2: Foundational (blocking)

**Purpose**: the extended link message, the HUD state, the mode machine and privacy-safe records.

- [X] T004 [P] Extend `…/companion-test/link/HudMessagesTest.kt`: `state` encodes `view`, `time`, `heading` (null as JSON null) and `nav` (null, or the object with `next`, `action`, `exit`, `left`, `eta`, each nullable) per contracts/hud-link-v1.1.md; the Phase 1 fields are unchanged; `proto` stays 1
- [X] T005 Extend `…/companion/link/HudMessages.kt` (`StateMessage`, `FormattedNav`) so T004 passes (data-model.md FormattedNav.next, FormattedNav.action, FormattedNav.exit, FormattedNav.left, FormattedNav.eta)
- [X] T006 [P] Extend `tests/rapp/hudState.test.ts`:
  - `view` drives the display (`standby` shows "Standby" and no speed; `arrived` shows the arrive action and "Arrived");
  - `time` and `heading` pass through, with null heading shown as `--`;
  - `nav` items pass through, and null items are hidden;
  - a missing `view` means `basic` (Phase 1 compatibility);
  - staleness also blanks the nav fields and the heading (contracts/hud-link-v1.1.md → HUD-side rules).
- [X] T007 Extend `src/hud/hudState.ts` (pure, no SDK imports) so T006 passes
- [X] T008 [P] Write `…/companion-test/mode/ModeMachineTest.kt` covering every transition in data-model.md OperatingState (fields OperatingState.state, OperatingState.view, OperatingState.enteredMonoMs, OperatingState.trigger, OperatingState.hudPresent, OperatingState.hudAbsentSinceMonoMs, OperatingState.manual, OperatingState.arrivedUntilMonoMs):
  - `hudHello` → CRUISING / basic, or NAVIGATING if navigation is active;
  - disconnect shorter than 120 s → no change; `hudAbsentGrace` at 120 000 ms → IDLE / standby;
  - `manualOn` survives HUD absence; `manualOff` → IDLE;
  - `navStart` while IDLE stays IDLE;
  - `navArrived` → `arrived` for 5 000 ms then `basic`; `navEnd` → `basic` directly;
  - view changes within 500 ms merge to the latest;
  - `locationOn` is derived from `state != IDLE`.
- [X] T009 Implement `…/companion/mode/ModeMachine.kt` (pure, injected clock) so T008 passes (research R7; spec FR-006, FR-006a)
- [X] T010 Extend `…/companion/log/TestLog.kt`: record types `mode`, `nav`, `icon` (data-model.md Test-log additions), and add `title`, `text`, `subtext`, `road`, `destination`, `email` to the refused keys, alongside the existing position keys (FR-015, FR-019)
- [X] T011 Rework `…/companion/session/SessionController.kt` to be driven by `ModeMachine`:
  - a session is the time with location on;
  - `hello` gives `hudHello`, disconnect starts the grace timer, and the phone's Start/End become `manualOn`/`manualOff`;
  - the `state` message carries `view`;
  - `session ended` is replaced by `view: standby` (contracts/hud-link-v1.1.md);
  - update `…/companion-test/session/SessionControllerTest.kt` for the new triggers, keeping all Phase 1 speed, pacing and alert tests green.
- [X] T012 Wire `ModeMachine` into `…/companion/HudService.kt`: tick it every 250 ms for the grace and arrival timers, start and stop `LocationSource` from `locationOn`, show the mode in the ongoing notification, and log `mode` records in test mode

**Checkpoint**: modes switch on HUD presence; the HUD understands views.

---

## Phase 3: User Story 1 - Basic stats the moment I open the HUD (Priority: P1) 🎯 MVP

**Goal**: opening the HUD shows speed, time, phone battery and 8-point direction within 2 s.

**Independent Test**: quickstart V1 (and V9 outdoors for direction).

### Tests for User Story 1 ⚠️

- [X] T013 [P] [US1] Write `…/companion-test/location/HeadingTrackerTest.kt` (data-model.md HeadingTracker.label, HeadingTracker.lastBearingDeg; BasicStats.heading):
  - sector centres and edges, and the 5° hysteresis at a boundary;
  - no change below 1.4 m/s; ignores fixes without a bearing;
  - null when speed becomes unavailable.
- [X] T014 [P] [US1] Write `…/companion-test/format/TimeFormatTest.kt`: 24-hour gives `14:05`, 12-hour gives `2:05 PM` (data-model.md BasicStats.time)

### Implementation for User Story 1

- [X] T015 [P] [US1] Implement `…/companion/location/HeadingTracker.kt` so T013 passes (research R5)
- [X] T016 [P] [US1] Implement `…/companion/format/TimeFormat.kt` so T014 passes (research R6), taking the 12/24-hour flag as input so it stays pure
- [X] T017 [US1] Add `bearingDeg` and `hasBearing` to `LocationFix` in `…/companion/location/SpeedNormalizer.kt` and fill them in `…/companion/location/LocationSource.kt`; feed accepted fixes to `HeadingTracker`. Bearings never go into the test log; only the 8-point label does.
- [X] T018 [US1] Send `time` (`DateFormat.is24HourFormat`) and `heading` in every `state` from `…/companion/session/SessionController.kt`, counting a minute change or a heading change as a state change for pacing
- [X] T019 [US1] Basic layout in `src/hud/SpeedHudScene.ts` (research R9):
  - top line with time, SIM/TEST, heading (`--` when null) and the phone icon with battery;
  - large speed with unit in the centre;
  - text ≥ 18 px, no controls.
- [x] T020 [US1] Build, test (`npm run check`, `npm test`, `.\gradlew.bat testDebugUnitTest assembleDebug`), install, deploy the HUD (stop → push → restart) and run quickstart V1. Record SC-001 and SC-006 in `specs/003-app-state-machine/report/validation-report.md`. — Done 2026-12-18: 6 openings met (owner stopped after 5 repeats); HUD-time check left open.

**Checkpoint**: the MVP Basic view.

---

## Phase 4: User Story 2 - The navigation guide appears when I start a route (Priority: P2)

**Goal**: a Maps route switches the HUD to the Navigation view (speed left, arrow plus distance
right, distance left and ETA), with precedence over other apps and the lock screen, and "Arrived"
for 5 s at the end.

**Independent Test**: quickstart V2, V3, V4 and H3.

### Tests for User Story 2 ⚠️

- [X] T021 [P] [US2] Write `…/companion-test/notify/NavParserTest.kt` with Chinese and English fixtures in the Phase 0 formats (contracts/nav-parsing.md → Fields), using placeholder text instead of real road names:
  - title distances in every unit; empty title gives `NOW` (data-model.md NavItems.nextMetres);
  - exit `17 号出口` and `Exit 17A` give `17` / `17A` (NavItems.exit);
  - sub-text parts classified in any order: distance left (NavItems.leftMetres), ETA in `预计00:11到达`, `ETA 12:11 PM` and `00:11 ETA` (NavItems.eta), remaining time (NavItems.remainingMinutes);
  - the placeholder "正在启动导航…" gives null items;
  - an unparseable part gives null plus a `parseFailed` name;
  - the parser output contains no text other than the exit number.
- [X] T022 [P] [US2] Write `…/companion-test/format/DistanceFormatTest.kt`: every row of contracts/nav-parsing.md → Distance formatting for mph and km/h, and `NOW` gives `now` (data-model.md FormattedNav.next, FormattedNav.left)
- [X] T023 [P] [US2] Write `…/companion-test/notify/ManeuverTableTest.kt`: loads the asset JSON; the 10 Phase 0 hashes map to their ids; an unknown hash gives `unknown` (data-model.md NavItems.action, ManeuverId)
- [X] T024 [P] [US2] Write `…/companion-test/nav/NavSessionTest.kt` (data-model.md NavSession.active, NavSession.startedMonoMs, NavSession.items, NavSession.lastUpdateMonoMs, NavSession.lastAction, NavSession.lastLeftMetres):
  - start on the first route notification, update on each later one, end on removal;
  - arrival when the last action is an arrive icon or distance left ≤ 50 m;
  - other Maps notifications are ignored.

### Implementation for User Story 2

- [X] T025 [P] [US2] Implement `…/companion/notify/NavParser.kt` (pure; input is a map of the three extras as strings) so T021 passes (research R2)
- [X] T026 [P] [US2] Implement `…/companion/format/DistanceFormat.kt` so T022 passes (research R4)
- [X] T027 [P] [US2] Implement `…/companion/notify/ManeuverTable.kt` (parses the asset JSON given as a string) so T023 passes (research R3)
- [X] T028 [P] [US2] Implement `…/companion/nav/NavSession.kt` so T024 passes (research R1, R7)
- [X] T029 [US2] Implement `…/companion/notify/NavProvider.kt` (interface: package name, `isRouteNotification`, `parse`) and `GoogleMapsProvider` (contracts/nav-parsing.md → Detection) for constitution §4.6
- [X] T030 [US2] Implement `…/companion/notify/MapsNotificationListener.kt`:
  - for Maps notifications only, check `GoogleMapsProvider`;
  - hash the large icon (bitmap → PNG → SHA-256, as the Phase 0 probe did);
  - parse into NavItems and hand the result to `HudService`.

  It never stores, logs or forwards notification text. In test mode it logs `nav` and `icon` records and saves unknown icon PNGs to `testlogs/icons/` (research R3).
- [X] T031 [US2] Connect navigation in `…/companion/HudService.kt` and `…/companion/session/SessionController.kt`:
  - `NavSession` start, update and end become ModeMachine `navStart`, `navArrived` and `navEnd`;
  - NavItems are formatted with `DistanceFormat` and `TimeFormat` into `nav`;
  - a nav change counts as a state change for pacing (FR-010d).
- [X] T032 [P] [US2] Write `src/hud/maneuverArrows.ts`:
  - a stroked arrow (≥ 2 px, no fill, `Custom` + `PathBuilder`) for every ManeuverId in data-model.md;
  - the neutral diamond for `unknown`;
  - the arrive icon for `arrive-*` / `destination-ahead`;
  - drawn from one bound value so a single `Custom` node redraws.
- [X] T033 [US2] Navigation and Arrived layouts in `src/hud/SpeedHudScene.ts` (research R9):
  - speed on the left and arrow plus `next` on the right at the same size, with the exit by the arrow;
  - bottom line with `left` and `eta`, and the top line kept;
  - "Arrived" view; nulls hidden.
- [X] T034 [US2] Notification access in `…/companion/MainActivity.kt`: status (allowed / missing), a button opening `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`, and the HUD staying in the Basic view without it (FR-014)
- [ ] T035 [US2] Build, install and deploy; run quickstart H3, V2, V3 and V4 with simulated drives, and record SC-002, SC-003, SC-009 and SC-010 and the arrival results in `specs/003-app-state-machine/report/validation-report.md`

**Checkpoint**: full navigation guide.

---

## Phase 5: User Story 3 - The phone rests when the HUD is closed (Priority: P3)

**Goal**: Standby 120 s after the HUD goes away, location off; straight back on reopening.

**Independent Test**: quickstart V5.

- [X] T036 [US3] Standby view in `src/hud/SpeedHudScene.ts` (small "Standby", no driving info; FR-018) and the manual "speed on/off" switch in `…/companion/MainActivity.kt` replacing Start/End session (data-model.md OperatingState.manual)
- [ ] T037 [US3] Run quickstart V5 (close the HUD in the Basic view and during navigation; reopen) and record SC-007 in `specs/003-app-state-machine/report/validation-report.md`

**Checkpoint**: battery-friendly Standby.

---

## Phase 6: User Story 4 - Know the switching is reliable (Priority: P4)

- [X] T038 [P] [US4] Extend `tools/analyze-speed.mjs`:
  - mode transition table with trigger-to-state latency (from `mode` records and the `nav` `postMono` → first `state` with the new view → `ack`);
  - share of nav updates reaching the HUD within 2 s;
  - unknown icon count;
  - a privacy scan of the log (coordinate-like numbers, address words, emails).

  Extend `--self-check` with fixtures for each (SC-001, SC-002, SC-008).
- [ ] T039 [US4] Run quickstart V6 (30-minute no-unwanted-transition session) and V7 (privacy audit of all Phase 2 logs). Record SC-004 and SC-008.
- [ ] T040 [US4] (Owner 2026-12-18: on real drives; `tools/icons.mjs` added) Run quickstart V8: simulated drives that add maneuvers to `android/app/src/main/assets/maneuver-icons.json`, confirmed on the phone screen. Record the table growth and SC-010.
- [ ] T041 [US4] Run quickstart V9 (direction outdoors, on foot or with a separate driver) and record SC-005

---

## Phase 7: Polish & Cross-Cutting

- [X] T042 [P] Update `README.md` for Phase 2 (views, notification access, the icon table and how to extend it)
- [ ] T043 Privacy check before each commit: no logs, icons, routes, keystores or videos staged; no coordinates, addresses or notification text in any changed file (FR-015)
- [ ] T044 Final check of `specs/003-app-state-machine/report/validation-report.md`: every SC-001–SC-010 has a result, verdict and test conditions; then mark finished tasks `[X]`

**Added 2026-12-18 after V2 (owner decisions, spec Clarifications Session 2026-12-18)**

- [X] T045 [US2] Arrival while Maps keeps a frozen notification up (spec FR-006a; data-model.md NavSession.heldArrived): `NavSession.tick()` (arrive or destination icon, ≤ 100 m left, no update for 5 s), ignored reposts, resume on new items, quiet removal; `HudService` checks it every tick and logs `nav` `end` with `frozen: true`; tests in `NavSessionTest`
- [X] T046 [US1] Units section in the phone app (spec FR-010b; data-model.md Settings.nextUnit, Settings.leftUnit): `core/DistanceUnit.kt`, `Settings`, `DistanceFormat` by distance unit, `MainActivity` per-item choices, `HudService.ACTION_UNITS_CHANGED`, debug `distance-unit` command in `tools/companion-adb.mjs`, units in run-start conditions; tests in `DistanceFormatTest`
- [X] T048 [US2] After V3: frozen arrival also needs the car stopped 5 s (`NavSession.tick(now, stoppedMs)`, `HudService.lastMovingMono`), and Maps' transient 0 m posts from > 200 m are ignored; tests in `NavSessionTest`
- [X] T047 [US2] Rerun quickstart V4 step 1 with the frozen-notification rule on a simulated drive and record it in `specs/003-app-state-machine/report/validation-report.md`

---

## Dependencies & Execution Order

- **Setup → Foundational → US1 (MVP) → US2 → US3 → US4 → Polish.**
- **US2** depends on Foundational (T004–T012) and on US1's top line (T019).
- **US3** depends on Foundational only: the mode machine already does Standby, and US3 adds the
  view and the manual switch.
- **US4** runs after US1–US3; T038 can start any time after T009.

### Parallel opportunities

- Setup: T002 and T003.
- Foundational: T004, T006 and T008 together, then T005, T007 and T009.
- US1: T013 and T014, then T015 and T016.
- US2: tests T021–T024 together, then implementations T025–T028 together; T032 alongside the phone
  work.
- US4: T038 early.

## Parallel Example: User Story 2

```text
Task: "NavParserTest in android/app/src/test/java/dev/googlemaphud/companion/notify/NavParserTest.kt"
Task: "DistanceFormatTest in android/app/src/test/java/dev/googlemaphud/companion/format/DistanceFormatTest.kt"
Task: "ManeuverTableTest in android/app/src/test/java/dev/googlemaphud/companion/notify/ManeuverTableTest.kt"
Task: "NavSessionTest in android/app/src/test/java/dev/googlemaphud/companion/nav/NavSessionTest.kt"
Task: "maneuverArrows in src/hud/maneuverArrows.ts"
```

## Implementation Strategy

1. **MVP**: Setup, Foundational and US1. The HUD opens straight into basic stats; check with V1.
2. **US2**: the navigation guide, the biggest increment; check on the bench with simulated drives.
3. **US3**: Standby and the manual switch.
4. **US4**: reliability, privacy and the icon table, then Polish.

## Notes

- Hardware tasks (T020, T035, T037, T039–T041) need the owner and the devices. Navigation is
  validated with simulated drives; on-road checks need a separate driver.
- Deploy HUD changes with stop → push → restart (Phase 1 finding).
- Commit after each phase, on branch `003-app-state-machine`.
