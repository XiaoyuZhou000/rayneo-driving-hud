# Contract: Phone ↔ HUD Link (Phase 1)

The production link between the companion app (**server**) and the HUD rapp (**client**). It
replaces the Phase 0 probe protocol
([001 link-protocol](../../001-phase0-feasibility/contracts/link-protocol.md)) and keeps its
proven parts: WebSocket on loopback, acks and reconnect back-off.

## Endpoint

| Item | Value |
|---|---|
| URL | `ws://127.0.0.1:8765/hud` |
| Bind | `127.0.0.1` only (research R7); never `0.0.0.0` |
| rapp manifest | `"networkHosts": ["127.0.0.1"]`, `"permissions": ["network"]` (location is no longer needed by the rapp) |
| Clients | One HUD at a time. A new connection replaces the old one. |

## Messages

UTF-8 JSON, one object per frame, with type field `t`. Unknown fields are ignored. A message
missing a required field is dropped, and logged in test mode.

### `hello` (HUD → phone, first frame after every connect)

```json
{ "t": "hello", "proto": 1, "build": "p1-hud-0.1.0", "leaderType": "phone", "reason": "open" }
```

| Field | Rules |
|---|---|
| `proto` | Protocol version, `1`. The phone closes the connection on an unknown major version. |
| `reason` | `open` on first start, `reconnect` after a lost connection while the rapp stayed alive |

Phone behaviour: if no session is running, start one (`startedBy = hud`, FR-001). Then send
`state` immediately.

### `state` (phone → HUD)

```json
{ "t": "state", "seq": 118, "sessionId": "20261220-101500",
  "speed": { "value": 37, "unit": "mph" },
  "simulated": false, "testMode": false,
  "battery": { "phonePct": 82, "glassesPct": null },
  "sentMonoMs": 5123456.2, "fixAgeMs": 240 }
```

| Field | Rules |
|---|---|
| `seq` | +1 per state within a connection; the HUD ignores a `seq` ≤ the last applied one |
| `speed.value` | Integer ≥ 0, or `null` = unavailable, shown as `--` and never as `0` (§3.4) |
| `speed.unit` | `mph` \| `kmh`, shown as `mph` / `km/h` |
| `simulated` | true shows the `SIM` marker (spec Edge Cases) |
| `testMode` | true shows a small `TEST` marker (FR-024b) |
| `battery.phonePct` | 0–100, or `null` = unknown, in which case the marker is hidden |
| `battery.glassesPct` | Always `null` in Phase 1 (research R1). The HUD shows it if non-null. |
| `sentMonoMs` | Phone monotonic clock; used only for the phone-side delay calculation |
| `fixAgeMs` | Age of the newest fix included when sent; `null` if unavailable |

Pacing (research R7, FR-010):
- Send on any change of `speed`, `simulated`, `testMode` or `battery`, and whenever a newer
  accepted fix is included (so each fix reaches the HUD at once, keeping fix-to-display short for
  SC-002).
- Otherwise send at least every 1000 ms as a heartbeat.
- Never send more than 2 per second; a change inside a 500 ms window waits until the window ends.

### `session` (phone → HUD)

```json
{ "t": "session", "state": "ended", "endedBy": "phone" }
```

Sent when the session ends. The HUD shows "Session ended — start on the phone" and stops
expecting heartbeats. Reopening the HUD, or Start in the phone app, begins a new session.

### `ack` (HUD → phone, for every applied `state`)

```json
{ "t": "ack", "seq": 118, "recvMonoMs": 88812.1, "visible": true }
```

| Field | Rules |
|---|---|
| `recvMonoMs` | rapp `performance.now()` |
| `visible` | `appContext.isSceneVisible('glasses')` when applied |

The phone takes delivery delay ≈ (`ackMonoMs − sentMonoMs`) / 2, as in Phase 0. No ack for 5 s
marks the HUD disconnected (data-model HudLinkState).

### `cmd` (HUD → phone)

```json
{ "t": "cmd", "action": "setUnit", "unit": "kmh" }
{ "t": "cmd", "action": "end", "reason": "menu" }
{ "t": "cmd", "action": "start" }
```

| `action` | Phone behaviour |
|---|---|
| `setUnit` | Save the unit in Settings and in the session; send `state` within 500 ms (FR-009a, 2 s budget) |
| `end` | `reason: menu` ends the session (`endedBy = hud-menu`). `reason: dispose` ends it only if hardware check H2 keeps that path (research R3); otherwise it is ignored and logged. |
| `start` | Start a session if none is running (`startedBy = hud`) |

## HUD-side rules

- **Staleness**: no `state` for 3000 ms (rapp clock) shows `--` (FR-012). The next `state`
  restores the normal display.
- **Reconnect**: back-off 0.5 s, 1 s, 2 s, then every 2 s while the rapp is alive. Send `hello`
  with `reason: reconnect` (FR-018).
- **Phone unreachable**: if no connection succeeds within 5 s of opening, show "Open the phone
  app" instead of a speed or `--` (spec Edge Cases), and keep retrying.
- **Controls**: none for now (owner decision, research R2). The HUD sends only `hello` and
  `ack`; the `cmd` messages stay defined for a later version.

## Versioning

`proto: 1`. New optional fields may be added without a version change. Removing or changing the
meaning of a field needs `proto: 2`, and the phone must keep accepting version 1 for one release.
