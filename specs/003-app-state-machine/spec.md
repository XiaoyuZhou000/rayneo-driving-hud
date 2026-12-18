# Feature Specification: Phase 2 — HUD Modes, State Management and Navigation Guide

**Feature Branch**: `003-app-state-machine`

**Created**: 2026-12-17

**Status**: Draft (revised after owner review, 2026-12-17)

**Input**: User description: "Phase 2 — Application Detection and State Management for the Universal Driving HUD on RayNeo iO (constitution 1.1.0 Article VII §7.2, Phase 2). Build on the Phase 1 GPS speedometer (specs/002-gps-speedometer, validated): (1) detect when a supported map application (Google Maps first; constitution §4.6 adapters for others later) is being used on the phone, using the platform's app-usage information (constitution §3.2: foreground map application from UsageStatsManager), without root and within HarmonyOS 4.2 limits; (2) implement the explicit operating state machine IDLE / CRUISING / NAVIGATING with the transition rules of constitution §5.1–§5.2 and the runtime behaviours of §5.3, where an active navigation session takes precedence over the foreground app; (3) automatically activate Cruising Mode (continuous GPS speed on the HUD) when the map app is opened, so the driver no longer starts sessions by hand; (4) implement Standby Mode (§1.3): stop showing driving information, suspend location updates and minimise background work and battery when no map app is in use and no navigation is active, without ending on temporary stops, phone lock or brief app switches (§5.4); (5) validate automatic mode transitions on hardware (transition latency ≤ 2 s, constitution §6.1). Carry forward Phase 1 decisions: no controls on the HUD, unit set in the phone app, the HUD must be reopened by hand after a link drop (§5.3 as amended), HarmonyOS needs location "all the time" and launch settings, battery run deferred. Navigation details (maneuver, distance) and Navigation Mode layout are Phase 3; never test while driving as the driver."

## Clarifications

### Session 2026-12-17

- Q: (owner review) When should speed start? → A: Immediately when the HUD is opened, not when
  Google Maps comes to the front. The HUD being open is the driver's signal that they want it.
- Q: (owner review) What does the HUD show outside navigation? → A: Basic stats: speed, current
  time, phone and glasses battery, and compass direction (N/E/S/W).
- Q: (owner review) What does it show during navigation? → A: The navigation guide: distance to the
  next action, the next action (for example left turn, exit the highway), total distance left, and
  ETA, together with the speed.
- Q: (owner review) What happens when navigation ends? → A: The HUD goes back to basic stats.
- Q: Should Phase 2 detect an active navigation session (NAVIGATING state)? → A: Yes, from Google
  Maps' ongoing navigation notification (option A).
- Q: (owner) Approve constitution amendment 2.0.0 (modes follow the HUD, not the map app)? → A:
  Approved; constitution updated to 2.0.0.
- Q: Should Phase 2 deliver the full navigation guide now (merging the constitution's Phase 3, and
  bringing forward distance left and ETA from Phase 5)? → A: Yes, the full guide now.
- Q: During navigation, which item should be the biggest on the HUD? → A: Equal weight: speed on the
  left, next-action arrow plus its distance on the right, at the same size.
- Q: Which basic stats stay visible during navigation? → A: All of them (time, phone battery,
  direction), as a small top line.
- Q: Should the direction use 4 points (N/E/S/W) or 8? → A: 8 points (N, NE, E, SE, S, SW, W, NW).
- Q: What should the HUD show on arrival? → A: "Arrived" with the arrive icon for about 5 seconds,
  then the Basic view.

### Session 2026-12-18

- Q: (owner, after V2) Google Maps kept a frozen notification up at the destination, so the HUD
  missed the arrival. Add arrival while the notification stays up? → A: Yes: an arrive or
  destination icon, at most 100 m left, and no Maps update for 5 s (FR-006a). The owner first asked
  for 50 m and chose 100 m after seeing that Maps froze at 90 m in the test run. After V3 (a 7 km/h
  drive flapped between Arrived and Navigation) the rule also requires the car stopped for 5 s,
  and Maps' transient "0 m left" posts are ignored.
- Q: (owner) Can the speed stay in mph while distances are metric? → A: Add a Units section to the
  phone app with a unit choice for every HUD item that has one: speed, distance to the next action,
  distance left (FR-010b).

## User Scenarios & Testing *(mandatory)*

The **driver** wears the RayNeo iO glasses and opens the HUD; the phone with the companion app is in
the car. The HUD runs in two views: **Basic** (outside navigation) and **Navigation** (while a Google
Maps route is active). The system switches between them by itself. The **tester** validates on
hardware, never as the driver (FR-022).

### User Story 1 - Basic stats the moment I open the HUD (Priority: P1)

The driver opens the HUD and, with no step on the phone, immediately sees the basic stats: the
current speed (once there is a satellite fix), the current time, the phone's battery (and the
glasses' where the platform allows), and the compass direction of travel. This works whether or
not Google Maps is open.

**Why this priority**: The owner's first requirement: the speedometer must work immediately when
the HUD is opened. It extends the validated Phase 1 speedometer with the other everyday stats.

**Independent Test**: With the companion waiting and no map app open, open the HUD and check that
within 2 seconds it shows the basic stats (speed or "--" indoors, time, phone battery, direction or
"--"); walk outdoors and check the direction follows the way you face while moving.

**Acceptance Scenarios**:

1. **Given** the companion is waiting and no map app is open, **When** the driver opens the HUD,
   **Then** the Basic view appears within 2 seconds, with no step on the phone.
2. **Given** the Basic view, **When** there is a satellite fix and the vehicle moves, **Then** speed
   updates as in Phase 1 and the direction shows one of N, NE, E, SE, S, SW, W, NW.
3. **Given** the Basic view, **When** the vehicle stops, **Then** speed shows 0 and the direction
   keeps the last direction of travel (the car hasn't turned), until GPS becomes unavailable.
4. **Given** the Basic view, **When** a minute passes, **Then** the time on the HUD follows the
   phone's clock (12- or 24-hour as set on the phone).
5. **Given** GPS is unavailable, **When** the Basic view is shown, **Then** speed and direction show
   "--" while time and battery keep showing.

---

### User Story 2 - The navigation guide appears when I start a route (Priority: P2)

When the driver starts navigation in Google Maps, the HUD switches by itself to the Navigation view:
speed, distance to the next action, the next action, total distance left and ETA. It stays there
while navigation runs, even with Google Maps in the background or the phone locked. When the route
ends, the HUD goes back to the Basic view.

**Why this priority**: The owner's second requirement, and the constitution's precedence rule (an
active navigation session takes precedence over the foreground app, §5.2).

**Independent Test**: With the HUD in the Basic view, start Google Maps navigation (simulated drive
on the bench), check the Navigation view appears within 2 seconds; put another app in front and
lock the phone, check the Navigation view stays; end navigation, check the Basic view returns
within 2 seconds.

**Acceptance Scenarios**:

1. **Given** the Basic view, **When** a Google Maps navigation session starts, **Then** the HUD shows
   the Navigation view within 2 seconds.
2. **Given** the Navigation view, **When** another app is in front or the phone is locked for any
   time, **Then** the Navigation view stays and keeps updating.
3. **Given** the Navigation view, **When** the driver reaches the destination, **Then** the HUD shows
   "Arrived" with the arrive icon for about 5 seconds and then returns to the Basic view.
4. **Given** the Navigation view, **When** the driver stops navigation before arriving, **Then** the
   HUD returns to the Basic view within 2 seconds.
5. **Given** the HUD is opened while navigation is already running, **When** it connects, **Then**
   it shows the Navigation view directly.
6. **Given** the Navigation view, **When** navigation information is missing or out of date,
   **Then** the missing item is hidden rather than shown stale or guessed (constitution §3.4), and
   speed keeps working.

---

### User Story 3 - The phone rests when the HUD is closed (Priority: P3)

When the HUD is closed (or stays disconnected) and no navigation is running, the system goes to
Standby: no location collection, no updates, minimal background work. Opening the HUD brings it
straight back to the Basic view.

**Why this priority**: Battery and privacy: GPS should not run when nobody is looking at the HUD
(constitution §1.3, §6.2).

**Independent Test**: Close the HUD; after the grace period check the phone log shows location off
and no updates. Reopen the HUD and check the Basic view (with speed) returns within 2 seconds.

**Acceptance Scenarios**:

1. **Given** the Basic view, **When** the HUD is closed or disconnected for longer than the grace
   period, **Then** the system enters Standby and location collection stops.
2. **Given** a brief disconnection (shorter than the grace period), **When** the HUD reconnects,
   **Then** the current view resumes with no gap in GPS (Phase 1 alert rules still apply).
3. **Given** Standby, **When** the driver opens the HUD, **Then** the Basic view appears within
   2 seconds and speed follows as soon as there is a fix.
4. **Given** navigation is running and the HUD is closed, **When** the HUD is reopened, **Then** the
   Navigation view appears directly.

---

### User Story 4 - Know the switching is reliable (Priority: P4)

The tester checks on hardware that every view and state change happens by itself within 2 seconds,
that brief interruptions never switch views, and that the phone uses no location in Standby.

**Why this priority**: Phase 2's own scope ends with "validate automatic mode transitions"
(constitution §7.2). It checks P1–P3 rather than adding behaviour.

**Independent Test**: Run the validation procedures (SC-001 to SC-008) on the bench with simulated
drives where needed and record results in the Phase 2 validation report.

**Acceptance Scenarios**:

1. **Given** each transition in the state table (FR-006), **When** its trigger happens, **Then** the
   record shows the new state within 2 seconds.
2. **Given** each result, **When** it is recorded, **Then** it lists its test conditions.

---

### Edge Cases

- **Glasses battery**: the RayNeo SDK gives apps no glasses battery level (Phase 1 research R1). The
  glasses battery is shown only if a supported way to read it appears; otherwise it is hidden and
  the phone battery is shown alone.
- **Direction when stopped or crawling**: below a minimum speed the direction of travel is
  unreliable; the last direction from moving is kept until GPS becomes unavailable.
- **Direction without GPS**: "--". A magnetic compass is not used in Phase 2 (the glasses' and
  phone's orientation may differ from the car's).
- **Navigation notification lingering after arrival**: arrival and "did we get you there?"
  notifications (Phase 0) do not count as active navigation.
- **Rerouting**: the Navigation view stays during a reroute; values update when Maps updates them.
- **Navigation information format**: Maps' text depends on the phone language (Phase 0 C05/C06,
  Chinese and English formats seen); the view shows what can be read reliably and hides the rest.
- **Next action not recognised**: if the maneuver can't be identified, the distance is shown with a
  neutral "continue" marker rather than a guessed arrow.
- **Notification access missing**: navigation can't be detected; the HUD stays in the Basic view and
  the phone app names the setting to allow.
- **HUD closed during navigation**: navigation keeps being tracked (cheaply, from notifications)
  while GPS stops after the grace period; reopening shows the Navigation view.
- **Rapid start/stop of navigation**: the view settles on the latest state within 2 seconds without
  flicker.
- **Privacy**: destination names, addresses and the account email appear in Maps notifications
  (Phase 0 C05); they must never be logged, stored or shown.

## Requirements *(mandatory)*

### Functional Requirements

**Starting and stopping**

- **FR-001**: Opening the HUD MUST start the Basic view and speed collection immediately, with no
  step on the phone, whether or not a map app is open.
- **FR-002**: When the HUD has been closed or disconnected for longer than a grace period, and the
  driver has not turned speed on by hand, the system MUST enter Standby: location off, no updates,
  minimal background work (constitution 2.0.0 §1.3).
- **FR-003**: A disconnection shorter than the grace period MUST NOT stop location or change the
  view; the Phase 1 disconnection alert and recovery rules apply unchanged.
- **FR-004**: The phone app MUST keep a manual "speed on/off" control, and show the current state
  (Standby, Basic, Navigation).

**Basic view**

- **FR-005**: The Basic view MUST show speed (Phase 1 rules: validity, smoothing, 3 s expiry, unit
  from the phone app), the current time from the phone's clock in the phone's 12/24-hour format,
  the phone battery percentage, the glasses battery percentage where the platform offers a
  supported way to read it, and the direction of travel as N, NE, E, SE, S, SW, W or NW.
- **FR-006**: The system MUST implement an explicit state machine with the states IDLE (Standby),
  CRUISING (Basic view) and NAVIGATING (Navigation view), and these transitions:

  | Current state | Trigger | Next state |
  |---|---|---|
  | IDLE | HUD opened (or speed turned on by hand) | CRUISING, or NAVIGATING if navigation is active |
  | IDLE | Navigation starts while the HUD is closed | IDLE (navigation is tracked; no GPS) |
  | CRUISING | Navigation starts | NAVIGATING |
  | CRUISING | HUD absent for longer than the grace period | IDLE |
  | NAVIGATING | Navigation ends | CRUISING |
  | NAVIGATING | HUD absent for longer than the grace period | IDLE (navigation still tracked) |

- **FR-006a**: On arrival the HUD MUST show "Arrived" with the arrive icon for about 5 seconds, then
  the Basic view; when navigation is stopped before arrival it MUST return to the Basic view within
  2 seconds. If arrival can't be told apart from a stop, the HUD returns to the Basic view directly.
  Arrival is recognised when the route notification goes away after an arrive or destination icon
  or with at most 50 m left, **and also** while the notification stays up: an arrive or destination
  icon, at most 100 m left, no Maps update for 5 seconds and the car stopped for 5 seconds (Maps
  shows its arrival screen and stops updating until the driver exits; at a crawl it is also silent
  for 5 s while still approaching). The frozen notification is then ignored; a new Maps update
  brings the Navigation view back. A sudden drop to 0 m left from more than 200 m is a Maps glitch
  during a route start or reroute and MUST NOT count as arrival.
- **FR-007**: The direction MUST come from the GPS direction of travel, only from valid fixes while
  moving above a minimum speed; while stopped the last direction is kept; without valid GPS it is
  "--". It MUST NOT be inferred from positions or from a magnetic sensor in Phase 2 (§3.4).

**Navigation detection and view**

- **FR-008**: The system MUST detect an active Google Maps navigation session from Maps' ongoing
  navigation notification, without root or undocumented interfaces (constitution §3.2, §4.5), and
  MUST NOT treat arrival or feedback notifications as active navigation.
- **FR-009**: An active navigation session MUST take precedence over the foreground app: the
  Navigation view stays while another app is in front or the phone is locked (constitution §5.2).
- **FR-010**: The Navigation view MUST show speed, distance to the next action, the next action,
  total distance left and ETA (owner decision: the full guide in Phase 2, merging the
  constitution's Phase 3 and bringing forward distance left and ETA from Phase 5).
- **FR-010a**: The next action MUST be shown as a recognisable directional icon (left, right, slight
  and sharp turns, U-turn, straight, merge, ramp or highway exit, roundabout with its exit
  direction, arrive), with the highway exit number when Maps gives one (constitution §1.1). An
  action the system can't recognise MUST be shown as a neutral marker with its distance, never a
  guessed arrow.
- **FR-010b**: Each HUD item with a unit MUST have its own unit setting in the phone app's Units
  section: speed (mph or km/h), distance to the next action (ft/mi or m/km) and distance left (mi or
  km), each independent of the others (default mph and imperial). Distances are converted from what
  Maps reports in the phone's language and rounded the way a car HUD does (for example 0.3 mi,
  500 ft, 1.2 km, 200 m). A change reaches the HUD within 2 seconds.
- **FR-010c**: ETA MUST be shown as a clock time in the phone's 12/24-hour format. Distance left uses
  its own unit setting (FR-010b).
- **FR-010d**: The navigation items MUST follow Maps as it updates during the drive, appearing on
  the HUD within 2 seconds of Maps posting a change.
- **FR-011**: Each navigation item MUST be hidden when missing or older than its freshness limit,
  never shown stale or guessed (constitution §3.4); speed MUST keep working if navigation data
  fails (constitution §6.3).
- **FR-012**: Every view change MUST appear on the HUD within 2 seconds of its trigger
  (constitution §6.1), without flicker on rapid changes.

**Robustness and privacy**

- **FR-013**: The state MUST NOT change because of a vehicle stop, temporary GPS loss, the phone
  locking, another app in front, or a disconnection shorter than the grace period (§5.3, §5.4).
- **FR-014**: The phone app MUST show whether notification access is granted and name the setting if
  not; without it the HUD stays in the Basic view.
- **FR-015**: Destination names, addresses, account details and other notification content not
  needed for the Navigation view MUST NOT be stored, logged, sent to the HUD or shown (Phase 0 C05).
- **FR-016**: Navigation detection MUST be built so other map apps can be added later without
  changing the state machine or the HUD (constitution §4.6).

**HUD layout**

- **FR-017**: In the Basic view speed MUST be the dominant element. In the Navigation view speed (on
  the left) and the next-action arrow with its distance (on the right) MUST have equal weight, at
  the same size; distance left and ETA are smaller. In the Navigation view the basic stats (time,
  phone battery, glasses battery where available, direction) stay as a small top line. Both views
  keep the other items small, with no animations and no controls (Phase 1 decision; constitution
  §1.4).
- **FR-018**: The Standby view, if the HUD is open but the system is in Standby (for example after a
  manual "off"), MUST show no driving information.

**Records and validation**

- **FR-019**: In test mode the phone MUST record each state change with time, trigger, previous and
  new state, and the navigation items sent, without destination names, addresses or other apps'
  names.
- **FR-020**: Phase 2 MUST be validated on hardware with results and test conditions in a
  validation report.
- **FR-021**: The phone MUST keep working with the HarmonyOS settings found in Phase 1 (location "all
  the time", launch settings) plus notification access.
- **FR-022**: On-road tests MUST have a separate person driving; transitions are validated on the
  bench with simulated drives where possible.

### Key Entities

- **Operating state**: IDLE, CRUISING or NAVIGATING, with when it was entered and the trigger.
- **Basic stats**: speed, time, phone battery, glasses battery (when available), direction of travel
  and its freshness.
- **Navigation session**: whether Google Maps navigation is active, since when, and the latest
  navigation items with the time each was read.
- **Navigation items**: distance to next action, next action, total distance left, ETA (and the
  freshness of each). No destination, address or account data.
- **State change record**: time, previous state, new state, trigger. Test mode only.

## Constitution Impact

**Resolved (2026-12-17):** the owner approved the amendment below; the constitution is now
**version 2.0.0**. The design conflicted with version 1.1.0 as follows:

- **§1.3 Standby Mode** says the system enters Standby "when no supported map application is actively
  being used and no navigation session is active". The owner's design enters Standby when **the HUD
  is closed** (or absent for the grace period) and keeps the Basic view whenever the HUD is open,
  map app or not.
- **§5.2 transition table** starts CRUISING on "Supported map application opened" and returns to IDLE
  on "Map application no longer in use". The owner's design starts CRUISING on "HUD opened" and
  returns to IDLE on "HUD absent for the grace period".
- **MVP criterion** "Closing the map without active navigation returns the system to Standby Mode"
  would change to "Closing the HUD ... returns the system to Standby Mode".
- §1.2 (Cruising shows speed when a map app is open) stays satisfied: the Basic view shows speed
  whenever the HUD is open, which includes those times.

### Amendment 2.0.0 (approved by the owner, 2026-12-17)

Version: **2.0.0** (MAJOR under the versioning policy: it redefines when the display modes apply,
Article I and V).

1. **§1.2 Cruising Mode** — "When the HUD is open without active navigation, the HUD SHALL
   continuously display the current GPS-derived speed." Additional information MAY include current
   heading, current time, phone and glasses battery level, road name, speed limit, overspeed warning
   and elevation.
2. **§1.3 Standby Mode** — "When the HUD has been closed or disconnected for longer than a short grace
   period and the driver has not turned the display on by hand, the system SHALL enter Standby Mode."
   (The four Standby duties stay unchanged.)
3. **§5.1 States** — IDLE: the HUD is not in use. CRUISING: the HUD is open without active
   navigation. NAVIGATING: an active navigation session has been detected and the HUD is open.
4. **§5.2 Transitions** — replaced by the table in FR-006. An active navigation session still takes
   precedence over the foreground application.
5. **§5.3 Runtime behaviour** — "Map opened without a destination → Display current speed" becomes
   "HUD opened without navigation → Display speed and basic stats"; "Map closed without active
   navigation → Return to Standby Mode" becomes "HUD closed beyond the grace period → Return to
   Standby Mode". Other rows unchanged.
6. **§7.2 Phase 2** — "Detect supported map application usage" becomes "Detect HUD use and navigation
   sessions"; "Automatically activate Cruising Mode" becomes "Automatically activate Cruising Mode
   when the HUD is opened".
7. **MVP acceptance criteria** — "Opening Google Maps without starting navigation automatically
   enables continuous speed display" becomes "Opening the HUD automatically enables continuous speed
   display, whether or not a map application is open"; "Closing the map without active navigation
   returns the system to Standby Mode" becomes "Closing the HUD returns the system to Standby Mode
   after the grace period".
8. **§3.2** — the foreground-map-application row stays as an optional source (not needed for the
   modes).

Justification: the driver opening the HUD is a clearer signal of intent than which app is in front,
and it lets the speedometer work without a map app (owner requirement). Alternatives considered:
keeping map-app triggers (rejected by the owner: speed must appear on opening the HUD); both
triggers (more complex, no benefit once the HUD decides). Impact: functionality — speed whenever the
HUD is open; reliability — no dependence on foreground-app detection on HarmonyOS; safety —
unchanged; maintainability — simpler state machine and one permission fewer.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Opening the HUD shows the Basic view within 2 seconds, with no step on the phone, in
  10 of 10 trials; speed appears within 2 seconds of the first valid fix.
- **SC-002**: Starting Google Maps navigation shows the Navigation view within 2 seconds in at least
  95% of trials; ending it returns the Basic view within 2 seconds.
- **SC-003**: With navigation running, another app in front or the phone locked for at least
  10 minutes never leaves the Navigation view.
- **SC-004**: Over a 30-minute session, stops of at least 5 minutes, app switches and the phone locked
  for at least 10 minutes cause no unwanted state change.
- **SC-005**: Outdoors while moving above walking pace, the direction shown matches the actual
  direction of travel (one of 8 points) in at least 90% of samples.
- **SC-006**: The HUD time matches the phone's clock to the minute, and the phone battery is within
  2 points of the phone's own reading (as Phase 1 SC-010).
- **SC-007**: After the HUD is closed for longer than the grace period with no manual "on", the phone
  records no location fixes and sends no updates, in every trial.
- **SC-008**: No destination name, address or account detail appears in any log, record, update or
  HUD view in any test.
- **SC-009**: During simulated and passenger drives, the HUD's distance to the next action, next
  action, distance left and ETA match Google Maps' own navigation display (after unit conversion
  and rounding) in at least 95% of samples, and reach the HUD within 2 seconds of Maps updating.
- **SC-010**: Every maneuver type met in the validation drives is shown with its correct icon, or
  with the neutral marker if it is not yet recognised; a wrong arrow is never shown.

## Assumptions

- **Builds on Phase 1**: companion, link and speed rules are reused; the Basic view extends the Phase 1
  speed display.
- **Grace period**: 2 minutes of HUD absence before Standby. Phase 1 found the phone can't tell a
  deliberate HUD close from a link drop (H2), so the grace period covers both; the Phase 1
  disconnection alert still fires after 5 s.
- **Map-app foreground detection is no longer needed** for the states, because the HUD being open
  decides. It is dropped from Phase 2, which also avoids the app-usage permission.
- **Direction**: 8 compass points from GPS direction of travel; minimum speed for a new direction
  about 5 km/h (3 mph), tuned in planning.
- **Time**: from the phone's clock (the glasses have no separate time source for the app).
- **Glasses battery**: hidden unless a supported way to read it exists (Phase 1 R1).
- **Navigation detection and content** use notification access, already probed in Phase 0 (C05,
  C06): distance from the title, road and exit from the text, remaining time, distance and ETA from
  the sub-text, and the maneuver from the large icon matched against a table (11 icons seen in
  Phase 0, more to be added). Phase 0 found these in Chinese and English formats.
- **Freshness of navigation items**: Maps posts updates about once a second while moving and none
  while stationary (Phase 0). Items stay valid while Maps' navigation notification is present and
  are hidden as soon as it is removed or ends.
- **Phase order**: delivering the full guide in Phase 2 changes the order of the constitution's
  phases, not its principles (§7.2 asks only that development be incremental), so no amendment is
  needed. Phase 3 in §7.2 is covered by this feature; Phase 4 and the rest of Phase 5 follow.
- **Road name**: the upcoming road name (constitution §1.1, "when available") is not part of the
  owner's list for this phase; it may be added if it fits the layout without clutter.
- **Phase 1 decisions kept**: no HUD controls, unit set in the phone app, manual HUD reopening after a
  link drop, HarmonyOS location "all the time" and launch settings, battery run deferred.
- **Out of scope**: speed limits, overspeed warnings and lane guidance (Phase 5); readability study
  and battery optimisation (Phase 4); other map apps (later, through the adapter of FR-016).
