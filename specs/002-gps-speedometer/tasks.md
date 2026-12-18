---
description: "Task list for Phase 1 — GPS Speedometer"
---

# Tasks: Phase 1 — GPS Speedometer

**Input**: Design documents from `specs/002-gps-speedometer/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/hud-link.md](contracts/hud-link.md),
[contracts/session-records.md](contracts/session-records.md), [quickstart.md](quickstart.md)

**Tests**: Included. The plan's testing stack (plan.md → Technical Context → Testing) requires
Kotlin JVM unit tests for the pure phone-side logic and `node --test` for the HUD's pure state
module. Write each test task before its implementation task and see it fail first. Hardware
validation follows quickstart.md.

**Organization**: Tasks are grouped by user story, so each story can be built and checked on its
own.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependency on an unfinished task)
- **[Story]**: The user story the task belongs to (US1–US4)
- Paths are relative to the repository root. `…/companion/` means
  `android/app/src/main/java/dev/googlemaphud/companion/`, and `…/companion-test/` means
  `android/app/src/test/java/dev/googlemaphud/companion/`.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Create the companion project and prepare the rapp and the repo.

- [X] T001 Create the companion Gradle project `android/` (`settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, Gradle wrapper copied from `android-probe/`) and `android/app/build.gradle.kts` with applicationId and namespace `dev.googlemaphud.companion`, minSdk 26, targetSdk 34, JVM 17, dependencies AndroidX core-ktx and appcompat, `org.java-websocket:Java-WebSocket:1.5.7`, test dependency JUnit 4, no Google Play Services (plan.md Technical Context; constitution §3.3)
- [X] T002 [P] Add the companion's git-ignore entries to `.gitignore`: `android/.gradle/`, `android/**/build/`, `android/local.properties`, `android/keystore.properties`, `android/*.iml`, and confirm `probe-data/` still covers `probe-data/phase1/` (spec FR-024)
- [X] T003 [P] Create `android/app/src/main/AndroidManifest.xml`. Permissions: INTERNET, ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, ACCESS_BACKGROUND_LOCATION, FOREGROUND_SERVICE, FOREGROUND_SERVICE_LOCATION, FOREGROUND_SERVICE_DATA_SYNC, POST_NOTIFICATIONS, RECEIVE_BOOT_COMPLETED, VIBRATE. Declare `MainActivity` (launcher), `HudService` (`foregroundServiceType="location|dataSync"`, not exported) and `BootReceiver` (research R4)
- [X] T004 [P] Update the rapp project: in `manifest.json` set `"permissions": ["network"]` (drop `location`, contracts/hud-link.md → Endpoint) and keep `"networkHosts": ["127.0.0.1"]` and `"scenes": {"glasses": "always"}`; in `package.json` add the script `"test": "node --test tests/rapp/"`
- [X] T005 [P] Write `tools/build-release.mjs`. It copies `manifest.json` and `res/strings/*.json`, sets package `dev.googlemaphud.rayneoio.release` and display name "GoogleMapHUD-release", runs `npx --no-install rapp build --mode release`, and always restores the originals in a `finally` block, even on failure (research R10, spec FR-019). It never reads or prints the signing passphrase.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: The link on both ends, shared value types, the foreground service skeleton and the
test tooling. Every story needs them.

**⚠️ CRITICAL**: No user story work starts until this phase is complete.

- [X] T006 [P] Create `…/companion/core/Clock.kt` (an interface with `monoMs()` and `wallIso()`, a system implementation and a fake for tests) and `…/companion/settings/Settings.kt` (SharedPreferences-backed `unit`, `testMode`, `startAtBoot` with defaults per data-model.md Settings.unit, Settings.testMode, Settings.startAtBoot)
- [X] T007 [P] Write `…/companion-test/link/HudMessagesTest.kt`. It round-trips every message in contracts/hud-link.md (`hello`, `state`, `session`, `ack`, `cmd`), checks unknown fields are ignored, and checks a message missing a required field is rejected. `speed.value: null` must serialize as JSON `null` (data-model.md SpeedState.value).
- [X] T008 Implement `…/companion/link/HudMessages.kt` (org.json, `proto: 1`) so T007 passes (contracts/hud-link.md → Messages)
- [X] T009 Implement `…/companion/link/HudLinkServer.kt`, adapted from `android-probe/…/link/LinkServer.kt` and `LinkHub.kt`. It binds to **127.0.0.1** only, port 8765, path `/hud`. A new connection replaces the old one. It parses incoming messages with `HudMessages` and calls back `onHello`, `onAck(seq, ackMono)`, `onCmd`, `onClose`, and has a `send(state|session)` method (contracts/hud-link.md → Endpoint; research R7; spec FR-013).
- [X] T010 Implement `…/companion/log/TestLog.kt`, adapted from `android-probe/…/log/JsonlLog.kt`. It writes JSONL to `getExternalFilesDir("testlogs")/<sessionId>.jsonl`, with one method per record type in contracts/session-records.md §2. No method accepts latitude, longitude, altitude or bearing (spec FR-024, FR-024b). It does nothing when the session's data-model.md SpeedometerSession.testMode is false.
- [X] T011 Implement the `…/companion/HudService.kt` skeleton: a foreground service with **waiting** mode (ongoing notification "Waiting for HUD", `HudLinkServer` running, location off) and **session** mode (notification "Speedometer running"). Mode switches are driven by a `SessionController` (built in US1). It is started from `MainActivity` (research R4; data-model.md SpeedometerSession states).
- [X] T012 [P] Write `tests/rapp/hudState.test.ts` (node --test) for the pure HUD state:
  - applying a `state` updates the display;
  - a `seq` ≤ the last applied one is ignored;
  - no `state` for 3000 ms shows `--` (spec FR-012);
  - `value: null` shows `--`, and `0` shows `0` (data-model.md SpeedState.value);
  - unit labels `mph` and `km/h` (SpeedState.unit);
  - battery marker hidden when `phonePct` is null, and low style below 20 (data-model.md BatteryLevel.phonePct);
  - `SIM` and `TEST` markers;
  - a `session ended` message switches to the ended view;
  - no connection within 5 s shows "Open the phone app".
- [X] T013 [P] Implement `src/hud/hudState.ts`, with no SDK imports, so T012 passes (contracts/hud-link.md → HUD-side rules)
- [X] T014 [P] Implement `src/hud/hudLink.ts`, adapted from `src/probe/linkClient.ts`. It is a WebSocket client to `ws://127.0.0.1:8765/hud` with back-off 0.5 s, 1 s, 2 s, then every 2 s. It sends `hello` on every connect (`proto: 1`, `build` from `src/probe/buildStamp.ts` moved to `src/hud/buildStamp.ts`, `reason: open|reconnect`), acks every applied `state` with `visible` from `appContext.isSceneVisible('glasses')`, and exposes `sendCmd()` (contracts/hud-link.md).
- [X] T015 [P] Copy the simulated-drive tool into the debug source set: `android/app/src/debug/java/dev/googlemaphud/companion/debug/MockRoute.kt` from `android-probe/…/mock/MockRoute.kt` (GPS test provider only, Phase 0 C06), plus `debug/AdbControlActivity.kt` (permission `DUMP`; commands `status`, `mock-start <route>`, `mock-stop`, `session-start`, `session-end`, `test-mode on|off`) and a debug manifest that declares them (research R10; quickstart V1 step 5)

**Checkpoint**: The link works end to end and the HUD and service skeletons exist. User stories
can start.

---

## Phase 3: User Story 1 - See my current speed on the glasses (Priority: P1) 🎯 MVP

**Goal**: Opening the HUD starts a session. The HUD shows the current GPS speed (mph by
default), `0` at a stop, `--` when unavailable, a phone-battery marker, and a Confirm menu to
switch units or end the session.

**Independent Test**: quickstart H1, V1, and V2 steps 1–2. Open the HUD, which starts a session
in 1 action. See speed next to a reference outdoors, `0` when stopped, `--` when the phone is
shielded or indoors. Toggle units from the HUD and from the phone.

### Tests for User Story 1 ⚠️

- [X] T016 [P] [US1] Write `…/companion-test/location/SpeedNormalizerTest.kt` covering:
  - validity: each rejection reason, checked in order (data-model.md LocationFix validity table; fields LocationFix.provider, LocationFix.satellites, LocationFix.speedMps, LocationFix.accuracyM, LocationFix.speedAccuracyMps), including the Phase 0 QUICKGPS case (0 satellites, accuracy 30, speed 0, `hasSpeed` true), which must give `noSatellites` and never `0`;
  - expiry: unavailable after 3000 ms (data-model.md SpeedState.value, SpeedState.newestFixMonoMs);
  - standstill: `0` at once below 0.83 m/s, not held back by smoothing;
  - smoothing: the mean over a 2000 ms window, cleared after unavailable;
  - mph and km/h rounding, half-up;
  - `simulated` propagation (data-model.md LocationFix.simulated → SpeedState.simulated);
  - the implausible-jump rule.
- [X] T017 [P] [US1] Write `…/companion-test/session/SessionControllerTest.kt` for the session state transitions in data-model.md SpeedometerSession:
  - `hello` while waiting starts the session with SpeedometerSession.startedBy = `hud`, and the phone Start gives `phone`;
  - `cmd end reason:menu` sets SpeedometerSession.endedBy = `hud-menu`;
  - `cmd end reason:dispose` is honoured only when the dispose flag is on;
  - stops, GPS loss and HUD close never end the session (spec FR-003);
  - `cmd setUnit` updates SpeedometerSession.unit and Settings.unit (data-model.md);
  - SpeedometerSession.sessionId follows its format;
  - a second `hello` joins the running session.
- [X] T018 [P] [US1] Write `…/companion-test/battery/BatteryMonitorTest.kt`: data-model.md BatteryLevel.phonePct is reported as null when BatteryLevel.phoneReadMonoMs is more than 300 000 ms old or unreadable, and BatteryLevel.glassesPct is always null (research R1)
- [X] T019 [P] [US1] Write `…/companion-test/link/StatePacerTest.kt`: a send on every change to `speed`, `simulated`, `testMode` or `battery`, a heartbeat at least every 1000 ms, never more than 2 sends per second, and a change inside a 500 ms window held to the window's end (contracts/hud-link.md → `state` pacing; spec FR-010)

### Implementation for User Story 1

- [X] T020 [P] [US1] Implement `…/companion/location/SpeedNormalizer.kt` (pure, injected clock) so T016 passes: validity per data-model.md LocationFix validity table, and the SpeedState computation per data-model.md SpeedState.value / SpeedState.unit / SpeedState.simulated / SpeedState.newestFixMonoMs (research R5, R6; spec FR-006–FR-008a)
- [X] T021 [P] [US1] Implement `…/companion/location/LocationSource.kt`, adapted from `android-probe/…/location/LocationProbe.kt`:
  - `requestLocationUpdates(GPS_PROVIDER, 500 ms, 0 m)` plus a `GnssStatus` callback, started and stopped with the session (research R5; spec FR-004, FR-005);
  - maps each `Location` to data-model.md LocationFix, filling LocationFix.fixMonoMs from `elapsedRealtimeNanos`, LocationFix.satellites from the `satellites` extra or else the latest used-in-fix count ≤ 2 s old, and LocationFix.simulated from `isMock` / `isFromMockProvider`;
  - logs `fix` and `gnss` records to `TestLog` without coordinates.
- [X] T022 [P] [US1] Implement `…/companion/battery/BatteryMonitor.kt` so T018 passes. It reads the sticky `ACTION_BATTERY_CHANGED` every 60 s and on each broadcast, and logs `battery` records (data-model.md BatteryLevel; spec FR-015a).
- [X] T023 [P] [US1] Implement `…/companion/link/StatePacer.kt` (pure) so T019 passes
- [X] T024 [US1] Implement `…/companion/session/SessionController.kt` so T017 passes:
  - owns the session lifecycle (data-model.md SpeedometerSession.sessionId, SpeedometerSession.startedAt, SpeedometerSession.endedAt, SpeedometerSession.startedBy, SpeedometerSession.endedBy, SpeedometerSession.unit, SpeedometerSession.testMode, and SpeedometerSession.link, which holds the HUD link state);
  - handles `hello` and `cmd` from `HudLinkServer`;
  - starts and stops `LocationSource`;
  - feeds fixes to `SpeedNormalizer` on every accepted fix and on a 250 ms tick;
  - builds `state` messages through `StatePacer`, including `battery` from `BatteryMonitor`;
  - sends `session ended` at the end;
  - writes `run-start`, `state`, `ack`, `cmd` and `run-end` test-log records;
  - keeps the dispose flag (`DISPOSE_ENDS_SESSION`, default true until hardware check H2 decides it).
- [X] T025 [US1] Wire `SessionController` into `…/companion/HudService.kt`: the mode switch between waiting and session, an immediate `state` after every `hello`, and the notification text per mode (data-model.md SpeedometerSession states; spec FR-001)
- [X] T026 [US1] Implement `src/hud/SpeedHudScene.ts` on the 540 × 220 canvas, `#44FF66` on black, text ≥ 18 px, no animations (spec FR-014, FR-015; plan Constraints):
  - a large speed number or `--`, and the unit label;
  - a small phone-battery marker (top right, low style below 20%);
  - `SIM` and `TEST` markers (top left);
  - "Session ended — Confirm to start" and "Open the phone app" views, all driven by `hudState.ts`.
- [X] T027 [US1] Add the Confirm menu to `src/hud/SpeedHudScene.ts`. A focusable full-screen root opens a menu with "mph / km/h" (sends `cmd setUnit`) and "End session" (sends `cmd end reason:menu`). It closes after 5 s idle or after a choice. In the ended view, Confirm sends `cmd start`. (research R2; spec FR-009a; contracts/hud-link.md `cmd`.) Final (owner decision after H1): no HUD controls for now; unit in the phone app, end from the phone (research R2).
- [X] T028 [US1] Replace the probe entry point: `src/main.ts` runs `SpeedHudScene` with `hudLink` and `hudState`; delete `src/probe/` (kept in git history, commit `39424d8`) after moving `buildStamp.ts` to `src/hud/` with stamp `p1-hud-0.1.0`
- [X] T029 [US1] Implement `…/companion/MainActivity.kt` (minimal for US1):
  - permission requests for fine location and notifications;
  - a Start/End session button (data-model.md SpeedometerSession.startedBy = `phone`, SpeedometerSession.endedBy = `phone`);
  - an mph/km/h toggle writing data-model.md Settings.unit and pushing it to a running session within 2 s (spec FR-009a);
  - a test-mode switch (data-model.md Settings.testMode, visibly marked while on, spec FR-024b);
  - starting `HudService`.
- [X] T030 [US1] Build and run the hardware checks: `npm run check`, `npm test`, `cd android; .\gradlew.bat testDebugUnitTest assembleDebug`, install the APK, run the dev HUD. Run quickstart H1, V1 (steps 1–5) and V2 (steps 1–2), and record the results in `specs/002-gps-speedometer/report/validation-report.md`. — Done 2026-12-17: H1, V1 and V2 steps 1 and 3 on the bench; V2 step 2 (tin) not done, V3 accepted instead (owner).

**Checkpoint**: The MVP. Speed on the glasses, started by opening the HUD, with units,
battery and the unavailable state working.

---

## Phase 4: User Story 2 - Keep the speedometer running while I use the phone (Priority: P2)

**Goal**: Speed keeps updating with Google Maps or another app in front and with the phone
locked. The ongoing notification shows the session and can end it.

**Independent Test**: quickstart V2 step 3 and V3. Run a session outdoors with Maps in front,
then the phone locked for 15 minutes. Force-stop the companion and see the HUD go to `--`.

### Implementation for User Story 2

- [X] T031 [US2] Add an **End** action to the session-mode notification in `…/companion/HudService.kt`, ending the session with data-model.md SpeedometerSession.endedBy = `phone`, and make it the one ongoing indicator (spec FR-002; US2 scenario 3)
- [X] T032 [P] [US2] Implement `…/companion/BootReceiver.kt`: on `BOOT_COMPLETED`, start `HudService` in waiting mode when data-model.md Settings.startAtBoot is true (research R4)
- [X] T033 [US2] Extend `…/companion/MainActivity.kt` for background operation (spec FR-016; Edge Cases "Location permission withdrawn"):
  - the "Allow all the time" location step (ACCESS_BACKGROUND_LOCATION) with an explanation;
  - the start-at-boot switch (data-model.md Settings.startAtBoot);
  - a HarmonyOS settings panel naming the exact settings to allow (launch management: auto-launch, launch by other apps, background activity) with a button to open the system app-launch page;
  - a warning when location or notification permission is missing.
- [X] T034 [US2] Handle location being off or permission withdrawn during a session in `…/companion/session/SessionController.kt` and `…/companion/HudService.kt`: keep the session, show speed as unavailable (data-model.md SpeedState.value = null), and change the notification text to say why (spec Edge Cases)
- [X] T035 [P] [US2] Log `screen` (screen on/off broadcasts) and `foreground` (companion in front or not, with no other app names) records in `…/companion/HudService.kt` through `TestLog` (contracts/session-records.md §2) for SC-005 and SC-006
- [X] T036 [US2] Run quickstart V2 step 3 and V3 (outdoors on foot or by bicycle: background 15 min, locked 15 min, a stop of at least 5 min) and record SC-004 and SC-006 (closes C07) in `specs/002-gps-speedometer/report/validation-report.md` — Done 2026-12-17 by owner decision: partial V3 run accepted; SC-006 not met near buildings (environmental).

**Checkpoint**: The speedometer survives Maps in front and the phone locked. C07 is closed.

---

## Phase 5: User Story 3 - Recover after the glasses disconnect (Priority: P3)

**Goal**: On a disconnection the session keeps running. The phone plays one sound with
vibration and shows a notification that clears itself. Reopening the HUD brings speed back
within 5 s.

**Independent Test**: quickstart H2 and V6. Turn Bluetooth off for 30 s with a session running,
see the alert within 10 s, reopen the HUD and see speed within 5 s with the same session.

### Tests for User Story 3 ⚠️

- [X] T037 [P] [US3] Write `…/companion-test/link/LinkMonitorTest.kt` for the rules in data-model.md HudLinkState (data-model.md HudLinkState.connected, HudLinkState.lastAckMonoMs, HudLinkState.disconnectedSinceMonoMs, HudLinkState.alerted, HudLinkState.disconnectCount, HudLinkState.hudBuild):
  - disconnected on socket close or no ack for 5000 ms;
  - an alert exactly once after 5000 ms disconnected, and none for a blip shorter than 5000 ms;
  - reconnect clears the alert and resets `alerted`;
  - `disconnectCount` increments only while running.

### Implementation for User Story 3

- [X] T038 [P] [US3] Implement `…/companion/link/LinkMonitor.kt` (pure, injected clock) so T037 passes
- [X] T039 [P] [US3] Implement `…/companion/alert/DisconnectNotifier.kt`: a high-importance notification channel with a short alert sound and vibration, `setOnlyAlertOnce(true)`, the text "HUD disconnected — reopen when stopped", no action required, and `cancel()` on reconnect (spec FR-017; research R7)
- [X] T040 [US3] Wire `LinkMonitor` and `DisconnectNotifier` into `…/companion/session/SessionController.kt` and `…/companion/HudService.kt`. Keep location and the session running while disconnected (spec FR-003). Log `link` records (`close`, `ackTimeout`, `alert`, `alertCleared`). On `hello` with `reason: reconnect`, send `state` immediately (spec FR-018).
- [X] T041 [US3] Add the best-effort exit signal in `src/hud/SpeedHudScene.ts`: the root UI's `.onDispose()` sends `cmd end reason:dispose` if the link is open (research R3) — Reopened 2026-12-17: removed while bisecting a Host error (build 1 crashed with a Stack root plus `.onDispose`); re-add alone and verify with H2. Done in HUD b8 (no Host error on its own).
- [X] T042 [US3] Run quickstart H2. Set `DISPOSE_ENDS_SESSION` in `…/companion/session/SessionController.kt` from the result: false if a Bluetooth drop also sends `dispose`. Record the outcome, and any "Host exit gives a disconnection alert" limitation, in `specs/002-gps-speedometer/report/validation-report.md`. — Done 2026-12-17: `.onDispose()` never reaches the phone (✕ close, dev restart, Bluetooth drop); flag kept true; limitation recorded.
- [X] T043 [US3] Run quickstart V6 (3 repeats) and record SC-008 in `specs/002-gps-speedometer/report/validation-report.md` — Done 2026-12-17: alert 3/3 within 10 s; recovery measured once (1.3 s); more reopen repeats skipped by owner decision.

**Checkpoint**: Disconnections are handled as the amended constitution §5.3 requires.

---

## Phase 6: User Story 4 - Know the speedometer works outdoors and how much battery it uses (Priority: P4)

**Goal**: Measured accuracy, delay, steadiness, battery and the Google Maps comparison on real
hardware, written up with test conditions.

**Independent Test**: quickstart V4, V5 and V7 produce `report/validation-report.md` with every
success criterion and its test conditions.

### Implementation for User Story 4

- [X] T044 [US4] Add a test-mode panel to `…/companion/MainActivity.kt` for travel mode (stationary / on foot / bicycle / passenger) and "separate driver" yes/no. `SessionController` writes them into the `run-start` record's `conditions` together with phone, OS, Host, SDK, HUD build and companion version (contracts/session-records.md §2; data-model.md ValidationResult.conditions; spec FR-020, FR-021).
- [X] T045 [P] [US4] Write `tools/analyze-speed.mjs` (Node built-ins only), importing `redact()` from `tools/analyze-probe.mjs`. It reads a test log and an optional `--reference` CSV (contracts/session-records.md, "Reference samples") and computes: — Done: notes are not passed through `redact()` (it mangles the script's own wording); output holds no log free text.
  - fix rate per screen/foreground period (SC-006);
  - refresh rate and fix-to-display p95 = `fixAgeMs` + ack round trip ÷ 2 (SC-002);
  - step changes and response time (SC-002a);
  - time to `--` after the last accepted fix (SC-003);
  - time to `0` after stops (SC-004);
  - HUD vs reference and Maps vs reference (share within ±3 km/h, median difference; SC-001, SC-011);
  - phone battery points per hour (SC-007).

  Output is one row per data-model.md ValidationResult (ValidationResult.runId, ValidationResult.criterion, ValidationResult.value, ValidationResult.sampleCount, ValidationResult.verdict). Include a `--self-check` mode on a small hand-made log with known answers.
- [X] T046 [P] [US4] Adapt `tools/probe-run.mjs` to drive the companion's debug adb commands (`session-start`, `session-end`, `test-mode`, `mock-start`, `mock-stop`) and pull `testlogs/` into `probe-data/phase1/`. Keep the Phase 0 procedures working. — Done differently: new `tools/companion-adb.mjs` drives the companion; `probe-run.mjs` left unchanged so Phase 0 still works.
- [X] T047 [US4] Run quickstart V4 (passenger drive with a **separate driver**, reference video, Google Maps speedometer on). Write the reference CSV and run `analyze-speed.mjs`. Record SC-001, SC-002, SC-002a and SC-011 in `specs/002-gps-speedometer/report/validation-report.md`. — Done 2026-12-17 qualitatively: owner compared with the car speedometer, 1–2 s lag accepted; SC-001/SC-011 not measured.
- [ ] T048 [US4] Run quickstart V5 (60 minutes with the HUD worn, phone not charging, Maps in front ≥ 20 min, locked ≥ 15 min) plus a 60-minute waiting-mode drain. Record SC-005 and SC-007 (closes C11), and SC-010 from V1, in `specs/002-gps-speedometer/report/validation-report.md`. — Deferred 2026-12-17 (owner): run after the full function is delivered.
- [X] T049 [US4] Build the release HUD with `node tools/build-release.mjs`, import it, and run quickstart V7. Record the build stamp and results in `specs/002-gps-speedometer/report/validation-report.md` (spec FR-019). — Done 2026-12-17: release HUD 0.2.0+2 imported and connected; version bump needed for each import; V6 not repeated on it (owner decision).

**Checkpoint**: Every success criterion has a recorded result with its test conditions.

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Normal-use records, documentation, privacy and the final consistency check.

- [X] T050 [P] Write `…/companion-test/session/SessionSummaryStoreTest.kt`. It checks the summary fields from data-model.md SessionSummary (SessionSummary.sessionId, SessionSummary.startedAt, SessionSummary.endedAt, SessionSummary.startedBy, SessionSummary.endedBy copied from the session, SessionSummary.durationS, SessionSummary.disconnectCount, SessionSummary.unavailableS, SessionSummary.phoneBatteryStartPct, SessionSummary.phoneBatteryEndPct, SessionSummary.glassesBatteryStartPct and SessionSummary.glassesBatteryEndPct always null). It also checks: the newest-first order, that the newest 100 are kept, that clear removes all, and that no field holds a position.
- [X] T051 Implement `…/companion/session/SessionSummaryStore.kt` (`files/sessions.json`, contracts/session-records.md §1) so T050 passes. Have `SessionController` write a summary when every session ends, and add a summaries list with a Clear button to `…/companion/MainActivity.kt` (spec FR-024a).
- [X] T052 [P] Update `README.md` with the Phase 1 layout (`src/hud/`, `android/`), the build and install commands, and a link to quickstart.md
- [X] T053 Privacy check (spec FR-024): — Done 2026-12-17 on the uncommitted Phase 1 work; repeat before each commit.
  - `git check-ignore -v probe-data/phase1 android/keystore.properties` passes;
  - no staged file contains coordinates, addresses, emails or device serials;
  - `TestLog` has no position fields;
  - the validation report uses only redacted text.
- [X] T054 Final check of `specs/002-gps-speedometer/report/validation-report.md`: every SC-001–SC-011 has a result, verdict and test conditions (spec FR-020), and the C07 and C11 outcomes are copied into the "Risks tracked for later phases" list of the Phase 0 report. Then mark finished tasks `[X]` in this file. — Done 2026-12-17: summary table in the report; SC-005, SC-007 and SC-011 deferred, SC-006 accepted by owner.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: no dependencies.
- **Foundational (Phase 2)**: depends on Setup. It blocks all user stories.
- **US1 (Phase 3)**: depends on Foundational. It is the MVP.
- **US2 (Phase 4)**: depends on US1's `SessionController`, `HudService` wiring and `MainActivity` (T024, T025, T029), which it extends.
- **US3 (Phase 5)**: depends on US1's `SessionController` and `SpeedHudScene` (T024, T026). It is independent of US2.
- **US4 (Phase 6)**: validation. It depends on US1–US3 being built. T045 and T046 can start any time after Foundational.
- **Polish (Phase 7)**: T050 and T051 can follow US1. T052–T054 come last.

### Within Each User Story

- Test tasks before their implementation tasks; see them fail first.
- Pure logic (normalizer, pacer, monitor) before service wiring.
- Wiring before hardware checks.

### Parallel Opportunities

- Setup: T002–T005 together after T001.
- Foundational: T006, T007, T012, T014 and T015 together; then T008 → T009; T013 after T012.
- US1: tests T016–T019 together; then T020–T023 together; then T024 → T025; T026 → T027 → T028 can run alongside the phone-side tasks; T029 alongside T026.
- US2: T032 and T035 alongside T031 and T033.
- US3: T038 and T039 together after T037; T041 alongside T040.
- US4: T045 and T046 together, early.

---

## Parallel Example: User Story 1

```text
# Tests together:
Task: "SpeedNormalizerTest in android/app/src/test/java/dev/googlemaphud/companion/location/SpeedNormalizerTest.kt"
Task: "SessionControllerTest in android/app/src/test/java/dev/googlemaphud/companion/session/SessionControllerTest.kt"
Task: "BatteryMonitorTest in android/app/src/test/java/dev/googlemaphud/companion/battery/BatteryMonitorTest.kt"
Task: "StatePacerTest in android/app/src/test/java/dev/googlemaphud/companion/link/StatePacerTest.kt"

# Pure implementations together:
Task: "SpeedNormalizer in …/companion/location/SpeedNormalizer.kt"
Task: "LocationSource in …/companion/location/LocationSource.kt"
Task: "BatteryMonitor in …/companion/battery/BatteryMonitor.kt"
Task: "StatePacer in …/companion/link/StatePacer.kt"

# HUD side, alongside the phone side:
Task: "SpeedHudScene in src/hud/SpeedHudScene.ts"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Phase 1 Setup, then Phase 2 Foundational.
2. Phase 3 US1.
3. **Stop and validate**: quickstart H1, V1 and V2 steps 1–2 on the glasses.
4. Show it working: speed on the HUD from opening it, with units and battery.

### Incremental Delivery

1. Setup + Foundational: the link works.
2. US1: the speedometer (MVP).
3. US2: survives Maps in front and the lock (closes C07).
4. US3: disconnection handling (amended §5.3).
5. US4: full validation report (closes C11, Google Maps comparison).
6. Polish: summaries, README, privacy and consistency checks.

---

## Notes

- `[P]` = different files, no dependency on unfinished tasks.
- Hardware tasks (T030, T036, T042, T043, T047–T049) need the owner and the devices. On-road
  tasks need a **separate driver** (spec FR-021).
- Commit after each phase. Never commit `probe-data/`, keystores or videos.
- The Phase 0 probe (`android-probe/`) stays unchanged.
