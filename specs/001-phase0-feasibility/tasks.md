---

description: "Task list for Phase 0 — Technical Feasibility"
---

# Tasks: Phase 0 — Technical Feasibility

**Input**: Design documents from `specs/001-phase0-feasibility/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Tests**: The spec doesn't request automated tests, and the probes are throwaway (FR-015). The
one automated check is the analysis script's `--self-check` mode (plan.md → Testing). Each story
is validated by running its quickstart procedure on hardware.

**Organization**: Tasks are grouped by user story. Device-run tasks (marked **On device**) need
the physical glasses and phone and are done by the project owner, never while driving (FR-016).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: User story from spec.md (US1–US5)
- Paths are relative to the repository root

## Path Conventions

- Glasses probe (rapp): `manifest.json`, `src/main.ts`, `src/probe/`
- Phone probe (Android): `android-probe/`; Kotlin package path
  `android-probe/app/src/main/java/dev/googlemaphud/probe/` (shortened below to `…/probe/`)
- Analysis: `tools/analyze-probe.mjs`
- Evidence: `probe-data/` (git-ignored), `specs/001-phase0-feasibility/report/feasibility-report.md`
  (shortened below to `report/feasibility-report.md`)

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Project skeletons and configuration for both probes

- [X] T001 Add `probe-data/` and `android-probe/**/build/`, `android-probe/.gradle/`, `android-probe/local.properties` to `.gitignore` (spec FR-018)
- [X] T002 Create the Android Gradle project in `android-probe/` (`settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `gradle.properties`, Gradle wrapper): Kotlin, applicationId `dev.googlemaphud.probe`, minSdk 26, targetSdk 34, dependencies AndroidX core and appcompat, `org.java-websocket:Java-WebSocket`, `org.nanohttpd:nanohttpd`, and no Google Play Services (plan.md → Technical Context; constitution §3.3)
- [X] T003 [P] Write `android-probe/app/src/main/AndroidManifest.xml`: permissions INTERNET, ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, ACCESS_BACKGROUND_LOCATION, FOREGROUND_SERVICE, FOREGROUND_SERVICE_LOCATION, FOREGROUND_SERVICE_DATA_SYNC, POST_NOTIFICATIONS; declare `ProbeActivity` (launcher, label "Phase0 Probe"), `ProbeService` (foregroundServiceType `location|dataSync`) and `notify.NavCaptureService` (BIND_NOTIFICATION_LISTENER_SERVICE intent filter)
- [X] T004 [P] Update `manifest.json` for the glasses probe: `scenes` `{"glasses": "always"}`, `permissions` including `network` and `location`, and `networkHosts` `["127.0.0.1"]`. The phone's LAN or hotspot IPv4 is appended to `networkHosts` (exact address, no port) before any LAN-address test, together with the matching constant in T025 (research.md R1; contracts/link-protocol.md → Endpoints)
- [X] T005 [P] Create `tools/analyze-probe.mjs` with a CLI shell (`<file.jsonl>` and `--self-check`), using Node built-ins only (contracts/log-records.md → Analysis output)

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Logging, run lifecycle, the base HUD scene and the report skeleton that every story uses

**⚠️ CRITICAL**: No user story work can begin until this phase is complete

- [X] T006 Implement `…/probe/log/JsonlLog.kt`: append-only writer to `getExternalFilesDir(null)/runs/<runId>.jsonl`, one JSON object per line, every line with `rec`, `run`, `atMs`, flushed per line. runId format per data-model.md `TestRun.runId`; the record types are those in contracts/log-records.md
- [X] T007 Implement `…/probe/ProbeService.kt`: foreground service with a persistent notification. It owns one run at a time and writes `run-start` (data-model.md `TestRun.procedure`, `TestRun.conditions`, `TestRun.capabilityIds` from a fixed procedure→capability map using data-model.md `Capability.id`, `TestRun.startedAt`) and `run-end` (`TestRun.endedAt`, `TestRun.outcome`, `TestRun.notes`). It also writes `note` records
- [X] T008 Implement `…/probe/ProbeActivity.kt`: request runtime permissions; pickers for procedure (P1–P6), transport, rate (1/2 Hz), session mode, and travel mode limited to `stationary`/`walking`/`passenger` with no driver option (data-model.md `TestConditions.travelMode`, spec FR-016). Text fields for `TestConditions.phoneModel`, `TestConditions.phoneOs`, `TestConditions.glassesModel`, `TestConditions.glassesFirmware`, `TestConditions.hostAppVersion`, `TestConditions.sdkVersion`, `TestConditions.mapsVersion`, `TestConditions.phoneSettings` (data-model.md), remembered between runs. Buttons: Start, Stop, Add note, Battery mark. Show the phone's current IPv4 addresses
- [X] T009 Implement `src/probe/HudProbeScene.ts`: a `UIScene` for the 540×220 glasses canvas, `#44FF66` on black, text ≥ 18 px, content inside the safe area x 16–524 / y 8–212 (plan.md → Constraints). Show a large speed value from a `state` (initially `88`), the unit `km/h`, a fixed left-turn arrow drawn with `Custom` (line width ≥ 2 px), and a status line `P0 · link: <state> · hh:mm`. Show `--` when the speed is `null` (constitution §3.4)
- [X] T010 Replace the sample in `src/main.ts` to run `HudProbeScene` on `glasses`, and delete `src/ContactCardScene.ts`; confirm `npm run check` and `npm run build` pass
- [X] T011 Implement JSONL parsing and grouping by `rec` and `run` in `tools/analyze-probe.mjs`, plus Markdown table output helpers. Every emitted metric row carries data-model.md `Measurement.runId`, `Measurement.metric`, `Measurement.value` and `Measurement.sampleCount`
- [X] T012 [P] Create `report/feasibility-report.md` skeleton: a capability table with rows C01–C11 (data-model.md `Capability.id`, `Capability.criticality`), and per-capability sections for verdict, evidence, risks and next step. Also: a test-conditions table, a "Limitations" section, a "Risks tracked for later phases" section, and a "Phase 1 gate" section (data-model.md `FeasibilityReport.findings` must end at exactly 11)

**Checkpoint**: Both probes build, the phone probe records runs, and the glasses show the base HUD

---

## Phase 3: User Story 1 - Persistent content on the glasses (Priority: P1) 🎯 MVP

**Goal**: Evidence for C01, C02 and C09: fixed content shows on physical glasses and stays
visible for 60 minutes with no interaction, including with Google Maps in front.

**Independent Test**: quickstart.md P1 and P2 (P2a, P2b, P2c, 60 minutes each). This works
without the link: visibility events go to the rapp logger and, when a link is up, to the phone
log. Tester notes cover the cause of any loss of display.

- [X] T013 [US1] Implement `src/probe/probeLog.ts`: read `appContext.leaderType` and `appContext.isSceneVisible('glasses')` at start; subscribe to `appContext.onSceneVisibilityChanged`; keep a bounded in-memory queue of `event` messages (`hello`, `visibility`) per contracts/link-protocol.md; also write each event to the SDK logger. Expose `drain()` for the link client to send later. Leader type feeds data-model.md `TestConditions.leaderType`
- [X] T014 [US1] Wire `probeLog.ts` into `src/probe/HudProbeScene.ts` and make the status-line clock update once a minute (so a frozen frame can be told from a live one, research.md R3)
- [X] T015 [US1] Add P2 support to `…/probe/ProbeActivity.kt`: a condition picker (P2a phone probe in front, P2b Maps in front no route, P2c Maps navigating), stored in `run-start` conditions, and a phone reminder every 10 minutes to check the glasses and add a note
- [X] T016 [US1] Add P2-persist output to `tools/analyze-probe.mjs`: visible minutes from `glasses-event` visibility records (`Measurement.metric` = `uptimeMin`), each visibility change with its time, and all `note` records
- [X] T017 [US1] **On device**: run quickstart.md P1. Record `leaderType`, device and firmware versions, and whether the fixed content appears, under C01 in `report/feasibility-report.md` — Done 2026-12-17: P1 run 1922 showed the content, leaderType phone; glasses RayNeo iO (ARGF30), Strix OS 1.0.8.13, case 1.1.42
- [X] T018 [US1] **On device**: run quickstart.md P2a, P2b and P2c for 60 minutes each; `adb pull` the logs into `probe-data/runs/`; paste the analysis tables into C01, C02 and C09 in `report/feasibility-report.md`. Record any mandatory timeout as a limitation (spec FR-002a) (Done 2026-12-16: P2a 60 min; P2b and P2c shortened to 7.6 and 10 min by user decision.)
- [X] T019 [US1] **On device, only if P2 shows a timeout**: spend up to 2 working days testing documented Host or RayNeo AI app settings that prevent it (spec FR-013d). Record what was tried, the run IDs and the result as data-model.md `Finding.workaround` and `Finding.timeboxSpentDays` in `report/feasibility-report.md` (Not needed: P2a showed no timeout while worn.)

**Checkpoint**: C01, C02 and C09 have evidence; `leaderType` is known for US2

---

## Phase 4: User Story 2 - Live data from phone to glasses (Priority: P1)

**Goal**: Evidence for C03 and C04: delivery share, delay at the median and 95th percentile,
and recovery for each transport.

**Independent Test**: quickstart.md P3: 10 minutes at 2 Hz and 1 Hz per transport, plus 3
interruptions. Pass bar SC-004.

- [X] T020 [P] [US2] Implement `…/probe/link/LinkServer.kt`: Java-WebSocket server bound to `0.0.0.0:8765` path `/link`. Parse `ack` and `event` messages, rejecting and logging messages that miss required fields as `invalid`. Write `ack` records with `ackMonoMs` = `SystemClock.elapsedRealtimeNanos()/1e6`, `glasses-event` records, and `link` open/closed/error records (contracts/link-protocol.md, contracts/log-records.md). Copy `leaderType` from `hello` into the run's conditions (data-model.md `TestConditions.leaderType`)
- [X] T021 [P] [US2] Implement `…/probe/link/HttpLinkServer.kt`: NanoHTTPD on `0.0.0.0:8780` with `GET /sse` (`event: update`), `POST /ack` (acks and events, same handling and logging as T020) and `GET /latest?after=<seq>` (204 when nothing newer) (contracts/link-protocol.md → Endpoints)
- [X] T022 [US2] Implement `…/probe/link/UpdateSender.kt`: during P3 send `update` messages at the chosen 1 or 2 Hz on the chosen transport, `seq` from 1 and +1 per update with no replay after reconnect, `sentMonoMs` from the monotonic clock, `speedKmh` cycling through test values including `null`. Write a `sent` record per update with data-model.md `TestConditions.transport` (contracts/link-protocol.md → `update`)
- [X] T023 [US2] Add the TLS fallback to `…/probe/link/LinkServer.kt`: `wss` on port 8766 with a self-signed certificate generated on first start; show its SHA-256 fingerprint in `…/probe/ProbeActivity.kt` (research.md R2)
- [X] T024 [US2] Implement `src/probe/linkClient.ts`: transports `ws`, `wss` (with `webSocketTrust.authorize` and the fingerprint), `sse` (`http.openSse` plus `POST /ack`) and `poll` (`fetch /latest` every 250 ms). Try hosts in order `127.0.0.1`, then the LAN IP. Reconnect back-off 0.5 s, 1 s, 2 s, then every 2 s, sending a `reconnect` event with the attempt count and outage length. Send `hello` on connect, then drain `probeLog.ts`. On each `update`, ignore a lower `seq`, set the speed state, and reply `ack` with `recvMonoMs`, `appliedMonoMs` (`performance.now()`) and `visible`. Mark the value stale after 3 s with no update (contracts/link-protocol.md → Connection behavior)
- [X] T025 [US2] Wire `linkClient.ts` into `src/probe/HudProbeScene.ts`: live speed, the `link: <transport>/<state>` status, and the stale marker. Make the transport and the LAN IP selectable as constants at the top of `src/probe/linkClient.ts`
- [X] T026 [US2] Add P3-link output to `tools/analyze-probe.mjs`: sent, acked, acked with `visible: true`, data-model.md `Measurement.metric` `deliveryShare`, `delayP50Ms`, `delayP95Ms` with delay = (`ackMonoMs` − `sentMonoMs`) / 2, longest gap between acks, and `reconnectMs` per interruption. Acks with `visible: false` count as not shown. Percentiles are reported only when data-model.md `Measurement.sampleCount` ≥ 100, otherwise marked "insufficient samples"
- [X] T027 [US2] Add a built-in self-check fixture to `tools/analyze-probe.mjs` (20 sent, 18 acked, 1 not visible, known delays) and assert the delivery share, p50 and p95 under `--self-check`; run it and confirm exit code 0
- [X] T028 [US2] **On device**: run quickstart.md P3 for `ws`, `sse` and `poll` (and `wss` if `ws` is refused), at 2 Hz and 1 Hz for 10 minutes each, with the 3 interruptions and the airplane-mode check. Pull the logs to `probe-data/runs/` (Done 2026-12-16/17: ws at 1 and 2 Hz incl. a release-signed build; sse blocked; poll never rendered; wss not needed because ws worked.)
- [X] T029 [US2] Paste the P3 tables and a transport comparison (delay, delivery, recovery, setup effort) into C03 and C04 in `report/feasibility-report.md`. Add the research.md R4 render-hop limitation if `leaderType` is `phone` (data-model.md `FeasibilityReport.limitations`)

**Checkpoint**: C03 and C04 have evidence; the preferred transport is identified

---

## Phase 5: User Story 3 - Navigation details readable from Google Maps (Priority: P2)

**Goal**: Evidence for C05 and C06: which navigation details are readable, how often, and in
what form.

**Independent Test**: quickstart.md P4: at least 3 sessions, at least 1 in driving mode as a
passenger. Pass bar SC-005, overall and for the driving session on its own. Needs only the phone.

- [X] T030 [P] [US3] Implement `…/probe/notify/NavCaptureService.kt`: a `NotificationListenerService` that keeps only package `com.google.android.apps.maps` and, while a P4 run is active, writes a `notif` record for each post, update and removal. Record data-model.md `NotificationSample.runId` and `NotificationSample.seq`, `NotificationSample.event`, `NotificationSample.atMs`, `NotificationSample.sessionMode` (from the run conditions), the key fields (channel, category, ongoing, template), `NotificationSample.extras` (every CharSequence or String extras key, plus action titles) and `NotificationSample.iconHashes` (SHA-256 and size of the small and large icon; save the large icon as PNG to `getExternalFilesDir(null)/icons/<hash>.png`)
- [X] T031 [US3] Add the session-mode picker (`driving`/`walking`) and a "notification access granted?" indicator with a shortcut to settings in `…/probe/ProbeActivity.kt`
- [X] T032 [US3] Add P4-notify output to `tools/analyze-probe.mjs`: field-presence table per extras key (present count, share, form, one redacted example with addresses and place names replaced by `<addr>`, spec FR-018), distinct large-icon hashes with counts, and the removal pattern at navigation end. Show the table overall and for `driving` sessions only (data-model.md `Measurement.metric` `fieldPresence`)
- [X] T033 [US3] **On device**: run quickstart.md P4 with at least 3 sessions, at least 1 driving as a passenger, covering left, right and straight, plus a roundabout or exit where possible. Pull the logs and icons to `probe-data/`. (Done 2026-12-17: the driving sessions were simulated drives, as amended FR-008 allows in Phase 0; the passenger session is deferred.)
- [X] T034 [US3] Map the captured extras keys and icons to the spec's navigation details (maneuver type, distance, road name, remaining distance, remaining time, ETA, exit number) and fill C05 and C06 in `report/feasibility-report.md`, with redacted examples only

**Checkpoint**: C05 and C06 have evidence; the parsing approach for Phase 3 is known

---

## Phase 6: User Story 4 - Phone and glasses platform limits (Priority: P3)

**Goal**: Evidence for C07, C08, C10 and C11: background location, screen-off, auto-start and
battery use.

**Independent Test**: quickstart.md P5 and P6; each check produces one finding.

- [X] T035 [P] [US4] Implement `…/probe/location/LocationProbe.kt`: `LocationManager` GPS provider updates at 500 ms or 1000 ms (selectable) while a run is active. Write `fix` records with `hasSpeed`, `speedMps` set to `null` when there's no speed (never 0, constitution §3.4), bearing, altitude, accuracy, `fixAgeMs`, and `background` / `screenOn` flags (contracts/log-records.md)
- [X] T036 [P] [US4] Implement `…/probe/BatteryRecorder.kt`: `battery` records for the phone from `BatteryManager` (level % and charge counter) at run start, run end and every 5 minutes, with `source` `BatteryManager`. Also a function to log a manually entered glasses level with `source` `manual` (data-model.md `Measurement.device`)
- [X] T037 [US4] Start `LocationProbe` and `BatteryRecorder` from `…/probe/ProbeService.kt` for P5 and P6 runs, and add a glasses battery % input to the Battery mark button in `…/probe/ProbeActivity.kt`
- [X] T038 [P] [US4] Implement `src/probe/locationCompare.ts`: on demand, read `location.phone.capabilities()` and one `getCurrentPosition` plus a 60-second `watchPosition`, and send the results as an `event` (`kind: "rappLocation"`) for comparison only (research.md R5)
- [X] T039 [US4] Add P5 and P6 output to `tools/analyze-probe.mjs`: data-model.md `Measurement.metric` `fixRateHz` and the share of fixes with speed, split by foreground, background and screen-off; and `batteryPctPerHour` per data-model.md `Measurement.device`
- [ ] T040 [US4] **On device**: run quickstart.md P5 (15 minutes in background and 15 minutes with the screen off), repeating with the HarmonyOS battery settings changed if anything stops. Record the settings in data-model.md `TestConditions.phoneSettings`. Fill C07 and C08 in `report/feasibility-report.md`
- [X] T041 [US4] **On device**: check the RayNeo AI app for any documented auto-start or "open on event" setting, using no undocumented intents (research.md R7). Fill C10 in `report/feasibility-report.md`
- [ ] T042 [US4] **On device**: run quickstart.md P6 alongside P2c (or as its own 60-minute 2 Hz run) and fill C11 in `report/feasibility-report.md` with %/hour per device, with no pass/fail bar

**Checkpoint**: C07, C08, C10 and C11 have evidence

---

## Phase 7: User Story 5 - Feasibility report and go/no-go decision (Priority: P1)

**Goal**: One report with a verdict for each of the 11 capabilities and a Phase 1
recommendation that follows the gate.

**Independent Test**: Review `report/feasibility-report.md`: 11 verdicts with evidence, risks and
next steps for every non-Go, and a recommendation that matches FR-013a–FR-013c (SC-001, SC-007).
Capabilities whose story didn't run are rated Not Tested, so the report can be finished with
partial results.

- [X] T043 [US5] Assign each capability exactly one verdict using the verdict rules in data-model.md (`Capability.verdict`, `Capability.findingId`, `Finding.capabilityId`, `Finding.verdict`). Link evidence run IDs (`Finding.evidence`); give risks for every non-Go (`Finding.risks`), a tested workaround for every Conditional Go (`Finding.workaround`), and a next step for every No-Go or Not Tested (`Finding.nextStep`) in `report/feasibility-report.md`
- [X] T044 [US5] Compute the Phase 1 gate (data-model.md `FeasibilityReport.phase1Gate`: Open only if C01–C04 are all Go or Conditional Go). Write the recommendation so it agrees with the gate (`FeasibilityReport.recommendation`), and list High and Medium–High findings under risks tracked for later phases (`FeasibilityReport.risks`, spec FR-013c) in `report/feasibility-report.md`
- [X] T045 [US5] Flag any finding that conflicts with the constitution, with the article and a proposed amendment via the deviation procedure (data-model.md `Finding.constitutionConflict`, spec FR-014), in `report/feasibility-report.md` — Done 2026-12-17: one conflict (HUD cannot restore itself after a link drop), MINOR amendment to §5.3, §4.4 and §6.3 approved by the owner and applied (constitution 1.1.0)
- [X] T046 [US5] List the probe parts worth reusing in Phase 1, without building them out (spec FR-015), in `report/feasibility-report.md` — Done 2026-12-17: table of reusable parts in the report

**Checkpoint**: The report supports the Phase 1 decision on its own

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Privacy, repeatability and final checks

- [X] T047 [P] Redaction pass: search `report/feasibility-report.md` for street names, place names and coordinates and replace them with `<addr>` (spec FR-018)
- [X] T048 [P] Confirm with `git check-ignore -v probe-data/runs` that raw data is ignored, and that no `probe-data/` file is staged (spec FR-018) — Done 2026-12-17: probe-data/ and .rapp/ ignored by .gitignore; no probe-data, key or signing file would be added; no email or postcode in the report
- [X] T049 [P] Add a short "Phase 0 probes" section to `README.md` that points to `specs/001-phase0-feasibility/quickstart.md`
- [X] T050 Check every result in `report/feasibility-report.md` lists its test conditions (spec FR-011, SC-006) and that all 11 capabilities have a verdict (SC-001) — Done 2026-12-17: all 11 capabilities have a verdict; every cited run has its conditions in the report, except the glasses model and firmware (open under T017)

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies
- **Foundational (Phase 2)**: Depends on Setup; blocks all user stories
- **US1, US2, US3, US4 (Phases 3–6)**: Each depends only on Foundational
- **US5 (Phase 7)**: Depends on whichever of US1–US4 have run; missing ones become Not Tested
- **Polish (Phase 8)**: After US5

### User Story Dependencies

- **US1 (P1)**: Independent. Its `leaderType` result tells US2 which host to try first, but US2
  tries both anyway
- **US2 (P1)**: Independent of US1's results; shares `HudProbeScene.ts` (built in Phase 2)
- **US3 (P2)**: Independent; needs only the phone
- **US4 (P3)**: Independent. P6 can share the P2c hour from US1 (T042)
- **US5 (P1)**: Combines the results of US1–US4

### Within Each User Story

- Code tasks before **On device** tasks
- Analysis output before pasting tables into the report
- Story checkpoint before moving on

## Parallel Opportunities

- Setup: T003, T004, T005 in parallel after T002 starts the Gradle project (T003 depends on it
  only for the folder)
- Foundational: T012 (report skeleton) in parallel with the code tasks
- After Foundational: US1, US2, US3 and US4 code can be built in parallel. They touch different
  files except `ProbeActivity.kt`, `ProbeService.kt`, `HudProbeScene.ts` and
  `analyze-probe.mjs`, so edits to those must be done one at a time
- Within US2: T020 and T021 in parallel
- Within US4: T035, T036 and T038 in parallel
- Polish: T047, T048 and T049 in parallel

## Parallel Example: User Story 2

```text
Task: "Implement WebSocket LinkServer in android-probe/…/probe/link/LinkServer.kt"
Task: "Implement HTTP SSE/poll server in android-probe/…/probe/link/HttpLinkServer.kt"
```

## Parallel Example: User Story 4

```text
Task: "Implement LocationProbe in android-probe/…/probe/location/LocationProbe.kt"
Task: "Implement BatteryRecorder in android-probe/…/probe/BatteryRecorder.kt"
Task: "Implement rapp location comparison in src/probe/locationCompare.ts"
```

---

## Implementation Strategy

### MVP First (User Story 1)

1. Phase 1 Setup → Phase 2 Foundational
2. Phase 3 US1: get fixed content on the glasses and run the 60-minute display tests
3. **Stop and check**: if C01 or C02 is No-Go even after the 2-day workaround timebox, the Phase 1
   gate is already closed. Go straight to US5 and report, rather than building the rest

### Incremental Delivery

1. US1 → C01, C02, C09 known
2. US2 → C03, C04 known; together with US1 this settles the Phase 1 gate
3. US3 → C05, C06 (navigation feasibility for constitution Phase 3)
4. US4 → C07, C08, C10, C11 (risks for later phases)
5. US5 → report and decision

### Solo Owner Strategy

Build the code for US1 and US2 together, since they share the scene. Combine device sessions
where the quickstart allows: P6 with P2c, and P4 passenger trips with P5 screen-off checks.

---

## Notes

- [P] = different files, no dependencies on incomplete tasks
- **On device** tasks are never done while driving (FR-016)
- Raw logs and icons stay in `probe-data/`; only redacted tables go into the report
- Commit after each phase checkpoint
