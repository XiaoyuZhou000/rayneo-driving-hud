# Research: Phase 2 — HUD Modes, State Management and Navigation Guide

Decisions for the plan's open technical questions. Evidence comes from the Phase 0 feasibility
report (C05, C06: notification fields, formats and icons), the Phase 1 validation report (link,
HarmonyOS freezer, glasses input, deploy rules) and constitution 2.0.0.

## R1. Detecting an active navigation session

- **Decision**: a `NotificationListenerService` in the companion follows notifications from
  `com.google.android.apps.maps`.
  - **Active navigation**: a Maps notification that is ongoing, has category `navigation` and
    channel `1_foreground_1` (the route channel seen in Phase 0) is present.
  - **Ended**: that notification is removed.
  - **Not navigation**: the "starting navigation" placeholder ("正在启动导航…") counts as navigation
    starting, with the guide items empty. The "continue navigation" prompt and the post-arrival
    feedback notification come on other channels or aren't ongoing, so they're ignored.
- **Rationale**: Phase 0 captured 302 driving route notifications this way, all on that channel and
  category (C05). The constitution names notifications as the source of navigation status (§3.2).
  No root and no undocumented interface are involved (§4.5).
- **Alternatives considered**:
  - Accessibility (screen reading): heavier, fragile, and it would read the map screen.
  - Foreground-app checks: they can't tell navigation from browsing the map, and amendment 2.0.0
    made them unnecessary.
- **Permission**: "Notification access" for the companion. The app opens the system page for it
  and shows whether it's granted (FR-014). Phase 0 proved it works on this phone with microG Maps.

## R2. Reading the guide items from the notification

- **Decision**: a pure `NavParser` turns the notification's extras into navigation items. It keeps
  only numbers, units, times and an exit number, and throws the rest of the text away (FR-015).

  | Item | Source (Phase 0 C06) | Patterns handled |
  |---|---|---|
  | Distance to next action | `android.title` | `280 米`, `1.2 公里`, `500 ft`, `0.3 mi`, `200 m`, `1.2 km`; empty → "now" (Phase 0 decision) |
  | Exit number | `android.text`, before the road | `17 号出口`, `Exit 17`, `Exit 17A` |
  | Distance left | `android.subText`, the part with a distance unit | same units as above |
  | ETA | `android.subText`, the part with a clock time | `预计00:11到达`, `ETA 12:11`, `12:11 PM ETA`, `arrive at 12:11` |
  | Remaining time | `android.subText`, the part with minutes or hours | parsed but not shown in Phase 2 (constitution §1.1, deferred P1 item) |

  The sub-text is split on its `·` (or `•`) separators, and each part is classified by its
  pattern, not by position, so a reordered or shortened line still parses. A part that matches
  nothing makes its item null, so it's hidden (FR-011). The parser logs only which item failed and
  the text length, never the text.
- **Rationale**: Phase 0 found the items in these fields 100% of the time in driving, in Chinese
  and English formats. Classifying by pattern survives the Maps layout differences between
  languages.
- **Road name**: parsed out and discarded. It's not in the owner's list (spec Assumptions) and it
  identifies places.

## R3. Recognising the next action (maneuver icon)

- **Decision**: hash the large icon the way the Phase 0 probe did: draw it to a bitmap, PNG-encode
  it, SHA-256. Look the hash up in a table bundled with the app as JSON, mapping hash to maneuver
  id. It starts with the 10 hashes from Phase 0 C06:

  | Hash prefix | Maneuver id |
  |---|---|
  | `225c6790a4a9` | `straight` |
  | `ca320cb517ef` | `turn-right` |
  | `dd0f0d243f72` | `turn-left` |
  | `7304032db24c` | `destination-ahead` |
  | `cf8d2219c192` | `arrive-right` |
  | `bf49a6cdd5ab` | `arrive-left` |
  | `e4352bcc6384` | `exit-right` |
  | `c61aa3ebd862` | `merge` |
  | `914aeb149309` | `roundabout-left` |
  | `a717ced8d0bf` | `roundabout-straight` |

  An unknown hash gives `unknown`, which the HUD draws as the neutral marker (FR-010a). In test
  mode the unknown icon's PNG is saved for extending the table. These are plain arrows with no
  personal data.
- **Extending the table**: owner decision 2026-12-18: on real passenger drives in test mode. Each
  saved unknown icon is labelled after looking at it (`tools/icons.mjs`), instead of building route
  files for bench drives.
- **Rejected 2026-12-18 — shape matching against Material Symbols**: an offline check (validation
  report, V8) named only 6 of the 10 known Maps icons correctly. Maps' exit icon matched Material's
  `turn_right` better than the real turn did, so no threshold avoids wrong arrows. The two icon
  families are different designs, and downloaded files can never give Maps' exact fingerprints.
- **Rationale**: Phase 0 found each maneuver's icon byte-identical every time. A table is the
  simplest reliable method, with no OCR or ML.
- **Risk**: a Maps update that redraws icons makes them all `unknown` (neutral marker, never a wrong
  arrow) until the table is rebuilt. Test mode makes rebuilding quick. Recorded in the report.

## R4. Distance units and rounding

- **Decision**: parse every distance to metres, then format in the driver's unit system (Phase 1
  setting):
  - **Imperial**: under 0.1 mi → feet, rounded to 50 ft (to 10 ft under 100 ft); under 10 mi →
    miles to 0.1; otherwise whole miles.
  - **Metric**: under 1 km → metres, rounded to 50 m (to 10 m under 100 m); under 10 km → km to
    0.1; otherwise whole km.
  - "Now" (empty distance at a maneuver point) shows as "now".
- **Rationale**: matches how car HUDs and Maps itself round (FR-010b). Converting avoids showing
  Maps' metric values to a driver who chose mph.

## R5. Direction of travel

- **Decision**: from `Location.bearing` on accepted fixes (Phase 1 validity rules) with `hasBearing`
  and speed ≥ 1.4 m/s (5 km/h).
  - Mapped to 8 sectors of 45°, centred on N, NE, … NW, with 5° of hysteresis so a road near a
    boundary doesn't flicker.
  - Below 1.4 m/s the last direction is kept. When speed becomes unavailable (Phase 1 3 s expiry),
    direction becomes null and shows as "--".
  - No magnetometer (FR-007).
- **Privacy**: only the 8-point label goes into the test log, not the raw bearing. Together with
  speed, a per-second bearing would let a route be reconstructed.

## R6. Time and battery

- **Decision**: the phone formats the time (`DateFormat.is24HourFormat` → `14:05` or `2:05 PM`) and
  sends it in each state message. Heartbeats run every second, so the minute changes on the HUD
  within about 1 s.
  - **Glasses battery**: still `null` (Phase 1 R1). The HUD shows the phone battery only.
- **Rationale**: the phone is the single clock (spec Assumptions), and preformatted text keeps
  locale logic off the HUD (§4.4, presentation only).

## R7. State machine and grace period

- **Decision**: a pure `ModeMachine` with the states IDLE, CRUISING and NAVIGATING, the transitions
  of spec FR-006, and an arrival overlay.
  - **Inputs**: HUD hello, HUD disconnect (and reconnect), grace timer expiry, navigation
    start/update/end (with an arrival flag), manual on/off.
  - **Outputs**: location on or off, and the HUD view: `standby`, `basic`, `navigation` or `arrived`.
  - **Grace period**: 120 s after the HUD disconnects with no manual "on"; then IDLE and location
    off. Navigation keeps being tracked from notifications, which costs nothing extra.
  - **Arrival**: if navigation ends while the latest maneuver is `arrive-left`, `arrive-right` or
    `destination-ahead`, or distance left was ≤ 50 m, show `arrived` for 5 s, then `basic`.
    Otherwise go to `basic` directly (FR-006a).
  - **Frozen notification at the destination** (added 2026-12-18 after V2, run 20261218-004323):
    Maps showed its arrival screen at 90 m left and stopped updating its notification, but kept it
    up for 19 s until the driver exited. So an arrive or destination icon with ≤ 100 m left and no
    update for 5 s also counts as arrival; the frozen notification is ignored afterwards, and a new
    update resumes the route (for example after waiting at a light just short of the destination).
    V3 (run 20261218-012329, 7 km/h) showed that Maps reposts only when the shown distance changes,
    so it is silent for 5 s while crawling; the rule now also needs the car stopped for 5 s. The
    same run showed Maps posting "0 m left" for an instant at route starts and reroutes; a drop to
    0 from over 200 m is ignored.
  - **Flicker**: view changes inside 500 ms of each other are merged, and the latest wins (FR-009).
- **Relation to Phase 1 sessions**: a Phase 1 "session" becomes the time with location on (CRUISING
  or NAVIGATING). Session summaries and test logs keep that meaning. Phase 1's "end session"
  becomes the manual "off".

## R8. Protocol additions

- **Decision**: extend the Phase 1 `state` message with new optional fields only, so `proto` stays
  1 (contract versioning rule):
  - `view`: `standby` | `basic` | `navigation` | `arrived`.
  - `time`: preformatted text.
  - `heading`: one of the 8 labels, or `null`.
  - `nav`: `null`, or an object with `next` {`text`, e.g. "0.3 mi" / "now", or `null`}, `action`
    (maneuver id or `unknown`), `exit` (text or `null`), `left` (text or `null`) and `eta` (text or
    `null`).

  Distances are sent already formatted (R4), so the HUD does no unit logic. The `session ended`
  message from Phase 1 becomes `view: standby`.
- **Pacing**: unchanged (on change, at most 2 per second, 1 s heartbeat). A navigation update counts
  as a change, so the guide reaches the HUD at once (FR-010d).

## R9. HUD layout (540 × 220)

- **Decision**:
  - **Top line** (both views, 20 px): time on the left, direction in the centre, phone icon and
    battery on the right; SIM / TEST markers next to the time.
  - **Basic view**: speed large in the centre (as in Phase 1) with its unit.
  - **Navigation view**:
    - Left half: speed and unit.
    - Right half: the maneuver arrow (stroked, drawn per maneuver id) with the distance to the next
      action under it. The arrow and speed number are the same height (owner decision, about 72 px
      numerals).
    - Exit number as small text by the arrow.
    - Bottom line (20 px): distance left and ETA.
  - **Arrived view**: the arrive icon and "Arrived".
  - **Standby view**: a small "Standby".
  - **Arrows**: stroked paths, at least 2 px, no fills (SDK glasses UI guide), drawn with
    `Custom` + `PathBuilder`, proven on the glasses in Phase 0.
  - **Neutral marker**: a small diamond outline.
  - **Hiding**: one `Custom` per view, redrawn from the latest state. Phase 1 showed that binding
    `disabled` didn't break anything after all, but showing and hiding whole nodes is untested, so
    the views stay drawn with empty strings (proven) rather than added and removed.
- **To verify on hardware** (check H3): readability of the equal-size layout and of the 20 px top
  line.

## R10. Navigation on the bench

- **Decision**: validate navigation with simulated drives, the Phase 0 / Phase 1 method:
  - Google Maps navigates in driving mode while the debug companion drives the GPS mock (GPS
    provider only).
  - Routes for new maneuvers are built as Phase 0 route files. They stay in the git-ignored
    `probe-data/routes/` and in the app folder on the phone.
- **Transition latency**: measured from the test log. The notification's post time to the state
  carrying the new view gives the phone side, and the HUD's ack gives delivery.

## R11. Carry-overs from Phase 1

- **Deploy**: stop → push → restart. Release imports need a higher version: the HUD becomes 0.3.0+3.
- **Glasses input**: none; the HUD has no controls.
- **HarmonyOS**: location "all the time" plus the launch settings, now plus notification access.
- **Privacy**: test logs keep no coordinates, no notification text, no destination or road names,
  and no other apps' names.
