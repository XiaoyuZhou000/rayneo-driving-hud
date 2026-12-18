# Contract: Phone ↔ Glasses Probe Link

The local link between the Android probe (**server**) and the glasses rapp probe (**client**).
It's for measurement only and isn't the Phase 1 production protocol, though its results inform
that one (constitution §4.3).

## Endpoints (Android probe)

All endpoints listen on the phone. Bind address: `0.0.0.0` (so both `127.0.0.1` and the LAN /
hotspot address work, research R1). The ports are fixed so the rapp needs no setup.

| Transport | Address | Direction |
|---|---|---|
| WebSocket | `ws://<host>:8765/link` | Server → client updates; client → server acks and events |
| WebSocket (TLS fallback) | `wss://<host>:8766/link` | Same; self-signed certificate, fingerprint shown in the probe UI |
| SSE | `GET http://<host>:8780/sse` | Server → client updates (`event: update`) |
| SSE acks | `POST http://<host>:8780/ack` | Client → server acks and events, JSON body |
| Polling | `GET http://<host>:8780/latest?after=<seq>` | Client pulls the newest update; 204 if none |

`<host>` is `127.0.0.1` or the phone's IPv4 address. Both must appear in the rapp
`manifest.json` `networkHosts` (exact IPs, no ports).

## Messages

UTF-8 JSON, one object per WebSocket frame, SSE `data:` line, or HTTP body. Unknown fields are
ignored. A message with a missing required field is logged as `invalid` and dropped.

### `update` (phone → glasses)

```json
{ "t": "update", "run": "20261220-1010-P3-link", "seq": 42, "rateHz": 2,
  "sentMonoMs": 1234567.8, "speedKmh": 37.5, "label": "TEST" }
```

| Field | Rules |
|---|---|
| seq | Integer, starts at 1, +1 per update within a run |
| sentMonoMs | Phone monotonic clock (`SystemClock.elapsedRealtimeNanos()/1e6`) |
| speedKmh | Number or `null`; `null` means unavailable and is shown as `--`, never `0` (§3.4) |

### `ack` (glasses → phone)

```json
{ "t": "ack", "run": "20261220-1010-P3-link", "seq": 42,
  "recvMonoMs": 88812.1, "appliedMonoMs": 88814.9, "visible": true }
```

| Field | Rules |
|---|---|
| seq | Echoes the update's `seq` |
| recvMonoMs / appliedMonoMs | rapp `performance.now()`; compared only with each other, never with phone times |
| visible | `appContext.isSceneVisible('glasses')` at the time the state was applied |

The phone logs `ackMonoMs` on receipt. Delay = (`ackMonoMs` − `sentMonoMs`) / 2 (spec FR-005).
An ack with `visible: false` counts as **not shown** for SC-004.

### `event` (glasses → phone)

```json
{ "t": "event", "kind": "visibility", "visible": false, "atMonoMs": 90210.0 }
```

`kind` values: `hello` (sent once on connect: `leaderType`, SDK and app versions, transport),
`visibility`, `linkError` (with `code`), `reconnect` (attempt count, ms since the link was lost).
On the SSE and polling transports, events go through `POST /ack`.

## Connection behavior

- The client connects at start and after any close. Back-off: 0.5 s, 1 s, 2 s, then every 2 s,
  with no cap on attempts during a run.
- After reconnecting, the client sends `hello`, and the server sends the next `seq` with no
  replay. Missed `seq` values are counted as undelivered (FR-006).
- The server keeps no per-client state beyond the open connection, and stopping a run closes all
  connections.
- If no new update arrives for 3 s (by the rapp's own clock), the shown value gets a "stale"
  marker. This matches the GPS expiry threshold in constitution §6.1. Updates with a `seq` lower
  than the one already shown are ignored.
