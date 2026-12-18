# Data Model: Phase 0 — Technical Feasibility

Entities come from the spec's Key Entities. Exact log line formats are in
[contracts/log-records.md](contracts/log-records.md).

## Capability

One item from constitution §7.1.

| Field | Type | Rules |
|---|---|---|
| id | string | `C01`–`C11`, fixed order as in §7.1 |
| name | string | Text from §7.1 |
| criticality | enum | `Critical` \| `High` \| `Medium–High` |
| verdict | enum | `Go` \| `ConditionalGo` \| `NoGo` \| `NotTested`; exactly one (FR-012) |
| findingId | ref → Finding | Required once a verdict is given |

Fixed list: C01 persistent rendering (Critical), C02 HUD while Google Maps is in the foreground
(Critical), C03 local communication (Critical), C04 continuous real-time updates (Critical),
C05 notification access (High), C06 maneuver and distance extraction (High), C07 background
location on HarmonyOS (High), C08 screen-off operation (High), C09 display timeout management
(High), C10 automatic rapp start (Medium–High), C11 continuous-display battery use
(Medium–High).

## TestRun

One run of one procedure from [quickstart.md](quickstart.md).

| Field | Type | Rules |
|---|---|---|
| runId | string | `YYYYMMDD-HHMM-<procedure>`; unique |
| procedure | enum | `P1-static` \| `P2-persist` \| `P3-link` \| `P4-notify` \| `P5-platform` \| `P6-battery` |
| conditions | TestConditions | Required (FR-011) |
| startedAt / endedAt | ISO-8601 | `endedAt` ≥ `startedAt` |
| capabilityIds | ref[] → Capability | At least 1 |
| outcome | enum | `completed` \| `aborted` \| `blocked`; a blocked run sets its capability to `NotTested` |
| notes | string | Observations by hand, such as the cause of a display loss |

### TestConditions (part of TestRun)

| Field | Rules |
|---|---|
| phoneModel, phoneOs | e.g. HarmonyOS 4.2 + microG version |
| glassesModel, glassesFirmware | From the RayNeo AI app |
| hostAppVersion, sdkVersion | RayNeo AI app version; `@rayneo/rapp-pack` 1.0.0 |
| mapsVersion | Google Maps version (for P4) |
| leaderType | `phone` \| `glasses` \| `unknown` (research R1) |
| transport | `ws` \| `wss` \| `sse` \| `poll` \| `tcp` \| `none` |
| travelMode | `stationary` \| `walking` \| `passenger` (never `driver`, FR-016) |
| phoneSettings | Battery or background settings changed for this run |

## Measurement

A derived value computed by the analysis tool from log records.

| Field | Type | Rules |
|---|---|---|
| runId | ref → TestRun | |
| metric | enum | `deliveryShare`, `delayP50Ms`, `delayP95Ms`, `uptimeMin`, `reconnectMs`, `fixRateHz`, `batteryPctPerHour`, `fieldPresence` |
| value | number | Delay = (ack time − sent time) / 2 (spec FR-005) |
| sampleCount | integer | Required; percentiles need ≥ 100 samples |
| device | enum | `phone` \| `glasses` (battery only) |

## NotificationSample

One captured Google Maps notification event (raw, stays in `probe-data/`).

| Field | Rules |
|---|---|
| runId, seq | `seq` increases within a run |
| event | `posted` \| `updated` \| `removed` |
| atMs | Phone wall-clock time |
| sessionMode | `driving` \| `walking` (≥ 1 driving session needed, spec FR-008) |
| key fields | channel, category, ongoing, template |
| extras | Map of every string-like extras key → value (raw) |
| iconHashes | Small and large icon hash + size; large icon saved as PNG |

Redaction: anything with a street address or destination name is replaced with `<addr>` before
it enters the report (FR-018).

## Finding

| Field | Rules |
|---|---|
| capabilityId | ref → Capability, one finding per capability |
| verdict | Same as Capability.verdict |
| evidence | ref[] → TestRun and Measurement (required unless `NotTested`) |
| risks | Required unless `Go` (FR-013) |
| workaround | Required for `ConditionalGo`: what was tested, on which run, and the result (FR-013b) |
| nextStep | Required for `NoGo` and `NotTested` |
| constitutionConflict | Optional article reference (FR-014) |
| timeboxSpentDays | ≤ 2 for Critical workarounds (FR-013d) |

### Verdict rules (from spec clarifications)

```text
NotTested     ← no completed run for the capability
Go            ← all pass bars met (SC-003 / SC-004 / SC-005 where they apply)
ConditionalGo ← pass bars met only with a workaround that was tested on hardware and documented
NoGo          ← otherwise, or a Critical workaround not validated within 2 working days
```

## FeasibilityReport

| Field | Rules |
|---|---|
| findings | Exactly 11, one per capability (SC-001) |
| phase1Gate | `Open` if C01–C04 are all `Go` or `ConditionalGo`; else `Closed` (FR-013a) |
| risks | All non-Go findings plus High/Medium items tracked for later phases (FR-013c) |
| limitations | Must include the R4 note on the render hop if `leaderType = phone` |
| recommendation | Text; must agree with `phase1Gate` (SC-007) |
