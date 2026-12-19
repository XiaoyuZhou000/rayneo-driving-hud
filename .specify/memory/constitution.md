# Universal Driving HUD for RayNeo iO Constitution

## Project Vision

The project aims to transform RayNeo iO smart glasses into a universal automotive-style Head-Up
Display (HUD), providing real-time driving information and turn-by-turn navigation guidance
without requiring vehicle-specific hardware integration.

The system SHALL complement existing navigation applications, initially Google Maps, rather than
replace them. It SHALL prioritize minimal visual distraction, reliable real-time information,
continuous availability, and low operational overhead.

### Normative Language

The keywords SHALL, SHALL NOT, SHOULD, SHOULD NOT, and MAY are to be interpreted as described in
RFC 2119. SHALL / SHALL NOT are mandatory; SHOULD / SHOULD NOT are strong defaults whose
deviation requires documented justification; MAY is optional.

## Core Principles

### I. Display Modes and User Experience

#### 1.1 Navigation Mode

When active navigation is detected, the HUD SHALL continuously display essential driving and
navigation information, including but not limited to:

- Current vehicle speed.
- Distance to the next navigation maneuver.
- Upcoming maneuver represented by a recognizable directional icon.
- Upcoming road or street name, when available.
- Remaining travel distance.
- Estimated remaining travel time.
- Estimated time of arrival (ETA).
- Highway exit number, when available.

Navigation information SHALL update automatically as the navigation application progresses
through the route.

#### 1.2 Cruising Mode

When the HUD is open without active navigation, the HUD SHALL continuously display the current
GPS-derived speed.

Additional information MAY include:

- Current heading.
- Current time.
- Phone and glasses battery level (phone battery only in the Companion configuration, §4.7;
  glasses battery only where the platform offers it).
- Current road name.
- Road speed limit.
- Overspeed warning.
- Elevation.

Cruising Mode SHALL NOT require an active route, a destination, or a navigation session.

#### 1.3 Standby Mode

When the HUD has been closed or disconnected for longer than a short grace period and the driver
has not turned the display on by hand, the system SHALL enter Standby Mode.

In Standby Mode, the system SHALL:

- Stop displaying driving information.
- Suspend unnecessary location updates.
- Minimize background processing.
- Reduce phone and glasses battery consumption.

#### 1.4 User Experience Principles

The HUD SHALL:

- Provide persistent information rather than temporary notification pop-ups.
- Automatically transition between operating modes.
- Minimize visual clutter.
- Prioritize readability at a glance.
- Avoid unnecessary animations and interactions.
- Require minimal manual intervention during normal operation.
- Support both imperial and metric measurement units.

The HUD SHOULD resemble a conventional automotive HUD rather than a miniature smartphone screen.

**Rationale**: A driver can only safely glance at the display; persistent, mode-appropriate, low-clutter
information that needs no interaction is the core value of the product.

### II. Functional Requirements and Prioritization

Features SHALL be classified into three priority levels:

- **P0:** Essential functionality required for the Minimum Viable Product (MVP).
- **P1:** Practical enhancements required for a mature driving experience.
- **P2:** Optional features that extend system capabilities.

| Feature | Navigation Mode | Cruising Mode | Priority |
|---|---|---|---|
| Real-time speed | Yes | Yes | P0 |
| Distance to next maneuver | Yes | No | P0 |
| Upcoming maneuver icon | Yes | No | P0 |
| Map application detection | Yes | Yes | P0 |
| Automatic mode switching | Yes | Yes | P0 |
| Persistent HUD display | Yes | Yes | P0 |
| Upcoming road name | Yes | No | P1 |
| Road speed limit | Yes | Yes | P1 |
| Overspeed warning | Yes | Yes | P1 |
| Remaining travel distance | Yes | No | P1 |
| Estimated arrival time | Yes | No | P1 |
| Highway exit number | Yes | No | P1 |
| Screen-off operation | Yes | Yes | P1 |
| Lane guidance | Yes | No | P2 |
| Current heading | Yes | Yes | P2 |
| Current road name | Yes | Yes | P2 |
| Current elevation | Yes | Yes | P2 |
| Current time | Yes | Yes | P2 |

P1 and P2 functionality SHALL NOT compromise the reliability, responsiveness, or usability of P0
functionality.

**Rationale**: Explicit priorities keep the MVP small and protect the essential speed and maneuver
display from regressions caused by optional features.

### III. Data Acquisition and Independence

#### 3.1 Independent Data Sources

Driving telemetry and navigation information SHALL be treated as independent data streams.

The system SHALL NOT depend on an active navigation session to obtain vehicle speed or other
GPS-derived information.

Whenever possible, driving telemetry SHALL be obtained directly from native Android location
services (Companion configuration) or from the official RayNeo SDK location API (Park-only
configuration, §4.1).

#### 3.2 Data Source Mapping

| Data | Preferred Source |
|---|---|
| Current speed | Android Location API (Companion); RayNeo SDK phone location (Park-only) |
| Current heading | Android Location API (Companion); RayNeo SDK phone location (Park-only) |
| Current elevation | Android Location API (Companion); RayNeo SDK phone location (Park-only) |
| Foreground map application (optional; not needed for the operating modes) | Android UsageStatsManager |
| Navigation session status | NotificationListenerService (Companion only) |
| Next maneuver distance | Navigation notification |
| Upcoming maneuver | Navigation notification and icon parsing |
| Upcoming road name | Navigation notification |
| Remaining travel distance | Navigation notification |
| Estimated arrival time | Navigation notification |
| Road speed limit | Supported map data source or external provider |
| Lane guidance | Supported navigation data source |

Data sources SHALL be validated through empirical testing before being treated as reliable.

#### 3.3 Native Android Compatibility

The Android companion application, when used, SHALL prioritize native Android APIs over Google
Play Services-dependent APIs.

The initial implementation SHOULD use Android LocationManager for location and speed acquisition
to maximize compatibility with devices that lack native Google Mobile Services, including
HarmonyOS 4.2 devices running microG.

#### 3.4 Data Integrity

The system SHALL:

- Distinguish unavailable data from valid zero values.
- Track the freshness of incoming data.
- Reject invalid or expired information.
- Avoid presenting estimated or inferred information as authoritative.
- Gracefully degrade when optional data sources are unavailable.

A missing speed limit, maneuver, or navigation instruction SHALL NOT be fabricated.

These rules SHALL apply to every location source alike, including the RayNeo SDK location API in
the Park-only configuration: validity checks, freshness limits, and no inferred speed.

**Rationale**: Speed must keep working when navigation parsing fails, and the target phone may lack
Google Mobile Services; wrong data on a HUD is worse than no data.

### IV. System Architecture

#### 4.1 Architectural Overview

The system SHALL adopt a modular architecture consisting of up to three components:

1. RayNeo HUD Application (required).
2. Android Companion Application (optional).
3. Local Communication Bridge (used only with the companion).

The system SHALL support two configurations:

- **Park-only**: the RayNeo rapp alone. Logical data flow: **RayNeo SDK phone location → RayNeo
  rapp → RayNeo iO HUD**. It provides speed and basic information only.
- **Companion**: the rapp plus the optional Android companion. Logical data flow: **Android Data
  Sources → Companion Application → Communication Bridge → RayNeo rapp → RayNeo iO HUD**. It adds
  the native GPS pipeline, phone battery, and navigation from supported map applications.

Navigation from notifications of other applications SHALL be offered only in the Companion
configuration, because the RayNeo SDK provides no notification access to a rapp.

#### 4.2 Android Companion Application

The companion application is optional. When it is installed and running, it SHALL be responsible
for:

- Acquiring GPS and driving telemetry.
- Monitoring supported map applications.
- Listening for navigation notifications.
- Parsing and normalizing navigation information.
- Managing operating modes.
- Maintaining background services.
- Handling communication and connection recovery.

The application SHOULD be implemented using Kotlin or Java.

The companion application SHALL contain logically separated modules:

- Location Service.
- Navigation Parser.
- Application State Monitor.
- HUD State Manager.
- Communication Service.

#### 4.3 Local Communication Bridge

The communication bridge SHALL transfer normalized driving and navigation information between
the Android companion application and the RayNeo application.

Local HTTP and WebSocket communication SHALL be evaluated as preferred transport mechanisms.

The final transport mechanism SHALL be selected based on verified RayNeo SDK capabilities,
reliability, latency, and power consumption.

The communication protocol SHALL:

- Support lightweight structured messages.
- Minimize unnecessary data transmission.
- Support connection recovery.
- Prevent outdated information from being displayed.
- Avoid unnecessary external network dependencies.

#### 4.4 RayNeo HUD Application

In the Companion configuration, the RayNeo application SHALL primarily serve as the presentation
layer. In the Park-only configuration it SHALL also acquire location through the official RayNeo
SDK and run the speed normalisation, freshness, direction and operating-mode logic itself.

Its responsibilities SHALL include:

- Rendering driving information.
- Rendering navigation instructions.
- Updating HUD layouts according to the current operating mode.
- Managing display lifecycle.
- Handling unavailable or expired data.
- Recovering gracefully from communication interruptions. Where the platform ends the
  application on a disconnection and offers no supported way to restart it, recovery MAY rely on
  the driver reopening the HUD, as set out in §5.3.

The application SHOULD be implemented using TypeScript and the official RayNeo rapp SDK.

In the Companion configuration, business logic SHALL remain within the Android companion
application whenever practical. Logic needed by both configurations (speed normalisation,
freshness, direction) SHOULD follow one specification so that both behave the same.

#### 4.5 Architectural Constraints

The core system SHALL NOT require:

- A cloud server.
- A paid Google Maps API subscription.
- Custom route-planning algorithms.
- Vehicle-specific hardware.
- OBD-II integration.
- Root access.
- Modified glasses firmware.

The official RayNeo SDK SHALL be preferred over reverse-engineered Bluetooth protocols.

Alternative communication mechanisms MAY be considered if official SDK limitations prevent
essential functionality, subject to explicit architectural review.

#### 4.6 Extensibility

Google Maps SHALL be the initial supported navigation application.

Navigation-specific integrations SHOULD be implemented through interchangeable adapters to
support future integration with:

- Waze.
- Amap.
- Other compatible navigation applications.

Navigation provider-specific logic SHALL NOT be tightly coupled with HUD rendering or driving
telemetry acquisition.

#### 4.7 Configuration Selection and Disclosure

- The rapp SHALL use the Companion configuration whenever the companion answers on the local link,
  and the Park-only configuration otherwise, switching without a restart of the HUD.
- Data from the two configurations SHALL NOT be mixed silently: the HUD shows one source at a time,
  and the active configuration SHALL be discoverable by the user (for example in the settings).
- The HUD, the store listing, and the rapp's phone intro and settings pages SHALL NOT imply that a
  feature works in a configuration where it does not. The intro and settings pages SHALL explain
  briefly that Google Maps navigation and phone battery need the optional HUD Companion, and MAY
  link to where it can be obtained. Such explanations SHALL NOT appear on the glasses while driving.
- Map services that require a paid or vehicle-specific commercial licence (for example Mapbox for
  vehicle applications) SHALL NOT be used in the core system (§4.5).

**Rationale**: Keeping logic on the phone and rendering on the glasses isolates the parts most likely
to change (notification formats, providers, transport) and avoids paid, cloud, or hardware
dependencies. A Park-only configuration lets the rapp be useful on its own, while honest
disclosure keeps users from expecting navigation where the platform cannot provide it.

### V. Operating Modes and State Management

#### 5.1 State Machine

The system SHALL implement an explicit state machine with three primary operating states:

- **IDLE:** The HUD is not in use (closed, or disconnected beyond the grace period).
- **CRUISING:** The HUD is open without active navigation.
- **NAVIGATING:** An active navigation session has been detected and the HUD is open.

#### 5.2 State Transition Rules

| Current State | Trigger | Next State |
|---|---|---|
| IDLE | HUD opened (or display turned on by hand) | CRUISING, or NAVIGATING if navigation is active |
| IDLE | Navigation started while the HUD is closed | IDLE (navigation is tracked; no location updates) |
| CRUISING | Navigation started | NAVIGATING |
| CRUISING | HUD absent for longer than the grace period | IDLE |
| NAVIGATING | Navigation ended | CRUISING |
| NAVIGATING | HUD absent for longer than the grace period | IDLE (navigation still tracked) |

An active navigation session SHALL take precedence over foreground application status.

#### 5.3 Expected Runtime Behavior

| Scenario | Expected Behavior |
|---|---|
| HUD opened without navigation | Display speed and basic information |
| Navigation started | Display speed and navigation information |
| Destination reached | Return to Cruising Mode |
| Another application opened during navigation | Maintain Navigation Mode |
| Phone screen locked during navigation | Maintain Navigation Mode |
| Phone screen locked during cruising | Preserve the established driving session where supported |
| Vehicle temporarily stopped | Display zero speed without terminating the session |
| GPS signal lost | Display unavailable speed |
| Navigation information expired | Hide outdated navigation instructions |
| Glasses disconnected | Suspend HUD transmission |
| Glasses reconnected | Restore the current valid operating state automatically where the platform allows; otherwise alert the driver on the phone that the HUD needs reopening, to be done only when the vehicle is stopped |
| HUD closed beyond the grace period | Return to Standby Mode |

#### 5.4 Background Operation

The Android companion application SHOULD use appropriate foreground services to maintain location
acquisition and navigation monitoring when required. In the Park-only configuration, location is
available only while the rapp runs; its behaviour with the phone locked SHALL be validated before
it is relied on (§7.1).

Background operation SHALL comply with Android permission requirements and operating system
restrictions.

The system SHALL account for manufacturer-specific battery management behavior, particularly on
HarmonyOS devices.

Automatic session termination SHALL NOT be triggered solely by temporary vehicle stops or
transient communication failures.

**Rationale**: An explicit, table-driven state machine makes automatic mode switching predictable and
testable, and prevents the HUD from dropping out at red lights or brief disconnects.

### VI. Performance, Reliability, and Safety

#### 6.1 Performance Targets

The following metrics SHALL serve as initial engineering targets and SHALL be validated against
physical hardware.

| Metric | Target |
|---|---|
| GPS sampling frequency | 1–2 Hz |
| Speed display refresh frequency | 1–2 Hz |
| Navigation update mechanism | Event-driven |
| End-to-end data transmission latency | ≤ 500 ms |
| Operating mode transition latency | ≤ 2 seconds |
| GPS data expiration threshold | 3 seconds |
| Additional external network dependency | None for core functionality |
| Supported speed units | MPH and km/h |
| HUD presentation | Persistent display |

Performance targets MAY be revised based on measured hardware limitations, provided that the
changes are documented and do not undermine essential functionality.

#### 6.2 Resource Efficiency

The system SHALL:

- Avoid unnecessary polling.
- Prefer event-driven navigation updates.
- Avoid transmitting unchanged data when practical.
- Suspend unnecessary services during Standby Mode.
- Minimize CPU, memory, Bluetooth, and battery usage.
- Balance display refresh frequency against power consumption.

#### 6.3 Fault Tolerance

The system SHALL gracefully handle:

- GPS signal loss.
- Navigation notification format changes.
- Missing or incomplete navigation information.
- Background service termination.
- Communication interruptions.
- Glasses disconnection.
- Application restarts.
- Temporary permission or resource unavailability.

A failure in navigation data acquisition SHALL NOT unnecessarily interrupt valid speed display.

Where the platform ends the RayNeo application on glasses disconnection and offers no supported
way to restart it, graceful handling SHALL mean that the companion application (Companion
configuration) keeps the current operating state and alerts the driver that the HUD needs
reopening, to be done only when the vehicle is stopped (§5.3, §6.4). In the Park-only
configuration the rapp restarts in Cruising Mode when reopened.

#### 6.4 Safety and Visual Distraction

The HUD SHALL be treated as a supplementary driving information system rather than a
safety-critical vehicle instrument.

The system SHALL:

- Prioritize essential information over visual complexity.
- Avoid obstructing the user's field of view.
- Avoid requiring manual interaction while driving.
- Clearly distinguish unavailable information from valid information.
- Immediately suppress navigation instructions identified as invalid or outdated.
- Never represent GPS-derived speed as a guaranteed replacement for the vehicle's speedometer.

Initial testing SHALL be conducted in stationary, simulated, walking, or passenger-operated
environments before evaluating real-world driving usage.

**Rationale**: The device is worn while driving on battery-limited hardware; measurable targets,
graceful degradation, and conservative safety rules keep it useful without becoming a hazard.

## VII. Technical Validation and Development Strategy

### 7.1 Mandatory Feasibility Validation

Before committing to the complete system architecture, the following capabilities SHALL be
empirically validated:

| Technical Capability | Criticality |
|---|---|
| Persistent HUD rendering through the official SDK | Critical |
| HUD operation while Google Maps is in the foreground | Critical |
| Local HTTP or WebSocket communication | Critical |
| Continuous real-time HUD updates | Critical |
| Google Maps navigation notification accessibility | High |
| Navigation maneuver and distance extraction | High |
| Background location acquisition on HarmonyOS | High |
| Screen-off operation | High |
| Glasses display timeout management | High |
| Automatic rapp activation | Medium–High |
| Continuous-display battery consumption | Medium–High |

Unverified SDK capabilities SHALL NOT be assumed to be available.

### 7.2 Incremental Development

Development SHALL proceed incrementally, prioritizing technical feasibility and reusable
components.

**Phase 0 — Technical Feasibility**

- Initialize the official RayNeo SDK development environment.
- Render static content on the glasses.
- Validate persistent display behavior.
- Validate local communication.
- Inspect Google Maps navigation notification payloads.

**Phase 1 — GPS Speedometer**

- Implement native Android location acquisition.
- Extract and normalize GPS-derived speed.
- Transmit real-time speed to the glasses.
- Implement persistent speed display.
- Validate background operation and power consumption.

**Phase 2 — Application Detection and State Management**

- Detect HUD use and navigation sessions.
- Implement the operating state machine.
- Automatically activate Cruising Mode when the HUD is opened.
- Implement Standby Mode and resource management.
- Validate automatic mode transitions.

The former Phase 3 (Navigation Integration) was delivered within Phase 2, together with distance
left, ETA and highway exit number from the former Phase 5 (amendment 3.0.0).

**Phase 2 close-out — Road Validation**

- Validate speed, turns, arrival, direction, daylight readability, a 30-minute stop, screen-off
  use, and recovery after a connection drop on real roads.
- All driving tests SHALL be performed with a separate driver; the tester is a passenger.

**Phase 3 — Park-only Configuration and the Split**

- Run a feasibility spike on the RayNeo SDK location API (speed present, accuracy, lag, operation
  with the phone locked, error behaviour) and record a go / no-go decision.
- Implement the Park-only configuration, configuration selection and disclosure (§4.7), and the
  rapp's phone intro and settings pages.
- Validate both configurations independently: startup, permissions, stale data, disconnection,
  and switching between them.

**Phase 4 — First Release**

- Set the release scope from validated results; describe only features that work in the packaged
  release.
- Prepare and submit the signed RayNeo Park package with accurate screenshots and privacy
  information.
- Publish the HUD Companion on GitHub Releases, built by automated pipelines (beta and stable).
- Publish the source under the MIT licence after auditing the repository and its history for keys,
  credentials, personal location data and test logs.

**Phase 5 — Post-launch Iteration**

- Optimize battery consumption, speed latency, maneuver icon coverage and readability based on
  road tests and user feedback.
- Evaluate speed limits and overspeed warnings, lane guidance, additional navigation providers,
  and in-app navigation, each within §4.5.

## MVP Acceptance Criteria

Article VII §7.3. The MVP SHALL be considered complete only when:

- Opening the HUD automatically enables continuous speed display, whether or not a map application
  is open, in every configuration the release offers.
- With the HUD Companion, starting Google Maps navigation automatically enables Navigation Mode.
- The HUD displays current speed and, with the HUD Companion, distance to the next maneuver and the
  upcoming maneuver.
- Ending navigation returns the HUD to Cruising Mode when appropriate.
- Closing the HUD returns the system to Standby Mode after the grace period.
- Temporary vehicle stops do not terminate the HUD session.
- Invalid or expired information is not displayed as current information.
- Core functionality operates without a cloud server or paid navigation API.
- All P0 functionality has been validated on physical RayNeo iO hardware, in each configuration
  the release offers.
- The release describes truthfully which features need the HUD Companion (§4.7).

## Governance

This Constitution SHALL serve as the authoritative source of project principles, architectural
constraints, and essential functional requirements.

All specifications, implementation plans, architectural decisions, and development tasks SHALL
comply with this Constitution.

### Deviations and Amendments

Any deviation SHALL:

1. Identify the affected constitutional requirement.
2. Explain the technical justification.
3. Evaluate available alternatives.
4. Document the impact on functionality, reliability, safety, and maintainability.
5. Receive explicit project owner approval.

Approved amendments SHALL be recorded in this document with an updated version and
Last Amended date.

### Amendment History

- **1.1.0 (2026-12-17)**: §5.3 "Glasses reconnected", §4.4 and §6.3 allow recovery by the driver
  reopening the HUD where the platform gives no supported automatic restart. Approved by the
  project owner on 2026-12-17. Source: Phase 0 feasibility report, Constitution conflicts item 1
  (RayNeo AI 1.1.2 ends the rapp on a Bluetooth drop and nothing documented restarts it;
  run 20261217-0128-P3-link).
- **2.0.0 (2026-12-17)**: Display modes follow the HUD, not the foreground map application:
  Cruising Mode when the HUD is open (§1.2, §5.1–§5.3), Standby after the HUD has been absent for a
  grace period (§1.3), §7.2 Phase 2 and the MVP criteria updated, the foreground-app data source
  made optional (§3.2). Approved by the project owner on 2026-12-17. Source: Phase 2 spec,
  Constitution Impact (owner requirement that speed appear as soon as the HUD is opened).
- **3.0.0 (2026-12-18)**: The Android companion becomes optional: two configurations, Park-only
  (the rapp acquires location through the RayNeo SDK and runs the speed logic) and Companion
  (§4.1, §4.2, §4.4, new §4.7); data rules apply to every source (§3); configuration-aware
  background and disconnection rules (§5.4, §6.3); phone battery and navigation only with the
  companion (§1.2, MVP criteria); §7.2 Phases 3–5 replaced by road validation, the Park-only split,
  the first release and post-launch iteration. Approved by the project owner on 2026-12-18. Source:
  owner's release plan, specs/roadmap.md.

### Versioning Policy

The constitution version SHALL follow semantic versioning:

- **MAJOR:** Backward-incompatible removal or redefinition of a principle or governance rule.
- **MINOR:** A new principle or section, or materially expanded guidance.
- **PATCH:** Clarifications, wording, and typo fixes with no change in meaning.

### Compliance Review

Every implementation plan SHALL pass the "Constitution Check" gate before design work begins and
again after design. Any violation SHALL be listed with its justification under the plan's
complexity tracking, following the deviation procedure above.

Technical assumptions SHALL be validated before implementation decisions become permanent.

Unverified capabilities SHALL be tracked as feasibility risks rather than treated as established
functionality.

Simplicity, reliability, safety, and maintainability SHALL take precedence over feature quantity.

**Version**: 3.0.0 | **Ratified**: 2026-12-16 | **Last Amended**: 2026-12-18 | **Status**: Draft
