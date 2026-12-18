# Quickstart: Running the Phase 0 Feasibility Tests

The test procedures that produce the evidence for the [feasibility report](report/feasibility-report.md).
Message and log formats: [link-protocol.md](contracts/link-protocol.md),
[log-records.md](contracts/log-records.md). Verdict rules: [data-model.md](data-model.md).

> **Safety**: Never run a test while you are driving. Allowed modes: stationary, walking, or
> passenger (constitution §6.4, spec FR-016).

## Prerequisites

- RayNeo iO glasses paired in the RayNeo AI app, with developer mode on.
- HarmonyOS 4.2 phone with microG and Google Maps, USB debugging on, and `adb devices` listing it.
- On this computer: Node.js (installed), the Android SDK (installed), Java (installed).
- Phone and glasses charged to at least 80% before P6.

## Build and install

```powershell
npm run check
npm run build
npm run dev
```

The last command starts the SDK dev server and shows a pairing code. Connect the RayNeo AI app to
it (see `README.md`).

```powershell
cd android-probe; .\gradlew.bat assembleDebug; adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Before a build, set the transport and hosts at the top of `src/probe/linkClient.ts` (`TRANSPORT`,
`HOSTS`, `WSS_FINGERPRINT`). For a LAN-address test, add the phone's IPv4 shown in the probe app
to both `HOSTS` and `manifest.json` `networkHosts`. For the one-off SDK location comparison, set
`RUN_LOCATION_COMPARISON` in `src/probe/HudProbeScene.ts`.

On the phone, open **Phase0 Probe** and grant: location ("Allow all the time"), notifications,
and notification access (Settings → Notification access → Phase0 Probe).

## P1 — Static content (C01 setup; FR-001)

1. Start the glasses probe from the RayNeo AI app.
2. **Expect**: the glasses show `88` with `km/h`, a left-turn arrow, and a status line
   `P0 · link: none · hh:mm`.
3. **Expect**: the phone probe log has a `hello` event with `leaderType` (record it, research R1).

## P2 — Persistent display (C01, C02, C09; FR-002, FR-002a, FR-003, SC-003)

Run each condition for **60 minutes** without touching the glasses or the phone:

| Run | Phone state |
|---|---|
| P2a | Phone probe in front, screen on |
| P2b | Google Maps in front, no route |
| P2c | Google Maps navigating (walking or passenger) |

1. In the phone probe, choose **P2-persist** and the condition, then press **Start**.
2. Every 10 minutes, look at the glasses. If the display is gone, press **Add note** and write
   what happened (dark, app closed, prompt shown).
3. After 60 minutes, press **Stop**. Then:

```powershell
adb pull /sdcard/Android/data/dev.googlemaphud.probe/files/runs probe-data/
node tools/analyze-probe.mjs probe-data/runs/<runId>.jsonl
```

**Go** (SC-003): 60 minutes visible with no `visibility:false` event in P2a, P2b and P2c.
If a timeout occurs, record it as a limitation (FR-002a) and look for a Host setting that
prevents it (up to 2 working days, FR-013d).

## P3 — Live link (C03, C04; FR-004 to FR-007, SC-004)

For each transport (`ws`, then `sse`, then `poll`; `wss` only if `ws` is refused):

1. Choose **P3-link**, the transport, and **2 Hz**, then **Start**. Run 10 minutes.
2. Repeat at **1 Hz** for 10 minutes.
3. During one 2 Hz run, interrupt the link 3 times: (a) force-stop and reopen the glasses probe,
   (b) walk the glasses out of range for 30 s, (c) turn on airplane mode with Wi-Fi/Bluetooth
   back on. Write a note each time.
4. Pull the logs and run the analysis as in P2.

**Go** (SC-004): for 2 Hz, ≥ 95% of updates acked with `visible: true`, and p95 delay ≤ 500 ms.
Also record whether updates resumed without manual steps after each interruption, and the time
to resume. The report must include the measurement limitation from research R4.

## P4 — Google Maps notifications (C05, C06; FR-008, FR-009, SC-005)

At least 3 sessions, and **at least 1 must be driving mode**. In Phase 0 the driving session is
a simulated drive (spec FR-008); a real passenger session follows in a later phase:

1. Choose **P4-notify**, set the session mode (`driving` or `walking`), and press **Start**.
2. Start Google Maps navigation and follow a route that includes a left turn, a right turn, and
   continuing straight, plus a roundabout or highway exit if possible.
3. Let navigation finish or cancel it, then press **Stop**.
4. Pull the logs and icons, then run the analysis.

**Simulated drive** (the probe moves the phone's location; no root, no cloud service):

1. Write the route's turn points, in order, to `probe-data/routes/<name>.json` as
   `{"points": [[lat, lng], ...]}`: the start, every corner, and the end, with extra points along
   curves. Keep it in `probe-data/` (git-ignored): it may be near where you live.
2. Push it and make the probe the mock-location app (once per install):

```powershell
adb push probe-data/routes/<name>.json /sdcard/Android/data/dev.googlemaphud.probe/files/routes/
adb shell appops set dev.googlemaphud.probe android:mock_location allow
```

3. Start a P4 run with session `driving`. Then start the drive: it holds at the first point for
   `holdS` seconds, so start **driving** navigation in Maps to the route's end during that time.

```powershell
adb shell am start -n dev.googlemaphud.probe/.AdbControlActivity --es cmd mock-start --es route <name> --ei speedKmh 40 --ei holdS 60
```

4. Stopping the run also stops the drive (or send `--es cmd mock-stop`). Progress is logged as
   `mock` records, without coordinates.

**Go** (SC-005): maneuver type and distance to the maneuver readable in ≥ 95% of navigation
notifications overall **and** in the driving session on its own. Also expect the analysis to
show which details (road name, remaining distance, remaining time, ETA, exit number) were found,
how often, and in what form (text or image).

## P5 — Platform limits (C07, C08, C10; FR-010)

1. **Background location**: start **P5-platform**, press Home, wait 15 minutes, return.
2. **Screen-off**: start again, lock the phone, wait 15 minutes. Keep P3 updates and P4 capture
   running if a passenger trip is available; otherwise stationary is fine for location.
3. If either step loses fixes or messages, change the HarmonyOS settings (Battery → App launch
   → Phase0 Probe → manage manually, all on) and repeat. Write down the settings used.
4. **Auto-start**: in the RayNeo AI app, look for any setting that starts a rapp automatically or
   on a phone event. Record what exists. Don't use undocumented intents (research R7).

**Expect**: the analysis shows fix rate and the share of fixes with speed in each phase.

## P6 — Battery (C11)

Run together with P2c, or as a separate 60-minute run with 2 Hz updates:

1. Note the glasses battery from the RayNeo AI app and press **Battery mark** (the phone level is
   recorded automatically).
2. At 60 minutes, note the glasses battery again and press **Battery mark**.

**Expect**: %/hour for each device. There is no pass/fail bar (spec Assumptions).

## Writing the report

Copy the analysis tables into `report/feasibility-report.md`. For each capability C01–C11, give
one verdict, its evidence (runIds), risks and next step. Then apply the Phase 1 gate: C01–C04 must
all be Go or Conditional Go (FR-013a). Remove addresses from every example (FR-018).
