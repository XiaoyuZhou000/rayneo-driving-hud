# Feature Specification: Phase 1 — GPS Speedometer

**Feature Branch**: `002-gps-speedometer`

**Created**: 2026-12-17

**Status**: Draft

**Input**: User description: "Phase 1 — GPS Speedometer for the Universal Driving HUD on RayNeo iO (constitution Article VII §7.2, Phase 1). Build the first real driver-facing function on the architecture Phase 0 validated (specs/001-phase0-feasibility/report/feasibility-report.md, Phase 1 gate open): (1) native Android location acquisition in the companion app, running as a foreground service; (2) extract and normalize GPS-derived speed (MPH and km/h, unavailable when GPS is lost or the fix is older than 3 s, zero when stopped without ending the session); (3) transmit real-time speed to the glasses at 1–2 Hz over the local ws://127.0.0.1 link with end-to-end latency ≤ 500 ms; (4) a persistent speed display on the glasses (Cruising-style speed HUD) that stays up while Google Maps or another app is in front and while the phone screen is locked; (5) validate background operation and power consumption on physical hardware, including the outdoor GNSS test deferred from Phase 0 (C07) and a battery measurement (C11). Carry forward Phase 0 conditions: the driver opens the HUD manually and must reopen it after a link drop, only when stopped (constitution 1.1.0 §5.3); release builds use the package dev.googlemaphud.rayneoio.release; no cloud server, paid map API, root or reverse-engineered protocols; never test while driving as the driver. Out of scope: map-app detection and the state machine (Phase 2), navigation data (Phase 3)."

## Clarifications

### Session 2026-12-17

- Q: Which battery target should Phase 1 validate against (SC-007)? → A: Measure and report only,
  no pass/fail target; battery optimisation stays in Phase 4.
- Q: (owner addition) Should the HUD show battery? → A: Yes, the HUD shows a battery percentage
  (FR-015a).
- Q: Should opening the HUD on the glasses start a speedometer session by itself, or must the
  driver start it in the phone app first? → A: Opening the HUD starts the session if none is
  running; the phone app can also start it; ending is from the phone or by deliberately closing
  the HUD.
- Q: When the glasses disconnect while driving, how should the phone tell the driver the HUD
  needs reopening? → A: One short alert sound and vibration, plus a notification ("HUD
  disconnected — reopen when stopped") that clears itself when the HUD reconnects.
- Q: During normal drives, what should the phone app record about each session? → A: A short
  summary per session only (times, disconnections, time without valid GPS, battery at start and
  end; no positions or speeds over time); a detailed log only when test mode is on.
- Q: Should the HUD lightly smooth the speed so the number doesn't flicker, or show each GPS
  reading as it arrives? → A: Light smoothing over about the last 2 seconds of valid readings.
- Q: (owner addition) Which unit by default, and where is it chosen? → A: mph by default for now;
  the HUD itself offers the choice between mph and km/h (the phone app offers it too).
- Q: (owner addition) Should the speedometer rely totally or partially on Google Maps' speed as a
  fallback? → A: Compare first: Phase 1 validation records Google Maps' on-screen speed alongside
  the HUD's; Maps stays a candidate fallback, decided from that evidence; nothing extra is built in
  Phase 1.
- Q: (owner decision after hardware check H1) Should the HUD have controls? → A: Not for now. The
  unit is chosen in the phone app only, and the session is ended from the phone; "End" is hidden
  from the HUD. Reasons seen on the glasses: single taps on HUD buttons were unreliable, and the
  touchpad's double tap is reserved by the RayNeo AI app for its assistant. This replaces the
  earlier answer that the HUD itself offers the unit choice.

## User Scenarios & Testing *(mandatory)*

The **driver** wears the RayNeo iO glasses, with the phone (running the companion app) in the car.
The **tester** validates the build on hardware. Every on-road test has a separate person driving;
the tester is a passenger or tests on foot (FR-021).

### User Story 1 - See my current speed on the glasses (Priority: P1)

Before setting off, the driver opens the HUD on the glasses, which starts a speedometer session
on the phone (the session can also be started from the phone app). While driving, the glasses
show the current GPS speed as a large number with its unit (mph unless the driver picks km/h),
refreshed at least once a second. When the car stops at a light, the HUD shows 0 and the session
carries on. When the GPS signal is lost (a tunnel, a parking garage), the HUD shows that speed is
unavailable instead of an old or invented number, and recovers on its own when the signal
returns.

**Why this priority**: Real-time speed is the one P0 feature that works in every mode
(constitution Article II), and Phase 1 exists to deliver it. Everything else in this phase protects
or validates it.

**Independent Test**: Start a session, open the HUD, and walk, cycle or ride as a passenger
outdoors next to a reference speed source. Confirm the glasses track the reference, show 0 when
stopped, and show "unavailable" when the phone is shielded from the sky.

**Acceptance Scenarios**:

1. **Given** no session is running and the companion app is installed and set up, **When** the
   driver opens the HUD on the glasses, **Then** a session starts and the HUD shows speed (or
   "unavailable" until the first valid fix) with no step on the phone.
2. **Given** a session is running and the phone has a satellite fix, **When** the vehicle moves at
   a steady speed, **Then** the glasses show that speed, in the chosen unit, within the accuracy of
   SC-001 and refreshed at least once a second.
3. **Given** the vehicle is moving, **When** it comes to a stop, **Then** the glasses show 0 within
   3 seconds and the session does not end, however long the stop lasts.
4. **Given** a session is running, **When** no valid fix arrives for more than 3 seconds, **Then**
   the glasses show speed as unavailable (not 0 and not the last value).
5. **Given** speed is shown as unavailable, **When** valid fixes return, **Then** the glasses show
   the current speed again within 3 seconds, with no action by the driver.
6. **Given** the driver has never chosen a unit, **When** speed is displayed, **Then** it is shown
   in mph with the unit label.
7. **Given** the vehicle is stopped, **When** the driver switches between mph and km/h in the phone
   app, **Then** the HUD shows the new unit within 2 seconds, and the choice is kept for later
   sessions.
8. **Given** the driver starts a session indoors, **When** the phone only has assisted positions
   with no satellites, **Then** the glasses show speed as unavailable rather than 0.
9. **Given** a session is running, **When** the driver glances at the HUD, **Then** it shows the
   phone's battery percentage as a small marker next to the speed, and the glasses' own battery
   percentage too where the platform makes it available (FR-015a).

---

### User Story 2 - Keep the speedometer running while I use the phone (Priority: P2)

Once the session is running, the driver can put Google Maps (or any other app) in front, or lock
the phone, and the speed on the glasses keeps updating. The driver never has to bring the
companion app back to the front for the speedometer to keep working.

**Why this priority**: A speedometer that stops when the phone screen locks or when Maps opens is
useless in a car. Phase 0 showed this works for the probe (C02, C08); Phase 1 must keep it true
for the real app.

**Independent Test**: Start a session outdoors, put Google Maps in front, then lock the phone for
15 minutes while moving. Confirm speed keeps updating on the glasses throughout and after the
phone is unlocked.

**Acceptance Scenarios**:

1. **Given** a session is running, **When** the driver opens Google Maps or another app, **Then**
   the HUD stays visible and speed keeps updating.
2. **Given** a session is running, **When** the phone screen is locked for 15 minutes, **Then**
   speed keeps updating on the glasses for the whole time and after unlocking.
3. **Given** a session is running, **When** the phone shows the ongoing session indicator, **Then**
   the driver can see from it that the speedometer is active and can end the session from it.
4. **Given** the operating system ends the companion app's background work, **When** this
   happens, **Then** the glasses show speed as unavailable within 3 seconds rather than freezing
   on the last value.

---

### User Story 3 - Recover after the glasses disconnect (Priority: P3)

If the glasses lose their connection to the phone (Bluetooth drop, glasses taken off and back on,
the glasses app ending), the phone tells the driver that the HUD needs reopening. When the car is
stopped, the driver reopens the HUD and speed comes back without restarting the session.

**Why this priority**: Phase 0 found that the platform ends the glasses app on a link drop and
offers no supported automatic restart (constitution 1.1.0 §5.3). The driver must not be left
looking at a blank or frozen HUD without knowing why.

**Independent Test**: With a session running, turn the phone's Bluetooth off for 30 seconds and
back on. Confirm the phone alerts the driver, and that after reopening the HUD, speed shows again
with the same session still running.

**Acceptance Scenarios**:

1. **Given** a session is running, **When** the glasses disconnect, **Then** the phone keeps the
   session and its location tracking running and, within 10 seconds, plays one short alert sound
   with vibration and shows a notification that the HUD needs reopening when stopped.
2. **Given** the disconnection alert is showing, **When** the HUD reconnects, **Then** the
   notification clears itself and no further sound plays.
3. **Given** the HUD was disconnected, **When** the driver reopens it, **Then** current speed shows
   within 5 seconds, with no other steps.
4. **Given** the connection drops while speed is shown, **When** the glasses app keeps running but
   stops receiving updates, **Then** it shows speed as unavailable within 3 seconds rather than
   the last value.
5. **Given** the platform restores the HUD by itself (if a future platform version allows it),
   **When** that happens, **Then** speed resumes and no alert is shown.

---

### User Story 4 - Know the speedometer works outdoors and how much battery it uses (Priority: P4)

Before Phase 2, the tester validates the speedometer on hardware in real outdoor conditions:
real satellite fixes rather than the indoor assisted positions seen in Phase 0, background and
locked-phone operation over a real trip, and the battery cost on both the phone and the glasses.
The results are written up with their test conditions, like the Phase 0 report.

**Why this priority**: Phase 1's own scope in the constitution ends with "validate background
operation and power consumption". It also closes the two capabilities Phase 0 left open (C07
outdoor GNSS and C11 battery). It is P4 because it validates P1–P3 rather than adding behaviour.

**Independent Test**: Run the validation sessions (SC-001, SC-006, SC-007) outdoors with a
separate driver or on foot, and record results and conditions in the Phase 1 validation report.

**Acceptance Scenarios**:

1. **Given** the phone is outdoors with open sky, **When** a session runs for 15 minutes with the
   companion app in the background and 15 minutes with the screen locked, **Then** the record
   shows satellite fixes at 1 Hz or better and speed delivered to the glasses throughout.
2. **Given** a continuous 60-minute session with the HUD worn, **When** it ends, **Then** the phone
   and glasses battery levels at start and end are recorded and compared with the targets in
   SC-007.
3. **Given** any validation result, **When** it is recorded, **Then** it lists its test conditions
   (devices, firmware and app versions, build, travel mode, phone settings) and whether a separate
   person was driving.

---

### Edge Cases

- **Cold start**: when a session starts before the first satellite fix, speed shows as
  unavailable until a valid fix arrives; it is never shown as 0 while waiting.
- **Assisted positions without satellites**: Phase 0 saw HarmonyOS deliver network-assisted
  positions with 0 satellites, reported speed 0 and low accuracy. Such positions are not valid
  speed and must show as unavailable.
- **GPS noise at a standstill**: a stationary phone can report small non-zero speeds. Speeds below
  the standstill threshold are shown as 0 (see Assumptions).
- **Implausible values**: a single fix with an impossible speed or jump (for example, faster than
  any road vehicle) is rejected rather than shown.
- **Fix without a speed value**: speed is not computed from positions and presented as measured;
  it shows as unavailable (constitution §3.4, no inferred data as authoritative).
- **Simulated location**: when the phone's location comes from a simulated (mock) source, used
  only for testing, the HUD shows a visible test marker so simulated speed is never mistaken for
  real speed.
- **Link drop while moving**: the phone alerts the driver, but the alert must not ask for any
  interaction while driving; reopening the HUD is for when the vehicle is stopped.
- **Companion app not running**: if the driver opens the HUD and the phone app can't be reached,
  the HUD says to open the phone app instead of showing a speed or "unavailable" as if a session
  were running.
- **Session left running**: if the driver forgets to end a session, it keeps running until ended;
  ending sessions automatically belongs to Standby Mode (Phase 2).
- **Unit change during a session**: takes effect within 2 seconds without restarting the session.
- **Location permission withdrawn or location turned off**: the session shows speed as
  unavailable and the phone tells the driver why; it does not crash or end silently.
- **Battery level unknown**: if a battery level can't be read, its marker is hidden rather than
  showing a guessed or old value; a level older than 5 minutes counts as unknown.
- **Low battery**: below 20% the battery marker is shown in a low-battery style; it never covers
  or replaces the speed.
- **Glasses not worn**: the glasses may blank their display; when they are put back on and the HUD
  is still running, current speed shows again.

## Requirements *(mandatory)*

### Functional Requirements

**Session**

- **FR-001**: Opening the HUD on the glasses MUST start a speedometer session if none is running,
  with no step on the phone. The driver MUST also be able to start a session from the phone app.
  Getting speed on the glasses MUST take no more than 1 action when the companion app is already
  set up, done while the vehicle is stopped.
- **FR-001a**: The driver MUST be able to end a session from the phone (FR-002). There is no end
  control on the HUD for now (owner decision); deliberately closing the HUD may end it (research
  R3). The HUD ending because of a disconnection or the platform closing it MUST NOT
  end the session (FR-003); when the phone can't tell which happened, the session keeps running.
- **FR-002**: While a session runs, the phone MUST show an ongoing indicator that the speedometer
  is active, from which the driver can end it.
- **FR-003**: A session MUST NOT end because of a vehicle stop, a temporary loss of GPS, the
  phone screen locking, another app coming to the front, or a glasses disconnection. It ends only
  when the driver ends it (FR-001a).

**Speed acquisition and normalization**

- **FR-004**: Speed MUST come from the phone's native satellite location service, without
  relying on Google Play Services (constitution §3.3), and without needing a navigation session
  (§3.1).
- **FR-005**: The phone MUST request location fixes at 1–2 per second while a session runs.
- **FR-006**: A fix MUST count as valid speed only if it carries a measured speed, is based on
  satellites, and is fresh. Assisted positions with no satellites, fixes without a speed value,
  and fixes with implausible speed MUST count as unavailable, not as 0.
- **FR-007**: Speed MUST be shown as unavailable when no valid fix has arrived for more than
  3 seconds (constitution §6.1, GPS data expiration threshold).
- **FR-008**: Valid speeds below the standstill threshold MUST be shown as 0. A valid 0 MUST be
  visibly different from "unavailable" (constitution §3.4).
- **FR-008a**: The displayed speed MUST be lightly smoothed over about the last 2 seconds of valid
  readings so it does not flicker at a steady speed. Smoothing MUST NOT delay a change by more
  than about 1 second, MUST NOT mix readings across a gap where speed was unavailable, and MUST
  NOT hold off the switch to 0 at a stop or to "unavailable" (FR-007).
- **FR-009**: Speed MUST be shown in mph or km/h as the driver chooses, as a whole number with its
  unit label. The default unit MUST be mph. The choice MUST persist between sessions.
- **FR-009a**: The phone app MUST offer the choice between mph and km/h. A change MUST show on the
  HUD within 2 seconds. The HUD has no controls for now (owner decision, Clarifications).

**Delivery to the glasses**

- **FR-010**: The phone MUST send the current speed state (value, unit, valid/unavailable, test
  marker) to the glasses at 1–2 times per second while a session runs and the HUD is connected,
  and also immediately when the state changes between valid and unavailable.
- **FR-011**: Speed MUST be displayed on the glasses no more than 500 ms after the phone receives
  the fix, for 95% of updates (constitution §6.1).
- **FR-012**: The glasses MUST show speed as unavailable if they receive no update for more than
  3 seconds, so a frozen link never leaves an old speed on screen.
- **FR-013**: All communication between the phone and the glasses MUST stay on the phone and the
  glasses: no cloud server, no paid map service, no root, no modified firmware, no
  reverse-engineered protocols (constitution §4.5).

**Persistent HUD**

- **FR-014**: The HUD MUST show speed as a persistent display, not as notifications, and MUST stay
  up while Google Maps or another app is in front and while the phone screen is locked.
- **FR-015**: The HUD MUST be readable at a glance: speed is the dominant element, with the unit,
  a clear unavailable state and nothing else beyond small status markers (battery, test marker).
  No animations (constitution §1.4).
- **FR-015a**: The HUD MUST show a battery percentage as a small persistent marker that never
  competes with the speed:
  - the phone's battery percentage, always while a session runs;
  - the glasses' battery percentage as well, if the platform offers a supported way to read it.
    The official SDK 1.0.0 documents none, so this is a feasibility item for planning; it MUST NOT
    be read through undocumented or reverse-engineered means (constitution §4.5, §7.1).
  The marker MUST update at least once a minute and follow the unknown and low-battery rules in
  Edge Cases.

**Background operation**

- **FR-016**: Location tracking and delivery MUST continue with the companion app in the
  background and with the phone screen locked, shown to the driver by the ongoing indicator
  (FR-002), and MUST work with the phone manufacturer's default battery settings, or the app MUST
  tell the driver exactly which setting to change.

**Recovery**

- **FR-017**: When the glasses disconnect, the phone MUST keep the session running and alert the
  driver within 10 seconds that the HUD needs reopening, to be done only when the vehicle is
  stopped (constitution 1.1.0 §5.3, §6.4). The alert is one short sound with vibration, played
  once per disconnection, plus a notification reading "HUD disconnected — reopen when stopped".
  The alert MUST NOT require any interaction, and the notification MUST clear itself when the HUD
  reconnects.
- **FR-018**: When the HUD is reopened or reconnects by itself, current speed MUST show within
  5 seconds with no other steps.

**Release and validation**

- **FR-019**: The speedometer MUST be delivered as a release-signed glasses app under the release
  package name used in Phase 0, together with an installable companion app.
- **FR-020**: Phase 1 MUST be validated on physical hardware with results written to a validation
  report, each result listing its test conditions (devices, firmware and app versions, build,
  travel mode, phone settings, whether a separate person drove).
- **FR-021**: On-road tests MUST be done with a separate person driving; the tester is a passenger
  or tests on foot or by bicycle. No test may require the driver to look at or touch the phone
  while driving.
- **FR-022**: The validation MUST include the outdoor satellite-fix test deferred from Phase 0
  (C07): fix rate and speed with the app in front, in the background, and with the screen locked.
- **FR-022a**: The outdoor validation MUST also compare the HUD's speed with Google Maps' own
  on-screen speed, during driving navigation with Maps' speedometer shown, in the same samples
  used for SC-001. Only the speed values and times are recorded; screenshots that show the map
  stay on the owner's devices and out of the repository (FR-024).
- **FR-023**: The validation MUST include a battery measurement (C11): phone and glasses battery
  level over a continuous 60-minute session with the HUD worn, phone not charging.
- **FR-024**: Logs and reports MUST NOT contain coordinates, addresses or account details; raw
  records stay on the owner's devices or in this project's git-ignored data folder.
- **FR-024a**: In normal use the phone app MUST record only a short summary per session: start and
  end time, number of HUD disconnections, total time without valid GPS, and phone battery at start
  and end (glasses battery too, where readable). It MUST NOT record positions or speed over time
  in normal use. Summaries stay on the phone and are never sent anywhere.
- **FR-024b**: A test mode, switched on in the phone app, MUST add a detailed per-update log
  (fixes without coordinates, updates sent and acknowledged, link events, battery) for validation
  runs. Test mode MUST be off by default and visibly marked while on.

### Key Entities

- **Speedometer session**: one run from start to end by the driver. Has a start time, end time,
  chosen unit, and whether the HUD is currently connected.
- **Location fix**: one position report from the phone's location service. Relevant attributes:
  time, measured speed (if any), whether it is satellite-based, accuracy, and whether it is
  simulated. Coordinates are used only on the phone and never stored in logs.
- **Speed state**: what the HUD should show right now: a whole-number speed in the chosen unit,
  or "unavailable", plus the time of the newest fix it includes and the test marker. Derived from
  the valid fixes of about the last 2 seconds (FR-008a) and their age.
- **Battery level**: a percentage for the phone (and the glasses, where readable), with the time it
  was read. Shown on the HUD; unknown when it can't be read or is older than 5 minutes.
- **HUD link state**: whether the glasses are connected and receiving, when the last update was
  acknowledged, and whether the driver has been alerted to reopen the HUD.
- **Session summary**: the record kept for each session in normal use (FR-024a): start and end
  time, disconnection count, time without valid GPS, battery at start and end. No positions or
  speed history.
- **Validation result**: one measured outcome from a hardware test (accuracy, fix rate, latency,
  persistence, battery), with its run identifier and test conditions.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Outdoors with open sky, at steady speeds of 20 km/h (12 mph) or more, the speed on
  the glasses is within ±3 km/h (±2 mph) of a reference speed source in at least 95% of samples.
- **SC-002**: While fixes are valid, the speed on the glasses refreshes at least once a second for
  at least 95% of the session, and 95% of updates appear within 500 ms of the fix they include.
- **SC-002a**: At a steady speed of 20 km/h or more, the displayed number changes by no more than
  1 unit between consecutive updates in at least 90% of updates; after a change to a new steady
  speed, the display is within ±3 km/h (±2 mph) of it within 2 seconds.
- **SC-003**: No speed older than 3 seconds is ever shown as current: in every test where GPS is
  blocked, the app is stopped or the link freezes, the HUD switches to "unavailable" within
  3 seconds.
- **SC-004**: After the vehicle stops, the HUD shows 0 within 3 seconds and keeps the session
  through a stop of at least 5 minutes.
- **SC-005**: Over a continuous 60-minute session with Google Maps in front for at least part of
  it and the phone locked for at least 15 minutes, the HUD stays visible and updating with no
  driver action, apart from reopening after any link drop.
- **SC-006**: Outdoors, satellite fixes arrive at 1 Hz or better for at least 95% of a 15-minute
  background period and a 15-minute locked-screen period (closes C07).
- **SC-007**: Over a continuous 60-minute session with the HUD worn and the phone not charging,
  phone and glasses battery use is measured and reported as percentage points per hour, with the
  test conditions (closes C11). There is no pass/fail target in Phase 1; the figures set the
  baseline for battery work in Phase 4.
- **SC-008**: After a glasses disconnection, the phone alerts the driver within 10 seconds in
  every test, and after reopening the HUD, speed shows within 5 seconds.
- **SC-009**: With the companion app set up, the driver gets speed on the glasses in under
  30 seconds while stopped, by opening the HUD alone (1 action).
- **SC-010**: In every validation session, the HUD's phone battery percentage is within 2 points
  of the phone's own reading, and is never shown when the level is unknown.
- **SC-011**: The validation report states, from at least 15 minutes of outdoor driving samples,
  how the HUD's speed and Google Maps' on-screen speed each compare with the reference (share of
  samples within ±3 km/h, typical difference), so the owner can decide whether a Google Maps
  fallback is worth building.

## Assumptions

- **Hardware and platform**: the same devices as Phase 0 — RayNeo iO glasses (Strix OS 1.0.8.13),
  RayNeo AI app 1.1.2, HUAWEI ALT-AL10 on HarmonyOS 4.2 with microG. Other phones are not a
  Phase 1 target, though nothing should stop them from working.
- **Architecture from Phase 0**: the glasses app built with the official SDK, the companion app
  serving a local link on the phone, and the HUD opened manually by the driver. These were
  validated in Phase 0 (C01–C04, C08–C10) and are not re-decided here.
- **Starting the speedometer**: in Phase 1 the driver starts a session by opening the HUD (or from
  the phone app) and ends it by hand. Starting automatically when a map app opens, and Standby
  Mode, are Phase 2.
- **Waiting for the HUD**: for opening the HUD to start a session, the companion app keeps a
  lightweight local listener running between sessions, with location tracking off until a
  session starts. Its battery cost is part of the SC-007 measurement.
- **Standstill threshold**: speeds below about 3 km/h (2 mph) count as stopped and are shown as 0.
  The planning phase may tune this from outdoor data.
- **Reference speed source for SC-001**: another satellite-speed source, such as a separate GPS
  device or a second phone's GPS speed app, read by the passenger. A car speedometer is not used
  as the reference because it reads high by design.
- **Google Maps as a speed source**: the speedometer uses only the phone's own satellite speed in
  Phase 1. Google Maps' navigation notification carries no speed (Phase 0, C05/C06); its speed is
  only on its screen, visible during driving navigation with Maps in front and the phone unlocked.
  A partial or full Maps fallback stays a candidate, decided after SC-011. Building it would need a
  feasibility check (reading another app's screen) and a constitution check (§3.1, §3.2); a full
  reliance on Maps would need an amendment.
- **Simulated drives**: the mock-location simulated drives from Phase 0 remain allowed for
  development and repeatable tests, marked as simulated on the HUD; they do not count towards
  SC-001 or SC-006.
- **Store publishing**: publishing on the RayNeo store is out of scope; the release build is
  installed by importing the package, as in Phase 0.
- **Readability**: a basic readable layout is in scope; a formal readability and distraction
  evaluation is Phase 4 (constitution §7.2).
- **Battery marker and the RayNeo UI guide**: the SDK's glasses UI guide advises against a
  permanent battery indicator. The owner has decided the HUD shows one; it is kept small to
  respect the constitution's low-clutter rule (§1.4).
- **Battery test**: SC-007 measures and reports only (owner decision, 2026-12-17). The glasses'
  battery level for that test may still be read by hand from the RayNeo AI app, as in Phase 0.
- **Summary retention**: session summaries are kept for the most recent 100 sessions, older ones
  are deleted automatically; the driver can clear them from the phone app.
- **Validation runs use test mode**: SC-001, SC-002, SC-006 and SC-007 are measured from test-mode
  logs.
- **Optional Cruising fields**: heading, road name, speed limit, time and elevation are not part of
  Phase 1.
- **Out of scope**: map-app detection and the operating state machine (Phase 2); navigation data
  and Navigation Mode (Phase 3); automatic connection recovery beyond what the platform allows
  (Phase 4).
