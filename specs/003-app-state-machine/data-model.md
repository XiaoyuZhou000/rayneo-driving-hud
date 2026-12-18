# Data Model: Phase 2 — HUD Modes, State Management and Navigation Guide

Phase 1 entities (SpeedometerSession, LocationFix, SpeedState, BatteryLevel, HudLinkState, Settings,
SessionSummary) carry over from [002 data-model](../002-gps-speedometer/data-model.md) unchanged
unless noted here. "Mono" is the phone's monotonic clock.

## OperatingState (ModeMachine)

| Field | Type | Rules |
|---|---|---|
| `state` | `IDLE` \| `CRUISING` \| `NAVIGATING` | Constitution 2.0.0 §5.1 |
| `view` | `standby` \| `basic` \| `navigation` \| `arrived` | What the HUD shows; `arrived` is a 5 s overlay after arrival |
| `enteredMonoMs` | number | When `state` was entered |
| `trigger` | `hudHello` \| `hudAbsentGrace` \| `navStart` \| `navEnd` \| `navArrived` \| `manualOn` \| `manualOff` \| `arrivedTimeout` | Last trigger |
| `hudPresent` | boolean | True from the HUD `hello` until a disconnect |
| `hudAbsentSinceMonoMs` | number \| null | Set on disconnect; cleared on `hello` |
| `manual` | `none` \| `on` \| `off` | Manual override from the phone app |
| `arrivedUntilMonoMs` | number \| null | End of the arrival overlay |

**Derived**: `locationOn = state != IDLE`.

**Transitions** (spec FR-006, FR-006a; constitution 2.0.0 §5.2):

| From | Trigger | To | View |
|---|---|---|---|
| IDLE | `hudHello` or `manualOn`, no navigation | CRUISING | basic |
| IDLE | `hudHello` or `manualOn`, navigation active | NAVIGATING | navigation |
| IDLE | `navStart` (HUD absent) | IDLE | standby (navigation tracked) |
| CRUISING | `navStart` | NAVIGATING | navigation |
| CRUISING | `hudAbsentGrace` (absent ≥ 120 000 ms, `manual != on`) | IDLE | standby |
| CRUISING / NAVIGATING | `manualOff` | IDLE | standby |
| NAVIGATING | `navArrived` | CRUISING | arrived → basic after 5 000 ms (`arrivedTimeout`) |
| NAVIGATING | `navEnd` (not arrival) | CRUISING | basic |
| NAVIGATING | `hudAbsentGrace` | IDLE | standby (navigation tracked) |

Rules:
- Disconnects shorter than the grace period change nothing (FR-003, FR-013).
- `manualOn` keeps the state out of IDLE until `manualOff`, whatever the HUD does.
- View changes within 500 ms of the previous one are merged, and the latest wins (FR-009).

## NavSession

| Field | Type | Rules |
|---|---|---|
| `active` | boolean | A route notification is present (contracts/nav-parsing.md → Detection) |
| `startedMonoMs` | number \| null | |
| `items` | NavItems \| null | Latest parsed items; null while the placeholder is shown |
| `lastUpdateMonoMs` | number \| null | Time of the latest route notification |
| `lastAction` | ManeuverId \| null | For arrival detection |
| `lastLeftMetres` | number \| null | For arrival detection (≤ 50 m counts as arrived) |
| `heldArrived` | boolean | Arrival inferred from a frozen notification still on the phone; the frozen guide is ignored until it is removed or changes |

**Arrival** (research R7; spec FR-006a):
- On removal: `arrived = lastAction ∈ {arrive-left, arrive-right, destination-ahead}` or
  `lastLeftMetres ≤ 50`. Removal while `heldArrived` ends quietly (already arrived).
- While the notification stays up (checked every service tick): `lastAction ∈ ARRIVE`,
  `lastLeftMetres ≤ 100`, no route notification for 5 s and no GPS fix at ≥ 1 m/s for 5 s → END
  with `arrived`, `heldArrived` set.
- A post with 0 m left while `lastLeftMetres > 200` is a Maps glitch (route start or reroute) and
  is ignored entirely.
  A repost with the same items is ignored; different items → START again (Navigation view back).

## Settings additions (Phase 1 Settings + spec FR-010b)

| Field | Type | Rules |
|---|---|---|
| `unit` | `mph` \| `kmh` | Speed (Phase 1); default `mph` |
| `nextUnit` | `imperial` \| `metric` | Distance to the next action; default `imperial` |
| `leftUnit` | `imperial` \| `metric` | Distance left; default `imperial` |

Each is set in the phone app's Units section, independently. Time and ETA follow the phone's
12/24-hour setting. The test log's `run-start` conditions record `nextUnit` and `leftUnit`.

## NavItems (parsed, no text kept)

| Field | Type | Rules |
|---|---|---|
| `nextMetres` | number \| null \| `NOW` | From the title; empty title at a maneuver point → `NOW` (Phase 0 decision) |
| `action` | ManeuverId | From the icon hash; `unknown` if not in the table |
| `exit` | string \| null | Digits plus an optional letter, from "17 号出口" / "Exit 17A"; nothing else from the text |
| `leftMetres` | number \| null | From the sub-text part with a distance unit |
| `eta` | {hour 0–23, minute 0–59} \| null | From the sub-text part with a clock time |
| `remainingMinutes` | number \| null | Parsed, not shown in Phase 2 (deferred P1 item) |

Any unparsed field is null, and the HUD hides it (FR-011). The road name, destination and any
other text are discarded during parsing.

## ManeuverId

`straight`, `turn-left`, `turn-right`, `slight-left`, `slight-right`, `sharp-left`, `sharp-right`,
`uturn-left`, `uturn-right`, `keep-left`, `keep-right`, `merge`, `exit-left`, `exit-right`,
`roundabout-left`, `roundabout-straight`, `roundabout-right`, `roundabout-uturn`,
`destination-ahead`, `arrive-left`, `arrive-right`, `unknown`.

The ten seen in Phase 0 are in the table at start (research R3). The others have arrows drawn on
the HUD and get table entries as they are captured.

## BasicStats (sent in every state message)

| Field | Type | Rules |
|---|---|---|
| `time` | string | Phone clock, 12/24 h as set (research R6) |
| `heading` | `N` \| `NE` \| `E` \| `SE` \| `S` \| `SW` \| `W` \| `NW` \| null | HeadingTracker |
| battery | as Phase 1 BatteryLevel | Glasses always null (Phase 1 R1) |
| speed | as Phase 1 SpeedState | |

## HeadingTracker

| Field | Type | Rules |
|---|---|---|
| `label` | 8-point label \| null | Null at start and whenever SpeedState is unavailable |
| `lastBearingDeg` | number \| null | From accepted fixes with `hasBearing` and speed ≥ 1.4 m/s only |

Sector *k* covers `[k·45 − 22.5, k·45 + 22.5)`. The label changes only once the bearing is 5° past
the sector edge (hysteresis). Below 1.4 m/s the label is kept.

## FormattedNav (what the HUD receives)

Sent already formatted by the phone (contracts/hud-link-v1.1.md):

| Field | Example | Rule |
|---|---|---|
| `next` | `0.3 mi`, `500 ft`, `1.2 km`, `200 m`, `now`, null | research R4 |
| `action` | ManeuverId | |
| `exit` | `17A`, null | |
| `left` | `6.3 mi`, null | research R4 |
| `eta` | `12:11 PM`, `00:11`, null | research R6 |

## Test-log additions (contracts/session-records.md §2 of Phase 1)

| `rec` | Fields |
|---|---|
| `mode` | `from`, `to`, `view`, `trigger` |
| `nav` | `event` (`start` \| `update` \| `end`), `arrived`, `postMono`, `action`, `nextMetres`, `leftMetres`, `eta` (as text), `exit`, `parseFailed` (list of item names) |
| `icon` | `hash`, `known` (boolean); the PNG is saved only when unknown |
| `state` | + `view`, `heading`, and the formatted nav fields |

No notification text, road or destination names, coordinates or bearings are ever written.
