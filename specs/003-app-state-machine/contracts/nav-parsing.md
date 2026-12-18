# Contract: Reading Google Maps Navigation Notifications

What the companion reads from Google Maps (`com.google.android.apps.maps`) and how (research R1–R4).
Field names are Android notification extras. Formats come from Phase 0 (C05, C06). Phone language
Chinese and English formats are covered; other languages give null items (hidden), never wrong
ones.

## Detection

| Condition | Meaning |
|---|---|
| Posted or updated; `ongoing`; category `navigation`; channel `1_foreground_1` | Navigation active; parse it |
| Same, with title or text "正在启动导航…" / "Starting navigation…" | Navigation starting; items null |
| Removed (same key) | Navigation ended; arrival decided per data-model NavSession |
| Any other Maps notification (other channels, not ongoing, feedback "我们带您到达目的地了吗？") | Ignored |

The listener never stores or logs the notification. Only the parsed NavItems leave the parser.

## Fields

| Item | Extra | Accepted forms (examples) | Result |
|---|---|---|---|
| Distance to next | `android.title` | `280 米`, `1.2 公里`, `280 m`, `1.2 km`, `500 ft`, `0.3 mi`, `0.3 英里`, `500 英尺` | metres; empty or no number → `NOW` |
| Exit | `android.text` | `17 号出口 …`, `Exit 17 …`, `Exit 17A …` | `17` / `17A`; the rest of the text is discarded |
| Sub-text parts | `android.subText` split on `·` / `•` | each part classified below | |
| — distance left | part with a distance unit | `6.3 公里`, `950 米`, `6.3 km`, `4.1 mi` | metres |
| — remaining time | part with minutes/hours | `5 分钟`, `1 小时 25 分钟`, `5 min`, `1 hr 25 min` | minutes (not shown) |
| — ETA | part with a clock time | `预计00:11到达`, `00:11 ETA`, `ETA 12:11 PM`, `12:11 PM` | hour, minute (24 h) |
| Maneuver | `android.largeIcon` | bitmap → PNG → SHA-256 | ManeuverId via `assets/maneuver-icons.json`; else `unknown` |

Number parsing accepts `.` and `,` as decimal separators. Units: 米/m → ×1; 公里/km → ×1000;
英尺/ft → ×0.3048; 英里/mi → ×1609.344.

## Distance formatting (research R4)

Each distance uses its own unit setting (spec FR-010b: `nextUnit` for the next action, `leftUnit`
for distance left), independent of the speed unit.

| Distance unit | Metres | Shown |
|---|---|---|
| imperial | < 30.48 (100 ft) | nearest 10 ft |
| | < 160.9 (0.1 mi) | nearest 50 ft |
| | < 16 093 (10 mi) | miles, 1 decimal |
| | otherwise | whole miles |
| metric | < 100 | nearest 10 m |
| | < 1000 | nearest 50 m |
| | < 10 000 | km, 1 decimal |
| | otherwise | whole km |
| any | `NOW` | `now` |

## ETA formatting

24-hour phone setting: `HH:MM`. 12-hour setting: `h:MM AM/PM` (in the phone's locale symbols).

## Icon table (`assets/maneuver-icons.json`)

```json
{ "version": 1, "mapsVersion": "25.35.00.798803015",
  "icons": { "225c6790a4a9…": "straight", "ca320cb517ef…": "turn-right" } }
```

Keys are full SHA-256 hashes; the prefixes are in research R3. A new entry needs the maneuver
confirmed from the phone screen at the moment the icon appeared (Phase 0 method).

## Privacy

- **Never stored, logged, sent or shown:** road names, destination names, addresses, the account
  email, and any other text.
- **Allowed in the test log:** the parsed numbers, the formatted strings, the maneuver id, the icon
  hash, and `parseFailed` item names (spec FR-015, FR-019).
