# Data Model: Phase 1 — GPS Speedometer

Entities from the spec (Key Entities), with their fields, validation rules and state transitions.
Units in field names: `Ms` milliseconds, `Mps` metres per second, `Kmh` kilometres per hour.
"Mono" times are the device's monotonic clock (`elapsedRealtime` on Android, `performance.now()`
in the rapp). They are only ever compared with times from the same device.

## SpeedometerSession

One run, from start to end (spec FR-001–FR-003).

| Field | Type | Rules |
|---|---|---|
| `sessionId` | string | `yyyyMMdd-HHmmss` local start time; unique per phone |
| `startedAt` / `endedAt` | wall-clock ISO-8601 | `endedAt` null while running |
| `startedBy` | enum `hud` \| `phone` | `hud` when a HUD `hello` started it (FR-001) |
| `endedBy` | enum `phone` \| `hud-menu` \| `hud-dispose` \| null | Never set by a disconnection (FR-001a, research R3) |
| `unit` | enum `mph` \| `kmh` | From Settings at start, updated by commands; default `mph` (FR-009) |
| `testMode` | boolean | Copied from Settings at start; fixed for the session |
| `link` | HudLinkState | See below |

**States**: `waiting` (no session; service listening) → `running` → `ended`, then back to
`waiting`.

| From | Trigger | To |
|---|---|---|
| waiting | HUD `hello` | running (`startedBy = hud`) |
| waiting | Start in the phone app | running (`startedBy = phone`) |
| running | End in the phone app or notification | ended (`endedBy = phone`) |
| running | HUD `cmd end` (menu) | ended (`endedBy = hud-menu`) |
| running | HUD `cmd end` with `reason: dispose` | ended (`endedBy = hud-dispose`), only if hardware check H2 keeps this path |
| running | Stop, GPS loss, lock, app switch, HUD disconnect | running (no change, FR-003) |
| ended | — | waiting (location off; summary written) |

A second HUD `hello` while running joins the same session (reconnect, FR-018).

## LocationFix

One report from `LocationManager` (GPS provider). It is held in memory only; the test log keeps
it without coordinates (FR-024).

| Field | Type | Rules |
|---|---|---|
| `fixMonoMs` | number | `location.elapsedRealtimeNanos / 1e6` |
| `speedMps` | number \| null | null when `!hasSpeed()` |
| `speedAccuracyMps` | number \| null | null when `!hasSpeedAccuracy()` |
| `accuracyM` | number \| null | Horizontal accuracy |
| `satellites` | int \| null | `satellites` extra, or else the latest GnssStatus used-in-fix count ≤ 2 s old |
| `simulated` | boolean | `isMock` (API 31+) / `isFromMockProvider` |
| `provider` | string | Must be `gps` |

**Validity** (research R5). A fix is `accepted` if all hold; otherwise it is `rejected` with the
first failing reason:

| Order | Reason code | Rule |
|---|---|---|
| 1 | `provider` | `provider == gps` |
| 2 | `noSatellites` | `satellites ≥ 4` |
| 3 | `noSpeed` | `speedMps != null` |
| 4 | `accuracy` | `accuracyM ≤ 25` |
| 5 | `speedAccuracy` | `speedAccuracyMps == null` or `≤ 2.0` |
| 6 | `implausible` | `speedMps ≤ 70`, and `|speedMps − prevMps| ≤ 12 × Δt(s)`, where `prev` is the previous fix that passed rules 1–5 (accepted or not), if it is no more than 2000 ms older. No jump check without such a fix. A genuine jump is therefore rejected at most once or twice, and is never locked out. |

## SpeedState

What the HUD should show now (spec Key Entities; FR-006–FR-009, FR-008a). It is computed on the
phone at every accepted fix and at every 250 ms tick.

| Field | Type | Rules |
|---|---|---|
| `value` | int \| null | null = unavailable. Otherwise a whole number in `unit` |
| `unit` | `mph` \| `kmh` | Session unit |
| `simulated` | boolean | True if any reading in the window is simulated |
| `newestFixMonoMs` | number \| null | Fix time of the newest reading included |

**Computation** (research R6):
1. `age = nowMono − newestAcceptedFixMono`. If there is no accepted fix, or `age > 3000`, then
   `value = null` and the window is cleared.
2. Otherwise, if the newest accepted `speedMps < 0.83`, then `value = 0`.
3. Otherwise `mean = average(speedMps of accepted fixes with fixMonoMs ≥ newest − 2000)`, and
   `value = round_half_up(mean × 3.6)` for km/h, or `round_half_up(mean × 2.236936)` for mph.

**Transitions**: `unavailable` ⇄ `valid` (values ≥ 0). `valid(0)` is a valid state and is
displayed differently from `unavailable` (FR-008).

## BatteryLevel

| Field | Type | Rules |
|---|---|---|
| `phonePct` | int 0–100 \| null | From the sticky `ACTION_BATTERY_CHANGED`; null if unreadable |
| `phoneReadMonoMs` | number | Re-read at least every 60 s and on every battery broadcast |
| `glassesPct` | int \| null | Always null in Phase 1 (research R1) |

Sent as null when `nowMono − phoneReadMonoMs > 300 000` (5 min, spec Edge Cases). The HUD shows
the low style when `pct < 20`.

## HudLinkState

| Field | Type | Rules |
|---|---|---|
| `connected` | boolean | Socket open and an ack within the last 5 s |
| `lastAckMonoMs` | number \| null | Phone clock |
| `disconnectedSinceMonoMs` | number \| null | Set when `connected` goes false |
| `alerted` | boolean | True once the alert has fired for the current disconnection |
| `disconnectCount` | int | +1 at each `connected` true → false while running |
| `hudBuild` | string \| null | From `hello` |

**Rules** (research R7, FR-017):
- While running, if `disconnectedSince` is not null, `now − disconnectedSince ≥ 5000` and
  `!alerted`, then alert once and set `alerted = true`.
- On reconnect (`hello`): `connected = true`, cancel the notification, `alerted = false`, and send
  the current state immediately (FR-018).

## Settings

| Key | Type | Default |
|---|---|---|
| `unit` | `mph` \| `kmh` | `mph` (FR-009) |
| `testMode` | boolean | false (FR-024b) |
| `startAtBoot` | boolean | true (research R4) |

## SessionSummary

The record kept in normal use (FR-024a). Format in
[contracts/session-records.md](contracts/session-records.md).

| Field | Type | Rules |
|---|---|---|
| `sessionId`, `startedAt`, `endedAt`, `startedBy`, `endedBy` | from the session | |
| `durationS` | int | |
| `disconnectCount` | int | |
| `unavailableS` | int | Total time with `SpeedState.value == null` while running |
| `phoneBatteryStartPct` / `phoneBatteryEndPct` | int \| null | |
| `glassesBatteryStartPct` / `glassesBatteryEndPct` | int \| null | null in Phase 1 |

Retention: the newest 100 are kept, older ones are removed when a new one is written, and the
driver can clear all of them (spec Assumptions). There are no positions and no speed history.

## ValidationResult

One measured outcome in `report/validation-report.md` (FR-020).

| Field | Type | Rules |
|---|---|---|
| `runId` | string | Test-log session id |
| `criterion` | `SC-001` … `SC-011` | |
| `value`, `sampleCount` | number | |
| `conditions` | object | Devices, firmware and app versions, build stamp, travel mode, phone settings, separate driver yes/no |
| `verdict` | `met` \| `not met` \| `reported` | `reported` for SC-007 and SC-011 (no target) |
