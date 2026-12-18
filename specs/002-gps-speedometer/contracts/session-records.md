# Contract: Session Records (Phase 1)

The two record formats the companion app writes (spec FR-024, FR-024a, FR-024b). Neither ever
contains coordinates, addresses, account details or notification text.

## 1. Session summaries (normal use)

File: `files/sessions.json` in the companion's private storage. It is a JSON array, newest first,
with at most 100 entries (data-model SessionSummary). It is never sent anywhere; the phone app
displays it and can clear it.

```json
[
  { "sessionId": "20261220-101500",
    "startedAt": "2026-12-20T18:15:00Z", "endedAt": "2026-12-20T18:52:41Z",
    "startedBy": "hud", "endedBy": "hud-menu",
    "durationS": 2261, "disconnectCount": 1, "unavailableS": 48,
    "phoneBatteryStartPct": 91, "phoneBatteryEndPct": 84,
    "glassesBatteryStartPct": null, "glassesBatteryEndPct": null }
]
```

## 2. Test-mode log (validation runs)

File: `Android/data/dev.googlemaphud.companion/files/testlogs/<sessionId>.jsonl` (app-specific
external storage: readable over adb, removed on uninstall), one JSON object per line. It is
written only while `testMode` was on at session start. It is copied off with `adb pull` into the git-ignored
`probe-data/phase1/`. All records have `rec` (the record type) and `mono` (phone monotonic ms).

| `rec` | Fields | Notes |
|---|---|---|
| `run-start` | `sessionId`, `startedAt`, `conditions` {`phone`, `os`, `host`, `sdk`, `hudBuild`, `companionVersion`, `unit`, `travelMode`, `separateDriver`, `phoneSettings`} | Written when the session starts. `travelMode` and `separateDriver` are entered in the app's test-mode panel. |
| `fix` | `fixMono`, `speedMps`, `speedAccMps`, `accM`, `sats`, `simulated`, `result` (`accepted` \| reason code) | Never lat/lon/altitude/bearing (FR-024) |
| `gnss` | `usedInFix`, `visible` | At most once per second |
| `state` | `seq`, `value`, `unit`, `simulated`, `phonePct`, `fixAgeMs` | Each state sent |
| `ack` | `seq`, `ackMono`, `visible` | Delay = (`ackMono` − sent `mono`) / 2 |
| `link` | `event` (`hello` \| `open` \| `close` \| `ackTimeout` \| `alert` \| `alertCleared`), `detail` | |
| `cmd` | `action`, `unit`, `reason` | Commands received from the HUD |
| `battery` | `phonePct`, `charging` | Every 60 s and on change |
| `screen` | `on` (boolean) | From screen on/off broadcasts, for SC-005 and SC-006 |
| `foreground` | `app` (`companion` \| `other`) | Whether the companion is in front; no other app names are recorded |
| `run-end` | `endedBy`, `durationS` | |

### Reference samples (outdoor validation, research R9)

File: `probe-data/phase1/<sessionId>-reference.csv`, typed by the tester from the video. It
stays git-ignored.

```text
time,referenceKmh,mapsKmh,note
10:21:30,52,51,steady
10:21:40,53,,maps speedometer hidden
```

`time` is the wall-clock time read from the clock visible in the video. `analyze-speed.mjs`
converts it to the phone's monotonic clock using the `run-start` record (`startedAt` is
wall-clock, `mono` is monotonic, both taken at the same moment), then matches each row to the
HUD value shown at that time, taken from the `state` records. The video clock should be the
companion phone's own clock or one synced to network time, so the offset stays under 1 s.
