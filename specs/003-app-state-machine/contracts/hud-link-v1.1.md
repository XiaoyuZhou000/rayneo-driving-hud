# Contract: Phone ↔ HUD Link, Phase 2 additions (protocol 1, revision 1.1)

Extends [002 hud-link.md](../../002-gps-speedometer/contracts/hud-link.md). Everything there still
holds: endpoint, `hello`, `ack`, pacing, `seq` per connection, 3 s staleness and back-off. Phase 2
adds only optional fields, so `proto` stays `1`. A Phase 1 HUD ignores them; a Phase 2 HUD treats a
missing field as Phase 1 behaviour (`view: basic`).

## `state` (phone → HUD), new fields

```json
{ "t": "state", "seq": 412, "sessionId": "20261220-101500",
  "speed": { "value": 37, "unit": "mph" },
  "simulated": false, "testMode": false,
  "battery": { "phonePct": 81, "glassesPct": null },
  "sentMonoMs": 5123456.2, "fixAgeMs": 240,
  "view": "navigation",
  "time": "2:05 PM",
  "heading": "NE",
  "nav": { "next": "0.3 mi", "action": "turn-right", "exit": null, "left": "6.3 mi", "eta": "2:31 PM" } }
```

| Field | Rules |
|---|---|
| `view` | `standby` \| `basic` \| `navigation` \| `arrived` (data-model OperatingState.view) |
| `time` | Phone clock text in the phone's 12/24-hour format; the HUD shows it as is |
| `heading` | 8-point label or `null`, which the HUD shows as `--` |
| `nav` | `null` outside navigation. In `navigation` each sub-field may be `null`, and the HUD hides it |
| `nav.next` | Formatted distance (`0.3 mi`, `500 ft`, `1.2 km`, `200 m`) or `now` |
| `nav.action` | Maneuver id (data-model ManeuverId); `unknown` shows the neutral marker |
| `nav.exit` | Exit number text such as `17A`, shown next to the arrow |
| `nav.left` | Formatted distance left |
| `nav.eta` | Formatted ETA clock time |

In `standby` the phone sends `speed.value: null`, no `nav`, and keeps the heartbeat, so the HUD
stays connected and can switch within 2 s. In `arrived` it sends the speed and `nav.action:
arrive-left` / `arrive-right` / `destination-ahead` as appropriate, other `nav` fields null.

Pacing (unchanged rules): any change of `view`, `time` (once a minute), `heading` or any `nav`
field counts as a change.

The Phase 1 `session` message (`state: ended`) is no longer sent; `view: standby` replaces it.

## HUD-side rules (additions)

- Layout per research R9: top line (time, SIM/TEST, heading, phone battery) in every view except
  `standby`.
  - **Basic:** large speed in the centre.
  - **Navigation:** speed on the left, arrow plus `next` on the right at the same size, exit by the
    arrow, and a bottom line with `left` and `eta`.
  - **Arrived:** arrive icon plus "Arrived".
  - **Standby:** "Standby".
- Staleness (3 s without a `state`) still blanks speed and also blanks the `nav` fields and the
  heading. Time and battery follow the Phase 1 rule.
- "Open the phone app" (no connection for 5 s) is unchanged.
