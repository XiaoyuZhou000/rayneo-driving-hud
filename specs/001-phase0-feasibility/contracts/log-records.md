# Contract: Probe Log Records (JSONL)

The Android probe writes one JSON object per line to its app-specific external files folder,
`/sdcard/Android/data/dev.googlemaphud.probe/files/runs/<runId>.jsonl`. That folder can be read
with `adb pull`, needs no root, and is deleted when the probe is uninstalled. The tester copies
the files to `probe-data/runs/`. `tools/analyze-probe.mjs` reads only this format. Field meanings follow
[data-model.md](../data-model.md).

Every line has `rec` (record type), `run` (runId) and `atMs` (phone wall clock, Unix ms).

| `rec` | Written when | Extra fields |
|---|---|---|
| `run-start` | Test started | `procedure`, `conditions` (TestConditions object) |
| `run-end` | Test stopped | `outcome`, `notes` |
| `sent` | Update sent | `seq`, `sentMonoMs`, `transport`, `rateHz` |
| `ack` | Ack received | `seq`, `ackMonoMs`, `visible`, `recvMonoMs`, `appliedMonoMs` |
| `glasses-event` | Event received from the rapp | `kind` + its fields (see link-protocol.md) |
| `link` | Server-side connection change | `state` (`open`/`closed`/`error`), `transport`, `detail` |
| `fix` | Location fix | `provider`, `hasSpeed`, `speedMps` (null if none), `bearingDeg`, `altitudeM`, `accuracyM`, `fixAgeMs`, `background` (bool), `screenOn` (bool) |
| `notif` | Google Maps notification event | Fields of NotificationSample; large icon at `probe-data/icons/<hash>.png` |
| `battery` | Start and end of a battery run, and every 5 minutes | `device` (`phone`/`glasses`), `levelPct`, `chargeCounterUAh` (phone only), `source` (`BatteryManager` or `manual`) |
| `note` | Tester taps "Add note" | `text` (e.g. "glasses display went dark") |

Glasses battery levels are typed in by hand from the RayNeo AI app (`source: "manual"`).

## Analysis output

`node tools/analyze-probe.mjs probe-data/runs/<runId>.jsonl` prints Markdown tables to stdout,
ready to paste into the report:

- **P3-link**: sent, acked, acked-and-visible, delivery share, delay p50/p95/max (ms), longest gap
  between acks, reconnect count and time to resume.
- **P2-persist**: visible minutes, each visibility change with its time, and notes.
- **P4-notify**: the field-presence table (field × present count × share × example *redacted*),
  distinct large-icon hashes, and the removal pattern at navigation end.
- **P5-platform**: fix rate by phase (foreground, background, screen-off), share with speed.
- **P6-battery**: %/hour per device.

`--self-check` runs the analysis on a small built-in sample with known answers and exits
non-zero if any result differs.
