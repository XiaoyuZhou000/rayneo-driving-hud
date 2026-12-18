# Feature Specification: Phase 0 — Technical Feasibility

**Feature Branch**: `001-phase0-feasibility`

**Created**: 2026-12-16

**Status**: Draft

**Input**: User description: "Phase 0 — Technical Feasibility for the Universal Driving HUD on RayNeo iO
(per constitution Article VII §7.1 and §7.2). Empirically validate, on physical hardware, the
critical and high-criticality capabilities before committing to the full architecture: (1)
initialize the official RayNeo rapp SDK development environment and render static content on the
glasses; (2) validate persistent HUD display behavior, including glasses display timeout and whether
the HUD stays visible while Google Maps is in the foreground on the phone; (3) validate local
communication (HTTP and/or WebSocket) between an Android companion app and the RayNeo rapp,
including continuous real-time updates at 1–2 Hz and end-to-end latency (target ≤ 500 ms); (4)
inspect Google Maps navigation notification payloads via NotificationListenerService to determine
which navigation fields (maneuver, distance, road name, ETA, remaining distance) are accessible; (5)
record findings for background location on HarmonyOS 4.2/microG, screen-off operation, automatic
rapp activation, and continuous-display battery drain where feasible. Deliverable is a feasibility
report with go/no-go per capability and documented risks; no production features."

## Clarifications

### Session 2026-12-16

- Q: To rate navigation-detail extraction as Go, must notifications come from driving-mode
  navigation, or is walking-mode enough? → A: At least one of the required sessions must be
  driving-mode navigation with the tester as a passenger; walking sessions may fill the rest.
- Q: How should the phone-to-glasses delay be measured? → A: The glasses test app acknowledges
  each update once it is shown; the phone measures the round trip and uses half of it as the
  delay.
- Q: How long must the glasses keep showing content with no interaction for persistent display
  to be rated Go? → A: At least 60 minutes of uninterrupted display with no interaction. This is
  a minimum test duration, not a product limit: the HUD is meant to stay on until the user stops
  it, the system goes IDLE, or a hardware/system limit ends it. Any mandatory display timeout
  found MUST be documented as a feasibility limitation, even one longer than 60 minutes.
- Q: What overall result should allow Phase 1 to start? → A: Every Critical capability is Go or
  Conditional Go; none is No-Go or Not Tested. A Conditional Go counts only if its workaround has
  been tested, documented, and shown to meet the essential constitutional requirements without
  unacceptable safety, reliability, or performance limits. High and Medium findings are tracked
  as risks and block Phase 1 only if they undermine a Critical capability.
- Q: How much effort goes into a workaround for a failing Critical capability before it is rated
  No-Go? → A: Up to 2 working days per failing Critical capability.
- Q: (After device testing) Can the required driving-mode notification session be simulated
  instead of riding as a passenger? → A: Yes, for Phase 0. The driving-mode session is run with
  a simulated drive: the phone's location is moved along a route with Android's mock-location
  setting. The real passenger session moves to a later phase, once the product's functions are
  mostly built.

## User Scenarios & Testing *(mandatory)*

The primary user of this feature is the **project owner**, who needs evidence to decide whether the
planned architecture (phone companion app → local bridge → glasses app) can deliver the MVP defined
in the constitution. Each story below validates one group of capabilities and contributes a section
of the feasibility report. Each story can be run and reported on its own.

### User Story 1 - Persistent content on the glasses (Priority: P1)

The project owner installs a minimal glasses app built with the official RayNeo development kit,
sees fixed test content (for example "88 mph" and a turn arrow) on the glasses, and confirms that
the content stays visible over time and while Google Maps is open in the foreground on the phone.

**Why this priority**: If the glasses cannot show persistent content next to an open map, the
product cannot exist in its planned form. This is rated Critical in constitution §7.1.

**Independent Test**: Install the test app on the glasses, leave it showing fixed content, open
Google Maps on the phone, and observe the glasses for the test duration without touching either
device.

**Acceptance Scenarios**:

1. **Given** the development setup is ready and the glasses are paired, **When** the test app is
   installed and launched, **Then** the fixed test content appears on the glasses.
2. **Given** the test content is showing, **When** 60 minutes pass with no user interaction,
   **Then** the content is either still visible or the time and cause of its disappearance
   (display timeout, app closed, power saving) is recorded.
3. **Given** the test content is showing, **When** Google Maps is opened and kept in the
   foreground on the phone, **Then** the report records whether the glasses content stays visible.
4. **Given** the glasses display turned off or the app closed, **When** the owner checks the
   available settings and development-kit options, **Then** the report states whether the timeout
   can be prevented or extended, and how.

---

### User Story 2 - Live data from phone to glasses (Priority: P1)

The project owner runs a minimal phone test app that sends a changing value (such as a counter or a
simulated speed with a timestamp) to the glasses app over a local, on-device connection, and sees
the value update on the glasses at least once per second.

**Why this priority**: Live speed and navigation data depend entirely on this link. It is rated
Critical in constitution §7.1, and the transport choice in constitution §4.3 waits on this result.

**Independent Test**: With both test apps running and no internet connection required, send
timestamped updates at 1 Hz and 2 Hz for at least 10 minutes each and compare send times with
display times.

**Acceptance Scenarios**:

1. **Given** both test apps are running and connected, **When** the phone sends 2 updates per
   second for 10 minutes, **Then** the report records the share of updates shown on the glasses
   and the delay from sending to display (median and 95th percentile).
2. **Given** an active connection, **When** the connection is interrupted (glasses out of range or
   phone app restarted) and then restored, **Then** the report records whether and how quickly
   updates resume without manual steps.
3. **Given** the phone has no internet access (airplane mode with local wireless links enabled),
   **When** updates are sent, **Then** the report records whether they still arrive.
4. **Given** each candidate transport that is available, **When** it is tested, **Then** the report
   states whether it works and how it compares on delay, reliability, and setup effort.

---

### User Story 3 - Navigation details readable from Google Maps (Priority: P2)

The project owner starts Google Maps navigation on the phone and uses a test phone app to capture
every navigation notification Google Maps posts, then reviews which navigation details can be
read from them.

**Why this priority**: Navigation Mode depends on these details. It is rated High in constitution
§7.1 and needs the phone setup but not the glasses.

**Independent Test**: Grant the test app notification access, run at least three navigation
sessions that include different maneuver types, and review the captured samples.

**Acceptance Scenarios**:

1. **Given** notification access is granted, **When** a Google Maps navigation session runs,
   **Then** each navigation notification is captured with its time and all readable fields.
2. **Given** captured samples, **When** they are reviewed, **Then** the report includes a table
   showing, for each navigation detail (maneuver type, distance to maneuver, upcoming road name,
   remaining distance, remaining time, ETA, highway exit number), whether it was present, how
   often, and in what form (text, image, or structured value).
3. **Given** the maneuver is only available as an image, **When** samples are reviewed, **Then**
   the report records how many distinct maneuver images were seen and whether they can be told
   apart reliably.
4. **Given** navigation ends or is cancelled, **When** this happens, **Then** the report records
   how the end of navigation shows up (notification removed, changed, or left in place).

---

### User Story 4 - Phone and glasses platform limits (Priority: P3)

The project owner records how the phone and glasses behave under real conditions that the MVP
depends on: location updates while the test app is in the background on the HarmonyOS 4.2 phone
with microG, operation with the phone screen off, whether the glasses app can start on its own,
and how fast the batteries drain during continuous display.

**Why this priority**: These are rated High or Medium–High in constitution §7.1. They do not
block the core design but determine Phase 1 and Phase 4 effort and risk.

**Independent Test**: Each check runs on its own with the test apps from Stories 1–3 and produces
one finding.

**Acceptance Scenarios**:

1. **Given** the phone test app is in the background, **When** location is requested for 15
   minutes, **Then** the report records whether location and speed keep arriving and at what
   rate.
2. **Given** the phone screen is turned off, **When** updates and notification capture continue
   for 15 minutes, **Then** the report records what kept working and what stopped.
3. **Given** the glasses app is not running, **When** Google Maps is opened or navigation starts,
   **Then** the report records whether there is any supported way to start the glasses app
   automatically.
4. **Given** both devices start at a known charge, **When** the glasses show updating content for
   at least 30 minutes, **Then** the report records battery used per hour on the phone and the
   glasses.

---

### User Story 5 - Feasibility report and go/no-go decision (Priority: P1)

The project owner reads one feasibility report that lists every capability from constitution §7.1
with a verdict, the evidence behind it, and the risks, and uses it to decide whether to start
Phase 1.

**Why this priority**: The report is the deliverable of Phase 0; without it the test results do
not support a decision.

**Independent Test**: Review the report and confirm every §7.1 capability has a verdict, evidence,
and test conditions, and that the report ends with an overall recommendation.

**Acceptance Scenarios**:

1. **Given** Stories 1–4 are done (or blocked), **When** the report is written, **Then** each of
   the 11 capabilities in constitution §7.1 has a verdict of Go, Conditional Go, No-Go, or Not
   Tested, with the reason.
2. **Given** a capability received Conditional Go, No-Go, or Not Tested, **When** the report is
   reviewed, **Then** it names the risk, its effect on the MVP, and a proposed workaround or next
   step.
3. **Given** a finding contradicts the constitution (for example, the planned transport is
   impossible), **When** the report is written, **Then** it identifies the affected article and
   proposes an amendment through the constitution's deviation procedure.

---

### Edge Cases

- The development kit has no documented way to keep the display on: record the observed timeout,
  any workaround tested, and mark persistent display as Conditional Go or No-Go.
- The glasses close the app when the phone's foreground app changes: record which phone actions
  cause it.
- Local network connections between phone and glasses are blocked or not offered by the
  development kit: record the restriction, test any official alternative channel, and mark
  reverse-engineered channels as out of scope (constitution §4.5).
- Google Maps posts no navigation notification, hides it on the lock screen, or changes its layout
  between sessions: record the conditions and the Google Maps version.
- The phone's battery manager stops the test app in the background: record when it happened and
  which settings changed the outcome.
- Captured notifications contain home or destination addresses: the samples stay on the owner's
  devices, and addresses are removed before any sample is shared or published.
- A test cannot be run (missing hardware, blocked permission): the capability is marked Not
  Tested with the reason, not Go.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The development setup for the glasses MUST be confirmed working end to end: build,
  install on physical RayNeo iO glasses, and launch a test app that shows fixed content.
- **FR-002**: The persistent-display test MUST observe the glasses for at least 60 minutes without
  user interaction and record the time and cause of any loss of display. The 60 minutes is a
  minimum test duration, not a product display limit: the HUD is intended to stay visible until
  the user stops it, the system goes IDLE, or a hardware or system limit ends it.
- **FR-002a**: Any mandatory display timeout that is documented or observed MUST be recorded in
  the report as a feasibility limitation, even if it is longer than the 60-minute test.
- **FR-003**: The persistent-display test MUST be repeated with Google Maps in the foreground on
  the phone, both with and without active navigation.
- **FR-004**: A phone test app MUST send timestamped test updates to the glasses test app over a
  local connection that needs no internet access or cloud server.
- **FR-005**: The link test MUST run at 1 Hz and 2 Hz for at least 10 minutes each and record
  the share of updates delivered and the send-to-display delay (median and 95th percentile).
  The delay MUST be measured as half the round trip from the phone sending an update to the
  phone receiving the glasses app's acknowledgment that the update was shown.
- **FR-006**: The link test MUST interrupt and restore the connection at least 3 times and record
  whether updates resume without manual steps and how long that takes.
- **FR-007**: Each candidate transport offered by the official development kit MUST be tested
  or marked Not Tested with the reason.
- **FR-008**: A phone test app MUST capture every Google Maps navigation notification during at
  least 3 navigation sessions covering at least left turn, right turn, and continue straight
  maneuvers, plus a highway exit or roundabout where the route allows. At least 1 of the 3
  sessions MUST be driving-mode navigation. In Phase 0 that session MAY be a simulated drive
  (mock location moving the phone along a route); a session with the tester as a passenger is
  deferred to a later phase. The others MAY be walking-mode.
- **FR-009**: The notification review MUST produce a table of navigation details (maneuver type,
  distance to maneuver, upcoming road name, remaining distance, remaining time, ETA, highway exit
  number) with availability, frequency, and form for each.
- **FR-010**: The platform-limits checks MUST record outcomes for background location on the
  HarmonyOS 4.2 phone with microG, phone screen-off operation, automatic start of the glasses app,
  and battery use per hour on both devices.
- **FR-011**: Every measurement MUST record its test conditions: device models, phone OS version,
  Google Maps version, glasses software version, development-kit version, date, and whether the
  test was stationary, walking, or as a passenger.
- **FR-012**: The feasibility report MUST give each of the 11 capabilities in constitution §7.1
  exactly one verdict (Go, Conditional Go, No-Go, Not Tested) with supporting evidence.
- **FR-013**: The report MUST list risks and propose a workaround or next step for every
  capability not rated Go, and end with an overall recommendation for Phase 1.
- **FR-013a**: The overall recommendation MUST follow this gate: Phase 1 may start only if each
  of the 4 Critical capabilities is rated Go or Conditional Go, and none is No-Go or Not Tested.
- **FR-013b**: A Critical capability MAY be rated Conditional Go only if its workaround has been
  tested on the physical hardware, documented, and shown to meet the essential constitutional
  requirements without unacceptable safety, reliability, or performance limits. A workaround
  that is only proposed or untested results in No-Go.
- **FR-013d**: When a Critical capability fails its first test, up to 2 working days MAY be spent
  finding and validating a workaround within the constitution's limits (FR-017). If none is
  validated by then, the capability MUST be rated No-Go and the untried options listed as next
  steps.
- **FR-013c**: High and Medium–High findings MUST be recorded as risks to track in later phases.
  They MUST NOT block Phase 1 on their own unless the report shows they undermine a Critical
  capability.
- **FR-014**: The report MUST flag any finding that conflicts with the constitution, naming the
  affected article.
- **FR-015**: Phase 0 MUST NOT deliver production features; test apps are throwaway probes, and
  any reusable parts are identified in the report rather than built out.
- **FR-016**: Tests MUST NOT be run while the tester is driving; tests are stationary, simulated,
  walking, or with the tester as a passenger (constitution §6.4).
- **FR-017**: Tests MUST NOT require root access, modified glasses firmware, reverse-engineered
  protocols, a cloud server, or a paid map service (constitution §4.5).
- **FR-018**: Captured notification samples MUST be kept on the owner's devices or this project's
  private files, with addresses removed before any sample is shared.

### Key Entities

- **Capability**: One item from constitution §7.1, with its criticality and final verdict.
- **Test Run**: One execution of a test, with its conditions (devices, versions, date, mode of
  travel), duration, and raw results.
- **Measurement**: A recorded value from a test run, such as delay, delivery share, display
  duration, or battery used.
- **Notification Sample**: One captured navigation notification, with its time and the fields that
  could be read from it.
- **Finding**: The conclusion for a capability: verdict, evidence (linked test runs), risks, and
  next step.
- **Feasibility Report**: The collection of all findings plus the overall Phase 1 recommendation.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: All 11 capabilities from constitution §7.1 have a verdict and evidence in the
  report; none is left without a verdict.
- **SC-002**: All 4 Critical capabilities have been tested on physical RayNeo iO glasses and a
  real phone, not only in a simulator.
- **SC-003**: Persistent display is rated Go only if fixed content stays visible for at least 60
  minutes with no user interaction and no periodic interaction needed to keep it on, including
  with Google Maps in the foreground.
- **SC-004**: Real-time updates are rated Go only if at least 95% of updates sent at 2 Hz are
  shown on the glasses and 95% of them appear within 500 ms of sending (delay measured as half
  the acknowledged round trip, per FR-005).
- **SC-005**: Navigation extraction is rated Go only if maneuver type and distance to maneuver
  are readable in at least 95% of captured navigation notifications, and this holds for the
  driving-mode session on its own.
- **SC-006**: Every result in the report can be repeated by following its recorded test
  conditions.
- **SC-007**: The project owner can make the Phase 1 go/no-go decision from the report alone,
  without rerunning tests, and the report's recommendation matches the gate in FR-013a–FR-013c.

## Assumptions

- The official RayNeo iO development kit (`@rayneo/rapp-pack` 1.0.0) is already installed in this
  project with a sample app that builds; Phase 0 confirms it runs on physical glasses.
- The project owner has physical RayNeo iO glasses, the RayNeo AI app with developer mode, and a
  HarmonyOS 4.2 phone with microG and Google Maps as the primary test phone. A second, standard
  Android phone is optional and used only for comparison.
- Candidate local transports are local HTTP and WebSocket (constitution §4.3); others are tested
  only if the official development kit offers them.
- Navigation details are read from Google Maps notifications using the phone's standard
  notification access permission (constitution §3.2).
- Battery drain is measured and reported but has no go/no-go threshold in Phase 0; the result sets
  the Phase 1 target.
- Test apps are minimal and throwaway; their code quality and design are not reviewed.
- Navigation sessions for testing use walking routes, a simulated drive (mock location), or the
  tester as a passenger in a car. In Phase 0 the driving-mode session is simulated; a real
  passenger session follows in a later phase.
