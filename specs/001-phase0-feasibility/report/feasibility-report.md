# Phase 0 Feasibility Report

**Status**: In progress. Device runs on 2026-12-16 and 17: P1; P3 for ws (1 Hz and 2 Hz), sse and poll; P2a (60 min, met), P2b and P2c (7.6 and 10.0 min, shortened by decision, no loss); P4 sessions 1 (walking, stationary), 2 and 3 (simulated drives, driving mode); P5 step 1 (background location, indoors). C01–C06 and C08–C10 Go; C07 on hold and C11 deferred (NotTested). Phase 1 gate open
**Spec**: [../spec.md](../spec.md) | **Procedures**: [../quickstart.md](../quickstart.md) |
**Verdict rules**: [../data-model.md](../data-model.md)

> Raw logs and notification icons stay in the git-ignored `probe-data/`. Examples in this report
> must have addresses and place names replaced with `<addr>` (spec FR-018).

## Summary

| ID | Capability (constitution §7.1) | Criticality | Verdict | Evidence (runIds) |
|---|---|---|---|---|
| C01 | Persistent HUD rendering through the official SDK | Critical | **Go** (P2a met: 60.2 min visible, worn, no loss; P2b and P2c, shortened, no loss) | 20261216-1922-P1-static, 20261216-2152-P2-persist |
| C02 | HUD operation while Google Maps is in the foreground | Critical | **Go** (P2b 7.6 min with Maps in front and P2c 10.0 min with Maps navigating, both visible throughout; runs shortened by decision) | 20261216-2152, -2309, -2317-P2-persist |
| C03 | Local HTTP or WebSocket communication | Critical | **Go** (ws loopback works in the dev build and in a release-signed build: 601/601 at 2 Hz, p95 10.1 ms; plain-HTTP SSE blocked; store-installed build not yet tested) | 20261216-1924, -2006, -2025, 20261217-0208-P3-link |
| C04 | Continuous real-time HUD updates | Critical | **Go** (release build, 2 Hz, Maps in front: 1800/1800 in 15 min, p95 10.6 ms; dev 2 Hz runs lost time only to HUD outages with the glasses unworn; a Bluetooth drop needs a manual restart, which is accepted by decision) | 20261216-1924, -1956, -2006, -2109, 20261217-0208, -0218-P3-link |
| C05 | Google Maps navigation notification accessibility | High | **Go** (3 of ≥ 3 sessions: walking and 2 simulated drives in driving mode; notifications captured in all 3, about once a second while moving; real passenger session deferred) | 20261216-2332, 20261217-0001, -0027-P4-notify |
| C06 | Navigation maneuver and distance extraction | High | **Go** (driving: maneuver icon 302/302; distance 285/302, 100% counting the no-distance moments at maneuver points as "now" by decision; 11 maneuver icons incl. exit, merge and 2 roundabout; exit number in text) | 20261216-2332, 20261217-0001, -0027-P4-notify |
| C07 | Background location acquisition on HarmonyOS | High | NotTested (background delivery shown: same 10 s cadence in background as in front, default settings; indoors the GPS provider gave assisted positions with 0 satellites, so GNSS fix rate and speed are still unmeasured) | 20261217-0043, -0104-P5-platform |
| C08 | Screen-off operation | High | **Go** (15 min locked with Maps navigating: HUD updates 1800/1800, GPS fixes ~1 Hz, Maps notifications ~1/s until the trip ended; phone physically on USB) | 20261217-0253-P5-platform |
| C09 | Glasses display timeout management | High | **Go** (no timeout while worn: 60 min in P2a, and 5, 15 and 22 min runs on 12-17; sleeps within minutes when not worn) | 20261216-2152-P2-persist, 20261217-0208, -0218-P3-link, -0253-P5-platform |
| C10 | Automatic rapp activation | Medium–High | **Go** (by decision, the requirement is that the driver can start the HUD manually, and that works; there is no documented auto-start, and the rapp doesn't restart by itself after a Bluetooth drop) | 20261217-0128-P3-link |
| C11 | Continuous-display battery consumption | Medium–High | NotTested (deferred past Phase 0 by decision: this phase tests basic functions only) | — |

Verdicts: `Go` · `ConditionalGo` (only with a workaround tested on hardware) · `NoGo` · `NotTested`.

## Phase 1 gate

**Gate**: **Open** (2026-12-17). All 4 Critical capabilities, C01–C04, are Go, and none is No-Go or
NotTested (spec FR-013a).

**Order of the tests (user, 2026-12-17)**: C03, C04 and C08 are done (all Go). **C11** (battery)
is deferred to a later phase: the current phase tests basic functions only (user, 2026-12-17).

**C07** waits for an outdoor test. Location depends on the local build, so it is better tested
once there is a release version with the basic functions.

**Recommendation**: **start Phase 1.** This matches the gate, since all 4 Critical capabilities
are Go. The architecture Phase 0 validated:
- **HUD:** an official-SDK rapp with leaderType phone and `"scenes": {"glasses": "always"}`. It
  stayed visible for 60 minutes worn, including with Google Maps in front (C01, C02).
- **Link:** an Android companion app serves `ws://127.0.0.1:8765` to the rapp. It works in a
  release-signed build at 2 Hz, with 100% delivery and p95 delay ≈ 10 ms (C03, C04).
- **Navigation data:** a NotificationListenerService reads Google Maps' navigation notification
  (C05, C06):
  - distance from the title;
  - road and exit number from the text;
  - remaining time, distance and ETA from the sub-text;
  - the maneuver from the large icon, matched by hash against a table.
- **Start:** the driver opens the HUD by hand. There is no automatic start, and that is accepted
  (C10).

Conditions to carry into Phase 1 (risks below):
- After any link drop, the driver has to reopen the HUD.
- Release builds need their own package name, `dev.googlemaphud.rayneoio.release`.
- The store-installed build has not been tested yet.
- C07 and C11 are still open. C07 waits for an outdoor test, and C11 is deferred to a later phase.

## Test conditions

| runId | Procedure | Phone / OS | Glasses / firmware | RayNeo AI app | SDK | Google Maps | leaderType | Transport | Travel mode | Phone settings |
|---|---|---|---|---|---|---|---|---|---|---|
| 20261216-1922-P1-static | P1-static | Huawei ALT-AL10 / HarmonyOS 4.2.0 (API 31) ¹ | RayNeo iO (ARGF30), Strix OS 1.0.8.13 ³ | _not recorded_ | @rayneo/rapp-pack 1.0.0 | — | phone | ws | stationary | none |
| 20261216-1924-P3-link | P3-link (2 Hz, 8.6 min) | Huawei ALT-AL10 / HarmonyOS 4.2.0 (API 31) ¹ | RayNeo iO (ARGF30), Strix OS 1.0.8.13 ³ | 1.1.2 ² | @rayneo/rapp-pack 1.0.0 | 25.35.00.798803015 ² | phone | ws | stationary | none |
| 20261216-1942-P3-link | P3-link (2 Hz, 1 min smoke test of the adb runner) | HUAWEI ALT-AL10 / HarmonyOS 4.2.0 (API 31), microG 0.3.11.250932-hw | RayNeo iO (ARGF30), Strix OS 1.0.8.13 ³ | 1.1.2 | @rayneo/rapp-pack 1.0.0 | 25.35.00.798803015 | phone | ws | stationary | none |

¹ Read over adb (`getprop`); the condition fields in the probe app were left empty for these runs.
² Read over adb at 19:41 the same evening; assumed unchanged since 19:22.
³ Glasses model and firmware read from the RayNeo AI app's "关于本机" (About) page on 2026-12-17 17:40: model RayNeo iO, model code ARGF30, Strix OS 1.0.8.13, glasses case firmware 1.1.42. No firmware update was installed or noticed during Phase 0 (2026-12-16 and 17), so it is assumed for every run. Serial number and MAC address are left out of the report.

From 20261216-1942 on, runs are driven over adb by `tools/probe-run.mjs`, which fills in the
phone-side conditions itself. `20261216-1944-P3-link` is a diagnostic run (rapp not running after
a failed redeploy, 0 acks) and is not evidence for any capability. `20261216-1947-P3-link` was
stopped as `blocked` after 90 s with 0 acks. The tester had restarted the rapp minutes earlier,
but the glasses link reported `renderReady: false` and no rapp client connected.
`20261216-2022-P3-link` was stopped as `blocked`: the rapp was still the ws build because the sse
push had rolled back.

From 20261216-1956 on, the phone conditions read over adb are: HUAWEI ALT-AL10, HarmonyOS 4.2.0
(API 31), microG 0.3.11.250932-hw, RayNeo AI 1.1.2, Google Maps 25.35.00.798803015. Travel mode is
stationary. From 20261216-2025 on, the phone screen is kept on over USB.

`20261216-2148-P2-persist` (P2a, 2.3 min) is not evidence. The runner's 90 s guard waited for
update acks, but P2 sends no updates, so it stopped a working run. The guard now waits for the
glasses' `hello` on P2. `20261216-2152-P2-persist` is the valid P2a run:
- Glasses worn, phone probe in front, phone screen kept on, stationary, Wi-Fi dev server.
- The USB/adb link dropped twice during the run (21:54 for ~3.5 min; ~22:12 until debugging was
  re-authorised at 22:15). The run kept recording on the phone, and a watcher stopped it at
  60 minutes.
- The phone was charging over USB throughout, so its battery figure is not a drain measurement.

`20261216-2309-P2-persist` is P2b: Google Maps in front with no route, glasses worn, screen on,
stationary.
- It was stopped at 7.6 minutes by decision (below), not at 60.
- An earlier P2b attempt at 22:54 never started a run. The runner's pre-start check took
  "dev host not connected" (the RayNeo AI app was in the background after P2a) for "HUD not
  displayed" and restarted a working HUD. The runner now brings the RayNeo AI app forward and
  checks again before restarting.

**Decision (user, 2026-12-16): P2b and P2c are run shorter than 60 minutes.**
- P2a already showed the HUD staying up for an hour while worn. P2b only changes which phone app
  is in front, so another full hour adds little.
- So the 60-minute SC-003 bar is applied to P2a only. P2b and P2c check that the HUD survives
  Google Maps in front, over a shorter window.

`20261216-2317-P2-persist` is P2c, 10 minutes:
- Google Maps in front from the start of the run. The tester started **walking** navigation at
  23:19:27, with the phone stationary on the desk.
- Glasses worn, screen on.

**Other runs cited in the findings.** These use the same phone, OS, RayNeo AI app 1.1.2,
`@rayneo/rapp-pack` 1.0.0, Google Maps 25.35.00.798803015 and leaderType phone as above. All were
read from each run's start record and recorded over adb. All are stationary indoors (P4 drives and
the C08 drive are simulated with a GPS mock), and the phone is charging over USB unless the row
says otherwise. Glasses: RayNeo iO (ARGF30), Strix OS 1.0.8.13, case firmware 1.1.42 (note ³).

| runId | Procedure, length | Build on the glasses | Transport, rate | Glasses | Phone app in front | Phone settings beyond "screen kept on over USB" | Status |
|---|---|---|---|---|---|---|---|
| 20261216-2006-P3-link | P3, 10 min | dev, ws | ws 1 Hz | not recorded | probe | none | evidence (C03, C04) |
| 20261216-2109-P3-link | P3 with Bluetooth-off and restart steps, 10 min | dev `p3-series-3-ws-worn`, dev server on Wi-Fi | ws 2 Hz | worn | probe | none | evidence (C04) |
| 20261216-2126-P3-link | P3, 1.8 min | ws build still running (polling push failed) | poll | not recorded | probe | none | blocked, not evidence |
| 20261216-2332-P4-notify | P4 session 1, 10 min | — | none | — | Google Maps, walking navigation | phone language Chinese | evidence (C05, C06) |
| 20261217-0001-P4-notify | P4 session 2 | — | none | — | Google Maps, driving navigation (simulated drive, 40 km/h) | GPS mock through the probe | evidence (C05, C06) |
| 20261217-0022-P4-notify, -0025 | P4 attempts | — | none | — | Google Maps | network-provider mock refused | stopped before navigation, not evidence |
| 20261217-0027-P4-notify | P4 session 3 | — | none | — | Google Maps, driving navigation (simulated drive, highway exit and roundabout) | GPS mock only | evidence (C05, C06) |
| 20261217-0043-P5-platform | P5 step 1, 20 min | — | ws (none sent: P5 sent no updates before the fix) | — | probe throughout (Home step never ran) | probe on default battery settings | foreground baseline (C07) |
| 20261217-0104-P5-platform | P5 step 1, 19 min | — | ws (none sent) | — | probe; home screen for 15 min | probe on default battery settings | evidence (C07, background delivery) |
| 20261217-0128-P3-link | P3 with Bluetooth off 31 s, 1 Hz | dev, ws | ws 1 Hz | worn | RayNeo AI app | RayNeo AI app: HarmonyOS auto-launch, launch by other apps and background activity on | evidence (C03, C10) |
| 20261217-0208-P3-link | P3, 5 min | release-signed `c03-release-ws`, package `.release`, dev server stopped | ws 2 Hz | worn | probe | RayNeo AI app launch settings on | evidence (C03, C04, C09) |
| 20261217-0218-P3-link | P3, 15 min | release-signed `c03-release-ws` | ws 2 Hz | worn | Google Maps | RayNeo AI app launch settings on | evidence (C04, C09) |
| 20261217-0245-P5-platform | P5 step 2 attempt | release-signed `c03-release-ws` | ws 2 Hz | worn | Google Maps (navigation not started) | as 0253 | aborted before the lock, not evidence |
| 20261217-0253-P5-platform | P5 step 2, 22 min | release-signed `c03-release-ws` | ws 2 Hz | worn | Google Maps, driving navigation (simulated drive, 12 km/h) | screen locked 15 min (secure lock screen), battery reported unplugged during the lock; RayNeo AI app launch settings on; probe default | evidence (C08, C09) |

## Findings

Each finding has the same fields (data-model.md → Finding): verdict, evidence, risks (unless Go),
workaround (Conditional Go), next step (No-Go / Not Tested), constitution conflict (if any), and
timebox days spent (Critical workarounds, ≤ 2).

### C01 — Persistent HUD rendering through the official SDK

- **Verdict**: Go (user decision, 2026-12-16, on the P2 evidence below)
- **Evidence**:
  - `20261216-1922-P1-static`: the probe built with the official SDK installed through the dev
    server and showed the fixed content (`88 km/h`, left-turn arrow, status line with the
    clock) on the physical glasses. Seen by the tester; the `hello` event reports
    `leaderType: phone` and `glassesVisible: true`. Visible for the whole 0.9-minute run.
    Devices: RayNeo iO glasses (model code ARGF30), Strix OS 1.0.8.13, glasses case 1.1.42;
    Huawei ALT-AL10 phone on HarmonyOS 4.2.0 (Test conditions, note ³).
  - `20261216-2152-P2-persist` (P2a: phone probe in front, screen on, glasses worn, stationary):
    **60.2 minutes visible, no loss of display; SC-003 bar met for P2a.**
    - The rapp's link to the probe opened at 21:52:16 and stayed open until the run was stopped
      at 22:52:28, so a visibility change would have been logged. None was.
    - The tester confirmed the HUD was still on at ~22:12, ~22:22 and 22:29, and again at the end.
    - A phone notification arriving (~22:22) didn't hide the HUD.
  - P2b and P2c (Google Maps in front): see C02.
- **Risks**: persistence while worn is shown only with the phone probe in front and the phone
  screen on (P2a), and over 7.6 / 10.0 min with Maps in front (P2b / P2c). Screen-off was later shown
  under C08 (Go).
- **Workaround / timebox**:
- **Next step**: none.

### C02 — HUD operation while Google Maps is in the foreground

- **Verdict**: Go (user decision, 2026-12-16, on the P2 evidence below)
- **Evidence**:
  - `20261216-2309-P2-persist` (P2b: Google Maps in front with no route, glasses worn, screen on):
    **7.6 minutes visible, no loss of display.**
    - The link was open from 23:09:17 to 23:16:52, so a visibility change would have been logged.
      None was.
    - The tester confirmed at 23:13 that the HUD was on, with Maps in front.
    - The run was shortened by decision; see Test conditions.
  - `20261216-2317-P2-persist` (P2c: Google Maps walking navigation running in front, phone
    stationary, glasses worn): **10.0 minutes visible, no loss of display.**
    - Navigation ran for the last 8.4 minutes.
    - The link was open from 23:17:50 to 23:27:51, and no visibility change was logged.
    - Shortened by decision.
  - Early sign: the HUD rapp keeps running and displayed while the RayNeo AI app is in the
    background. In P2a another app (the phone probe) was in front for 60 minutes and the HUD
    stayed visible. P2b and P2c, with Google Maps in front, are still to run.
  - The dev server loses its connection to the phone's DevTool while the RayNeo AI app is in the
    background (`No connected Host`). This affects testing only: HUD checks from the PC
    (`rapp ui summarize`) don't work in those runs.
- **Risks**:
- **Workaround / timebox**:
- **Next step**: none.

### C03 — Local HTTP or WebSocket communication

- **Verdict**: **Go** (user, 2026-12-17). Transport: `ws://127.0.0.1`. It works in a release-signed
  build. A store-installed build with developer mode off is still to be checked at submission.
- **Constitution conflict**: §5.3, §4.3, §4.4, §6.3, §6.4: the HUD can't restore itself after a link
  drop (see Constitution conflicts, item 1). Resolved by amendment: constitution 1.1.0, 2026-12-17.
- **Evidence**: _P3 runs per transport_
- **Transport comparison**:

| Transport | Connects? | Delivery (2 Hz) | p50 / p95 delay (ms) | Recovery after interruptions | Setup effort |
|---|---|---|---|---|---|
| ws | Yes: `ws://127.0.0.1:8765`, no setup beyond `networkHosts: ["127.0.0.1"]`. Works in the dev build and in a release-signed build (`20261217-0208-P3-link`: 601/601 at 2 Hz, see below) | 2 Hz: 100% while the HUD was up; 72.3% and 29.4% over two runs that lost time to HUD outages. 1 Hz: 601/602 (99.8%) | 2 Hz: 8.2 / 10.5. 1 Hz: 8.6 / 13.0 | After a 30 s phone Bluetooth drop the rapp was stopped by the Host and did not come back by itself (see below) | Low |
| sse | No: the client never connected to `http://127.0.0.1:8780/sse` in 90 s (`20261216-2025-P3-link`). Consistent with the SDK network policy | — | — | — | Blocked by policy |
| poll | No: the polling build never started on the glasses. Three pushes each installed and started the engine, then timed out waiting for a first frame. `http://127.0.0.1` is blocked by the same SDK policy as sse | — | — | — | Blocked (build wouldn't start) |
| wss | | | | | |

- **First ws run** (`20261216-1924-P3-link`, 2 Hz, 8.6 min, no planned interruptions): plain
  `ws://` to `127.0.0.1` is allowed by the RayNeo AI app, so research.md R1 and R2 are answered
  for WebSocket. While connected, every update was acked and shown (p95 10.5 ms).
  - At 6:00 the glasses side closed the socket abnormally (1006). Nothing connected for 141 s.
  - At 8:21 a new rapp process connected: its clock had restarted, and it logged `start` and
    `visible: false`.
  - The dev server log shows the glasses link going `renderReady: false` and back to `true` in the
    same window. The phone's screen timeout is 10 min, so the phone screen didn't cause it.
  - Likely cause: the glasses stopped rendering (taken off or asleep). The Host then restarted
    the rapp when rendering came back. This needs confirming.
  - SC-004 was not met for this run (72.3%), so the result counts against C04 until the cause
    is known.
- **Redeploys with the glasses idle**: two dev-server redeploys at 19:43 and 19:45 failed.
  - The first: `FIRST_FRAME_TIMEOUT`, "no first-frame completion arrived from the active display
    channel".
  - The second: `INTERRUPTED`, "restart explicitly".
  - Both times the running build reported `HOST_ERROR`, and the rapp stayed down until restarted
    by hand.
  - So a rapp that loses its display channel doesn't always come back by itself. This is a risk
    for C01 and C04.
- **ws, 2 Hz, with interruptions** (`20261216-1956-P3-link`, 10 min, 29.4% delivered):
  - Every update was acked until the 2:00 interruption.
  - The phone's Bluetooth went off for 30 s. The Host reported the rapp `STOPPED`.
  - After Bluetooth came back, the glasses reconnected but stayed `renderReady: false`. No update
    reached the glasses for the next 7 minutes. The scheduled restart at 7:00 failed ("No connected
    Host": the dev link to the PC ran over Wi-Fi, which the airplane-mode step had cut).
  - The HUD came back only after the tester re-paired the developer tool, about 9:20 into the run.
  - Recovery after a Bluetooth drop therefore needed manual steps. This counts against C04.
- **ws, 2 Hz, glasses worn, with recovery checks** (`20261216-2109-P3-link`, 10 min, build
  `p3-series-3-ws-worn`, dev server on Wi-Fi):
  - Overall: 536 of 1203 acked (44.5%), p50 7.1 ms, p95 13.1 ms. While the HUD was up, all
    updates arrived.
  - Bluetooth off for 30 s at 1:00: no update reached the glasses for 60 s after Bluetooth came
    back, even though the glasses were worn. A manual `rapp restart` brought updates back
    **5 s** later. Recovery is possible, but not by itself.
  - `rapp restart` at 6:00 (force-stop and reopen): the stop took effect, but the relaunch timed
    out waiting for a first frame from the glasses. The runner tried 3 times and the operator 3
    more. The glasses link reported `renderReady: true`, yet the HUD stayed off from 6:00 to the
    end of the run, and afterwards.
  - The polling check that followed stopped at its HUD check (HUD not displayed).
- **poll** (`20261216-2126-P3-link`): **not a valid result.** The push of the polling build had
  failed ("HTTP read timed out"), so the glasses were still running the ws build while the phone
  served polling. That's why there were 0 acks in 1.8 minutes.
  - A later push of the polling build (`5-cf909c5f5dda`) installed and started the engine, but
    timed out waiting for a first frame (`FIRST_FRAME_TIMEOUT`), and the rollback failed too.
    The polling push before run 2126 (`2-09d3f81b2d82`) failed the same way.
  - The rapp logs show no runtime error from the polling build.
  - The ws build, from the same source apart from the transport constant, starts normally. So the
    polling code path (`fetch` to `http://127.0.0.1:8780`) seems to stop the rapp from rendering
    at all, not just fail to connect.
  - Polling isn't worth more debugging. The SDK policy blocks plain HTTP to loopback, and ws
    already works.
- **ws, 1 Hz, no interruptions** (`20261216-2006-P3-link`, 10 min): 601 of 602 acked and shown,
  p50 8.6 ms, p95 13.0 ms, longest gap 1.1 s, no reconnects, HUD displayed throughout.
- **sse** (`20261216-2025-P3-link`, build `p3-series-2-sse` confirmed deployed): the phone
  listened on port 8780 for 90 s and no client connected. The run was stopped as `blocked`.
- **SDK network policy** (`@rayneo/rapp-pack` 1.0.0, `api/API_REFERENCE.md` §网络：http):
  - The rule covers HTTP/fetch, WebSocket and TCP/UDP: production rapps may only use `https`
    on port 443 to an exact `networkHosts` host.
  - Debug builds may reach literal `127.0.0.1` / `10.0.2.2` with the build parameter
    `NETWORK_ALLOW_DEVELOPMENT_LOOPBACK=true`. The manifest can't turn this on. The parameter
    doesn't appear in this SDK's packer, so it is probably set in the Host's own build.
  - Observed on this Host (RayNeo AI 1.1.2): `ws://127.0.0.1` works from a dev-server build, and
    plain `http://127.0.0.1` (SSE) does not.
  - **Risk for C03:** a production rapp might not be allowed to reach the phone over loopback,
    by any transport. If it were blocked, the remaining options would be `https`/`wss` on port 443
    to an exact host, which an ordinary Android app can't listen on without root. The release
    test below found **ws loopback allowed**.
- **Release-signed build, 2026-12-17 (`20261217-0208-P3-link`)**:
  - How the package was made:
    - The tester created an application release key with `rapp signing init --type app-release`.
    - The package was built with `rapp build --mode release`. The public key is **not yet
      registered** with the RayNeo platform, so the signature reads `trust: self-signed`.
    - It was installed from the RPK through DevTool → 导入 RPK, with developer mode on, and opened
      from Park. The dev server was stopped.
  - Package name: `dev.googlemaphud.rayneoio.release` (display name GoogleMapHUD-release).
    - The RayNeo AI app refused the same package name signed with the release key: "the updated
      app signature is different from the original one", because the dev-signed build was already
      installed under that name.
    - The app offers no uninstall, so the release build got its own package name. It installs
      alongside the dev build.
  - Same rapp code as the dev runs, build stamp `c03-release-ws`, confirmed by the hello.
    ws://127.0.0.1:8765 at 2 Hz, glasses worn, probe in front, stationary, 5 minutes.
  - **Result:** 601 of 601 updates after the first connection were acknowledged and shown
    (`visible: true`). p50 / p95 delay 8.1 / 10.1 ms, max 24.1 ms. Longest gap between acks
    0.53 s, no reconnects. SC-004 bar met.
  - Not covered:
    - A package installed from the store after platform review, with developer mode off. The
      Host might apply the network rule differently there.
    - Whether platform registration changes anything.
- **Test setup on 2026-12-16:** the glasses were powered on but not worn; they lay next to the
  phone for every run. Every HUD outage that day matches the glasses display going to sleep while
  unworn:
  - the 6:00 drop in `20261216-1924-P3-link`;
  - `renderReady: false` with failed pushes while the glasses sat idle;
  - restarts that worked only shortly after the tester handled the glasses.

  Working hypothesis: the glasses turn their display off when not worn (wear detection), and the
  Host stops or can't start the rapp until rendering returns.

  The worn run `20261216-2109-P3-link` only partly supports this. With the glasses worn, the HUD
  stayed up until the planned interruptions. But it still didn't recover by itself after a
  Bluetooth drop, and it couldn't be relaunched after a force-stop. So not wearing the glasses
  explains the unplanned outages, but not the recovery problems.
- **Dev-workflow notes** (these affect testing, not the product):
  - Dev-server pushes succeed only while the phone is awake and unlocked, with the RayNeo AI
    app in front and the glasses rendering. Otherwise the push fails with `FIRST_FRAME_TIMEOUT`
    or `HOST_BACKGROUND` and rolls back.
  - `rapp restart` then restarts the last build that installed.
  - The developer tool only holds its PC connection while the phone is awake and unlocked.
  - Unattended runs therefore keep the screen on while plugged in (`stay_on_while_plugged_in=7`).
    The dev server ran over USB for some runs, but the USB link dropped whenever the phone moved.
    It ran over Wi-Fi (`npm run dev -- --network`) from run 2109 on.
- **Risks**: loopback blocked in production builds (above); HUD not recovering by itself after a
  Bluetooth drop.
- **Decision (user, 2026-12-16)**: automatic recovery isn't required for Phase 1, so it doesn't
  block C03 or C04. Reasons given:
  - While driving, the phone stays in the car near the glasses, so Bluetooth shouldn't go out
    of range.
  - If the link does drop, the driver can bring the HUD back by hand once Bluetooth is back.
    This was first planned as a restart from the glasses. The SDK has no glasses launcher for
    rapps, so it means confirming the restore prompt on the phone (below).

  Delivery for C04 is therefore judged on stretches where the HUD was up. Outages that a manual
  restart fixed are reported, but don't count as failures.
- **Why the HUD doesn't recover by itself (SDK docs, `docs/en-us/foundation/rapp.md`)**: after a
  link loss, a scene on the other device resumes only when the user confirms on the device
  running the app. This rapp runs on the phone (leaderType phone), and its manifest declares
  `"scenes": {"glasses": "always"}`.
  - For an `always` scene the phone shows a "reconnecting / restore / exit" prompt. A decline or
    a timeout keeps the HUD hidden.
  - So automatic recovery is ruled out by design, and recovering means a tap on the phone, not
    an action on the glasses.
  - Glasses-side launching isn't available either: the SDK notes that "production glasses
    Launcher support" is still pending.
  - During the runs nobody watched the phone, so any prompt timed out. That explains why every
    drop needed `rapp restart`.
  - For Phase 1 this means the driver has to tap the phone, which is mounted in the car, to
    bring the HUD back. Phase 1 should check how long the prompt waits and whether a `flexible`
    scene behaves better.
  - Observed 2026-12-16 21:32: after the failed polling push and rollback, the phone showed the
    rapp open with "Waiting for the device to connect", and no restore prompt appeared.
    - The glasses link was connected, but the glasses kept switching between ready to render and
      not ready.
    - A PC `rapp restart` brought the HUD back on the first try once the glasses were ready.
    - This outage came from the failed push, not a link loss, so it doesn't settle whether the
      prompt appears after a Bluetooth drop.
  - **Bluetooth-drop check, 2026-12-16 21:42** (HUD displayed beforehand, glasses worn, tester
    watching the phone): phone Bluetooth off at 21:42:05, back on at 21:42:36. Phone screenshots
    were taken 15 s into the drop and every ~10 s for 93 s afterwards.
    - Within 15 s of the drop, the phone had closed the GoogleMapHUD page and gone back to the
      DevTool screen.
    - **No reconnecting / restore / exit prompt appeared** in any phone screenshot (the tester
      watched the phone and glasses and saw no prompt or message on either).
    - The glasses reconnected over Bluetooth, but the HUD wasn't redisplayed within 93 s. The dev
      server logged `HOST_ERROR` runtime errors for the build and a Host disconnect/reconnect.
    - So on this Host (RayNeo AI 1.1.2, dev build) a Bluetooth drop **ends the rapp** rather than
      offering a restore. A driver would have to reopen the rapp on the phone, and no control for
      that was found on the glasses.
    - This contradicts the SDK docs' description of `always` scenes. It's worth a question to
      RayNeo, and Phase 1 should check whether a release-installed rapp behaves the same way.
  - **Retest, 2026-12-17 01:30, `20261217-0128-P3-link`**, with the RayNeo AI app's HarmonyOS
    launch settings opened (auto-launch, launch by other apps, background activity; see C10).
    - Setup: ws at 1 Hz, glasses worn, tester watching, RayNeo AI app in front. Phone Bluetooth
      off at 01:30:54 and back on at 01:31:25. The runner allowed 150 s for recovery without
      manual steps.
    - **Same result as on 12-16.** In phone screenshots taken every ~8 s from 15 s into the drop,
      the phone showed the DevTool screen, with no reconnecting / restore / exit prompt.
    - No update reached the glasses in the 150 s after Bluetooth returned.
    - The runner's `rapp restart` at 01:34:02 brought the HUD back. Updates flowed again 5 s later,
      and the tester confirmed the HUD was back.
    - Longest gap between acks: 187 s. Before the drop and after the restart, every update was
      acknowledged (p95 delay 10.5 ms).
    - So the HarmonyOS launch settings don't make the rapp survive or recover from a Bluetooth
      drop on this dev build.
- **Next step**: when the app is submitted, repeat the check with the store-installed package and
  developer mode off.

### C04 — Continuous real-time HUD updates

- **Verdict**: **Go** (user, 2026-12-17)
- **Evidence**: all ws over `127.0.0.1`. Delivery is judged on stretches where the HUD was up
  (decision under C03, 2026-12-16).
  - **Release-signed build, Google Maps in front, 2 Hz for 15 min (`20261217-0218-P3-link`)**:
    - Setup: glasses worn, stationary, dev server stopped. The build stamp `c03-release-ws` was
      confirmed by the hello.
    - **1800 of 1800 updates after the first connection were acknowledged and shown**
      (`visible: true`). The 4 not acknowledged were sent before the glasses connected.
    - p50 / p95 delay 6.2 / 10.6 ms, max 21.7 ms. Longest gap between acks 0.59 s, no reconnects.
      SC-004 bar met.
  - Release-signed build, probe in front, 2 Hz for 5 min (`20261217-0208-P3-link`): 601/601, p95
    10.1 ms, longest gap 0.53 s, SC-004 bar met.
  - Dev builds, 2026-12-16 (C03 table):
    - 1 Hz for 10 min (`-2006`): 601/602, p95 13.0 ms.
    - 2 Hz: 100% while the HUD was up. Runs with the glasses lying unworn lost time to HUD outages
      (72.3% and 29.4% overall), consistent with the display sleeping when not worn (C09).
  - Interruptions:
    - After a 30 s Bluetooth drop, the HUD did not come back by itself (2026-12-16, and the
      2026-12-17 retest `20261217-0128-P3-link`).
    - A manual restart brought updates back within 5 s. Under the 2026-12-16 decision, these
      outages are reported but don't count as delivery failures.
- **Risks**:
  - Any link drop needs a manual restart of the HUD (C03, C10).
  - The display sleeps when the glasses aren't worn (C09).
  - The longest run is 15 min at 2 Hz on the release build. Longer runs were on the dev build
    (P2a, 60 min, no updates sent).
- **Next step**: none for Phase 0. In Phase 1, run the HUD on the release build through a
  full simulated drive, and later a real passenger trip.

### C05 — Google Maps navigation notification accessibility

- **Verdict**: **Go** (user, 2026-12-17). All 3 required sessions captured the navigation notifications;
  the drives were simulated, and the real passenger session is deferred (FR-008 as amended).
- **Evidence**:
  - `20261216-2332-P4-notify`, session 1: walking navigation, phone stationary on the desk, Google
    Maps in front, phone language Chinese.
    - The probe's notification listener (granted access) captured **7 Google Maps navigation
      notification events** (category `navigation`, ongoing, channel `1_foreground_1`), plus 1
      removal when the tester restarted the route.
    - 6 of the 7 carried the route details (see C06). The 7th was the "正在启动导航…"
      ("Starting navigation…") placeholder posted before the route was computed.
    - A route that was already running posted no updates while the phone sat still, so the tester
      restarted navigation at 23:34:58. The run was 10 minutes.
  - `20261217-0001-P4-notify`, session 2: **driving-mode navigation on a simulated drive** (spec
    FR-008, Phase 0).
    - The probe moved the phone's mock location along a 2.8 km, 10-point route at 40 km/h. Maps
      accepted the mock location (through microG) and navigated in driving mode, showing the car
      moving at 24 mph.
    - Maps planned its own 1.5 km route to the same end point. As the simulated car followed the
      tester's route, Maps rerouted along the way.
    - **205 notification events**, 203 of them from the driving navigation. The other 2 were left
      over from session 1's walking route.
    - 197 driving notifications carried route details. While moving, they updated about once a
      second (median gap 1.06 s, longest 16 s).
    - The other 6 driving events were the "starting navigation" placeholder (twice), 2 empty
      updates, a "继续导航" ("continue navigation") prompt on another channel, and a post-arrival
      "我们带您到达目的地了吗？" ("did we get you there?") feedback notification.
    - **Privacy:** after arrival, one notification's sub-text held the Google account's **email
      address**, and the feedback text named the destination. Both stay in the local log only. The
      analyser now redacts emails, destination names, and Chinese- and English-style road names
      from its examples (FR-018).
    - The tester saw the car arrive at the end. The run stopped at 00:14, and the simulated drive
      stopped with it.
  - `20261217-0027-P4-notify`, session 3: **driving-mode navigation on a simulated drive through a
    highway exit and a roundabout** (spec FR-008, Phase 0).
    - The probe held the mock location at the start of a 1.6 km, 7-point route for 5 minutes while
      the tester started driving navigation, then drove it in about 2¼ minutes. The speed was set per
      stretch: 90 km/h on the highway, 50 on the ramp, 20–30 on streets.
    - Only the GPS test provider could be mocked: HarmonyOS refused to replace the network provider
      (`IllegalStateException`). Maps followed the GPS mock alone and showed the car moving (18 mph
      in the roundabout).
    - Two earlier attempts, `20261217-0022` and `-0025`, stopped before navigation because of that
      refusal. They are not evidence.
    - **107 notification events**: the "starting navigation" placeholder, then 106 route
      notifications, about once a second while moving (103 updates in 133 s). The navigation
      notification was removed at 00:37:42, when the run ended.
    - No post-arrival notifications appeared this time.
  - A real passenger session is deferred to a later phase (FR-008 as amended).
- **Risks**:
  - Notification text follows the phone language (Chinese here), so parsing has to handle
    localized formats such as `米`/`公里` and `小时`/`分钟`.
  - A stationary phone gets updates only every ~2 minutes. That is irrelevant while driving
    (about once a second), but the HUD will look frozen while stopped.
  - Maps' post-arrival notifications carry personal data (account email, destination name).
    Phase 1 must not log or forward them.
- **Next step**: in a later phase, repeat in a real car with the tester as a passenger, to confirm
  that update timing matches the simulated drives.

### C06 — Navigation maneuver and distance extraction

- **Verdict**: **Go** (user, 2026-12-17). Maneuver type and distance are available in every driving
  notification, counting the no-distance moments at maneuver points as "now" (decision below).
- **Evidence**: _P4 field table_
- **Navigation detail mapping**:

| Detail | Extras key or icon | Walking (session 1) | Driving (session 2, simulated) | Driving (session 3, simulated) | Driving total | Form |
|---|---|---|---|---|---|---|
| Maneuver type | `android.largeIcon` (125×125 PNG, white arrow on transparent) | 6/6 | 196/196 | 106/106 | 302/302 | image only; no maneuver text |
| Distance to maneuver | `android.title` | 6/6 | 183/196 (93.4%) | 102/106 (96.2%) | 285/302 (94.4%) | text, e.g. `0 米`, `280 米` |
| Upcoming road name | `android.text` | 6/6 | 196/196 | 106/106 | 302/302 | text, e.g. `驶向<addr>` ("head toward …"), `<addr>` |
| Remaining distance | `android.subText`, 2nd part | 6/6 | 196/196 | 106/106 | 302/302 | text, e.g. `6.3 公里`, `950 米` |
| Remaining time | `android.subText`, 1st part | 6/6 | 196/196 | 106/106 | 302/302 | text, e.g. `5 分钟`, `0 分钟` |
| ETA | `android.subText`, 3rd part | 6/6 | 196/196 | 106/106 | 302/302 | text, e.g. `预计00:11到达` |
| Highway exit number | `android.text`, before the road | — | — (no exit) | 17/17 exit notifications | 17/17 | text, `<n> 号出口  / <addr>` ("exit n / road") |
| Roundabout exit | `android.largeIcon` only | — | — | 27/27 roundabout notifications | 27/27 | the icon shows which way the exit leaves; no exit ordinal in the text |
| Lane guidance | — | — | — | not in the notification | — | Maps showed lane arrows on screen; no extras key carries them |

_Shares are of route notifications. They exclude the "starting navigation" placeholder, empty
updates, the "continue navigation" prompt, the post-arrival notifications, and session 1's
leftovers in session 2._

- **Distance gaps:** in both drives, the 17 driving notifications without a distance all came
  **at a maneuver point**: as the distance to a turn, the exit or the destination reached zero, or
  (once, in session 3) the moment the car started moving.
  - Icon and road text were present in each. A distance returned in the next update: within
    about 1 s in most cases, and at most 10.5 s, near the end of session 2's route.
  - So, counting every notification, distance is at 94.4% in driving, just under SC-005's 95%.
    Counting the maneuver moments as "now", where the HUD would show the maneuver with no distance,
    it is 100%.
  - **Decision (user, 2026-12-17):** a notification with no distance at a maneuver point counts as
    "now". SC-005 is met at 100% for driving. Phase 1 must show the maneuver with no distance (or
    "now") when the distance is empty, not hide it.
- **Maneuver icons seen** (stored in `probe-data/icons/`). Each was byte-identical every time:

| Icon (sha256, first 12) | Maneuver | Seen (session 1 / 2 / 3) |
|---|---|---|
| `225c6790a4a9` | Head straight (arrow with a dashed tail), at the start and after reroutes | 5 / 10 / 3 |
| `ca320cb517ef` | Turn right | 1 / 144 / 26 |
| `dd0f0d243f72` | Turn left | 0 / 7 / 0 |
| `7304032db24c` | Destination ahead (map pin) | 0 / 33 / 0 |
| `cf8d2219c192` | Arrive: destination on the right (pin right of a road) | 0 / 4 / 0 |
| `bf49a6cdd5ab` | Arrive: destination on the left (pin left of a road) | 0 / 0 / 9 |
| `e4352bcc6384` | Take the exit on the right (ramp arrow) | 0 / 0 / 17 |
| `c61aa3ebd862` | Merge (two lanes joining) | 0 / 0 / 24 |
| `914aeb149309` | Roundabout, exit to the left (arrow around the circle) | 0 / 0 / 15 |
| `a717ced8d0bf` | Roundabout, straight through | 0 / 0 / 12 |

  Session 3's icons were matched to maneuvers from the notification timeline and two phone
  screenshots taken during the drive (the exit and the roundabout steps).

  - So maneuver type can be read by matching the icon's hash (or pixels) against a small table
    built from captured icons, with no OCR or ML.
  - Phase 1 needs the rest of the table (slight and sharp turns, U-turn, left exits, other
    roundabout exits, keep left/right). The table must also survive Maps updates, which may redraw
    the icons.
- **Risks**:
  - The maneuver exists only as an image. A Maps update that redraws the icons would break
    hash matching until the table is rebuilt.
  - Roundabouts are told apart only by the icon. The text gives no exit ordinal ("2nd exit"), so
    every roundabout variant needs its own table entry.
  - Lane guidance is not available from the notification.
- **Next step**: in Phase 1, build the icon table out to the maneuvers not yet seen, and check it
  against each Maps update.

### C07 — Background location acquisition on HarmonyOS

- **Verdict**: NotTested (background delivery shown; real GNSS fixes not yet measured)
- **Evidence**: quickstart P5 step 1, phone stationary on the desk indoors, screen kept on, default
  HarmonyOS battery settings for the probe. The probe asked the native GPS provider for a fix
  every 1000 ms.
  - `20261217-0043-P5-platform` (20 min) is a **foreground baseline**. Home was never pressed: the
    runner held scheduled steps until the glasses acknowledged an update, and P5 sends none. The
    runner now exempts the Home and front steps.
    - Result: 119 fixes, one every ~10.1 s (gaps 10.0–10.3 s).
  - `20261217-0104-P5-platform` (19 min): probe in front for 2 min, Home pressed at 01:06:06 (in the
    background for 15 min), back in front at 01:21:07.
    - **Background: 89 fixes at 0.10 Hz**, the same cadence as in the foreground (gaps
      10.0–10.4 s, fix age under 0.1 s). HarmonyOS did not throttle or cut off location for the
      backgrounded probe.
    - A Huawei system-update dialog opened on the home screen after Home was pressed and was left
      alone.
  - **The fixes were not satellite fixes.** The phone's GPS provider reported `satellites=0`,
    `QUICKGPS=true`: indoors, HarmonyOS feeds an assisted position into the GPS provider every 10 s.
    - All 231 fixes in both runs had accuracy 30 m and speed, bearing and altitude 0, with
      `hasSpeed` set.
    - So the analyser's "share with speed" (100%) says nothing here. The 1 Hz rate asked for was
      not reached because there was no GNSS signal.
  - No coordinates are logged. The fix records hold only provider, speed, bearing, altitude,
    accuracy, fix age and the foreground/screen state.
- **Risks**:
  - Without satellites, HarmonyOS still reports "GPS" fixes, with speed 0 and `hasSpeed` true. Phase
    1 cannot trust `hasSpeed` alone. It should check the satellite count (the fix extras carry
    `satellites`) or the accuracy, and show speed as unavailable otherwise (constitution §3.4).
  - The fix rate with real satellite reception, in the foreground and the background, is still
    unknown.
- **Next step** (on hold, user, 2026-12-17): repeat P5 step 1 outdoors, with sky view, once there is
  a release version with the basic functions. Log the satellite count from the fix extras.

### C08 — Screen-off operation

- **Verdict**: **Go** (user, 2026-12-17). To be rechecked on real battery when C11 is tested in a later phase.
- **Decisions**: on 2026-12-16 the locked-phone test was deferred. On 2026-12-17 the tester put it
  back in the order, after C04.
- **Evidence**: `20261217-0253-P5-platform` (22 min), quickstart P5 step 2.
  - Setup:
    - Release HUD build (`c03-release-ws`) on the worn glasses, with ws updates at 2 Hz.
    - Google Maps in driving navigation on a **simulated drive** (route 1, 2.8 km at 12 km/h,
      GPS mock).
    - The probe captured notifications and recorded GPS fixes, running as a foreground service
      with no wake lock.
    - The RayNeo AI app had the HarmonyOS launch settings on (C10). The probe had default
      settings.
  - At 02:58:10 the runner turned the screen off (the phone locked, with a secure lock screen) and
    reported the battery as unplugged (`dumpsys battery unplug`), so power saving applies as off
    the charger. At 03:13:10 it turned the screen back on.
  - The probe now sends updates in P5 as the quickstart intends; before, P5 sent none. An earlier
    attempt, `20261217-0245`, was aborted before the lock because Maps was still on the previous
    trip's arrival card and navigation hadn't started.

  | Phase | HUD updates acked / longest gap | GPS fixes / longest gap | Maps notifications |
  |---|---|---|---|
  | Before lock (5 min) | 604, 0.6 s | 282, 1.1 s | 87 (82 with distance, all with icon) |
  | **Locked (15 min)** | **1800, 0.6 s** | **878, 1.1 s** | **113 until the trip ended at 03:02:28** (107 with distance, 112 with icon) |
  | After wake (2 min) | 238, 0.6 s | 114, 1.1 s | 0 (trip over) |

  - Overall, 2642 of 2643 updates were acknowledged and shown (the 1 missing was sent before the
    glasses connected). p50 / p95 delay 4.6 / 10.3 ms, no reconnects.
  - **Nothing slowed down while locked.** Updates, fixes and notifications kept the same cadence
    as with the screen on.
  - Maps stopped posting at 03:02:28 because its trip ended, not because of the lock. Maps had
    planned a shorter route to the same destination and counted the car as arrived (last
    notifications: 10 m remaining, destination icon). The simulated car kept going along the
    longer route 1 until 03:08.
  - Maps switched the notification channel from `1_2` to `1_foreground_1` near the end. The
    listener captured both.
- **Risks**:
  - The phone stayed physically on USB power. Reporting the battery as unplugged applies
    Android's power-saving idle, but HarmonyOS's own background management may behave
    differently on real battery. This needs rechecking with the C11 battery run (off USB), now
    deferred to a later phase.
  - 15 minutes locked; longer trips are untested.
- **Next step**: recheck on real battery together with C11, in a later phase.

### C09 — Glasses display timeout management

- **Verdict**: **Go** (user, 2026-12-17). No display timeout while worn. The display sleeps only when
  the glasses are taken off.
- **Evidence**: _P2 runs; any timeout recorded as a limitation (spec FR-002a)_
  - Early sign (P3 runs, 2026-12-16): with the glasses powered on but not worn, rendering stopped
    within minutes of the last handling, and the rapp stopped with it (see C03, "Test setup").
    This is consistent with the display sleeping when the glasses aren't worn.
  - `20261216-2152-P2-persist` (P2a, glasses **worn**, idle, no updates sent): no display timeout
    in 60.2 minutes. Display sleep therefore seems tied to wearing the glasses, not to idle time.
  - 2026-12-17, glasses worn: no display timeout in any run. Every update was acknowledged with
    `visible: true`:
    - `20261217-0208-P3-link`: 5 min.
    - `-0218-P3-link`: 15 min.
    - `-0253-P5-platform`: 22 min, including 15 min with the phone locked.
- **Risks**: if the display sleeps while worn in conditions not yet tested, or wear detection misfires during
  driving, the HUD drops out and (per C03/C04) does not come back by itself.
- **Next step**: no Phase 0 work left. In later phases, watch for display sleeps while worn
  during long drives.

### C10 — Automatic rapp activation

- **Verdict**: **Go** (user, 2026-12-17)
- **Constitution conflict**: §5.3, §4.3, §4.4, §6.3, §6.4: the HUD can't restore itself after a link
  drop (see Constitution conflicts, item 1). Resolved by amendment: constitution 1.1.0, 2026-12-17.
- **Decision (user, 2026-12-17)**: the requirement for C10 is that the driver can start the HUD
  manually. Automatic start, or the rapp coming back by itself after a link loss, would be welcome
  but is not required. Manual start works on the hardware: the rapp was opened and restarted many
  times during Phase 0, most recently at 01:34 on 12-17.
- **Evidence**: documented mechanisms only (research.md R7).
  - SDK docs (`@rayneo/rapp-pack` 1.0.0: `api/API_REFERENCE.md`, `docs/*/foundation/rapp.md`),
    checked 2026-12-17:
    - No API or manifest field starts a rapp automatically, at boot, on Bluetooth connection, or on
      a phone event such as navigation starting.
    - The only deep-link API (`externalLinks`) hands a one-time authorisation code back to a running
      rapp. It does not launch one.
    - Desktop widgets (`board.makeWidgetPreview`) can be saved from a running Board, but the docs
      say the production glasses Launcher is not delivered yet.
  - RayNeo AI app 1.1.2, checked by the tester 2026-12-17 (quickstart P5 step 4): **no setting** in
    the app starts a rapp automatically, when the glasses connect, or on a phone event.
  - HarmonyOS settings changed by the tester the same day, for the **RayNeo AI app**: App launch set
    to manual, with 允许自启动 (allow auto-launch), 允许关联启动 (allow launch by other apps) and
    允许后台活动 (allow background activity) all on.
    - These let the host app start and stay alive by itself. They don't start a rapp.
    - Runs from here on use these settings. Earlier runs used the defaults.
- **Risks**: if nothing starts the rapp automatically, the driver has to open it on the phone before
  each trip (and again after a Bluetooth drop, see C03/C04).
  - Bluetooth-drop retest with these settings (`20261217-0128-P3-link`, details under C03): the
    rapp still closed on the drop and did not come back within 150 s. It needed a restart from the
    computer.
- **Next step**: optional, not a blocker. Ask RayNeo whether automatic start or a glasses-side
  Launcher is planned. Re-check the Bluetooth-drop behaviour with a release-installed rapp in
  Phase 1.

### C11 — Continuous-display battery consumption

- **Verdict**: NotTested
- **Decision (user, 2026-12-17)**: deferred to a later phase. The current phase tests basic
  functions only.
- **Evidence**: none. All runs so far had the phone charging over USB, so their battery figures
  are not drain measurements.
  - Prepared for the later run: adb over Wi-Fi works on this phone (`adb tcpip 5555`, then
    `adb connect <phone IP>:5555`), so a run can be controlled with USB unplugged. It was switched
    back to USB-only afterwards. The glasses' battery can't be read over adb; the tester reads it
    from the RayNeo AI app (it read 100% on 2026-12-17; no run was started).
- **Risks**: drain of the phone (GPS, Maps, companion app, Bluetooth) and of the glasses (display
  always on) over a long drive is unknown.
- **Next step**: in a later phase, run quickstart P6 for 60 minutes off USB, with the phone locked
  and Maps navigating. Recheck C08 in the same run.

## Limitations

- **The render hop isn't measured (applies: `leaderType` = `phone`).** The glasses probe's code
  runs inside the RayNeo AI app on the phone (P1 and P3 `hello` events). So the measured delay,
  half the acknowledged round trip, ends when the phone-side scene state is updated. It doesn't
  include the Host-to-glasses render hop (research.md R4). A one-off slow-motion video check
  would cover that hop if the owner wants it.
- **Measurement definition:** delivery share counts updates sent after the glasses first
  connected in a run. Updates sent before any client is connected are reported separately
  (`Raw share`).

## Risks tracked for later phases

_High and Medium–High findings that don't block Phase 1 (spec FR-013c)._

- **HUD doesn't recover by itself after a link drop** (C03/C04/C10, Medium–High).
  - Seen after Bluetooth was off for 30 s, after the glasses slept, and after a force-stop.
  - No restore prompt appeared, even with HarmonyOS auto-launch allowed for the RayNeo AI app.
    The driver has to reopen the rapp on the phone.
  - Accepted by decision (2026-12-16, 2026-12-17). Phase 1 should detect the drop and tell the
    driver (on the phone) that the HUD needs reopening.
  - **Phase 1 update (2026-12-17):** done. The companion alerts 5–6 s after a drop (3/3), and speed
    is back 1.3 s after reopening ([Phase 1 validation report](../../002-gps-speedometer/report/validation-report.md)).
- **Store-installed build not tested** (C03). Loopback worked in a self-signed release build
  imported with developer mode on. The SDK only promises loopback for debug builds. Recheck with
  the store-installed package and developer mode off at submission.
- **Dev and release builds can't replace each other** (C03). The RayNeo AI app ties a package name
  to its first signing key and offers no uninstall. Release builds use
  `dev.googlemaphud.rayneoio.release`.
- **Maneuver only as an icon** (C06, High). A Maps update that redraws icons breaks hash matching
  until the table is rebuilt. Roundabout exit ordinals and lane guidance aren't in the
  notification.
- **Localized notification text** (C05/C06, High). The phone language (Chinese here) decides the
  formats (`米`/`公里`, `分钟`, `预计…到达`, `号出口`). Parsing must handle each language used.
- **Personal data in Maps notifications** (C05, High). After arrival, the notifications carry the
  account email and the destination name. They must not be logged or forwarded.
- **"GPS" fixes without satellites** (C07, High). Indoors, HarmonyOS reports assisted fixes on the
  GPS provider with speed 0 and `hasSpeed` set. Speed must be gated on the satellite count or the
  accuracy. Real GNSS rate is unmeasured (outdoor test on hold).
  - **Phase 1 update (2026-12-17, C07):** gated on ≥ 4 satellites and ≤ 25 m accuracy; indoors the HUD
    shows `--`, never 0. Outdoors: first fix under 1 s, about 1 Hz, median 47 satellites, 4.7 m.
    Near buildings the chip lost lock for up to 63 s (satellites visible, none used), screen on or
    off. Accepted by the owner for Phase 1.
- **Locked phone on battery** (C08, High). 15 minutes locked worked on USB power, with the battery
  reported unplugged. Recheck on real battery with C11, in a later phase.
  - **Phase 1 update (2026-12-17):** outdoors, unplugged and locked, the companion kept updating the
    HUD. HarmonyOS froze it only when it had no location permission and default launch settings;
    with location "all the time" and the launch settings allowed, it ran in both modes.
- **Battery drain unknown** (C11, Medium–High). All runs so far were on USB power.
  - **Phase 1 update (2026-12-17):** still open. The 60-minute battery run (V5) is deferred until the
    full function (navigation) is delivered (owner decision).

## Constitution conflicts

_Findings that conflict with the constitution (spec FR-014). Each needs the deviation procedure in
the constitution's Governance section, including explicit project-owner approval, before the
constitution is amended._

### 1. The HUD can't restore itself after a link drop (C03, C04, C10)

- **Affected requirements**:
  - §5.3 Expected Runtime Behavior, "Glasses reconnected → Restore the current valid operating
    state".
  - §4.3: the protocol SHALL "support connection recovery".
  - §4.4: the rapp SHALL be "recovering gracefully from communication interruptions".
  - §6.3: the system SHALL gracefully handle "glasses disconnection" and "application restarts".
  - §6.4: the system SHALL "avoid requiring manual interaction while driving".
- **Finding**:
  - On RayNeo AI 1.1.2, a Bluetooth drop ends the rapp. The phone returns to DevTool, and no
    restore prompt appears.
  - Nothing documented starts a rapp again by itself (SDK 1.0.0, RayNeo AI app). The HarmonyOS
    launch settings didn't help (`20261217-0128-P3-link`).
  - The driver has to reopen the HUD on the phone. Restoring is possible, but only by hand.
- **Technical justification**:
  - This is a platform limit, not a design choice. The SDK's own description of `always` scenes
    expects confirmation on the phone, and the Host doesn't even show that prompt.
  - The constitution's rules (§4.5: official SDK, no reverse-engineered protocols, no root or
    modified firmware) leave no way around it.
- **Alternatives considered**:
  - Undocumented intents to relaunch the rapp: ruled out (research R7, §4.5).
  - Keeping the glasses always connected: the phone stays in the car, so drops should be rare,
    but they can't be ruled out.
  - Asking RayNeo for automatic restore or a glasses-side Launcher: open, outside the project's
    control.
- **Impact**:
  - Functionality: after a drop the HUD stays off until reopened.
  - Reliability: lower until RayNeo adds a restore path.
  - Safety: reopening means touching the phone. That must not be done while driving (§6.4), so
    the driver has to wait until stopped.
  - Maintainability: none.
- **Status**: **resolved by amendment.** The project owner approved the amendment below on
  2026-12-17, and the constitution is now **version 1.1.0** (Last Amended 2026-12-17, recorded in
  its Amendment History). §4.3 and §6.4 are unchanged: the link still reconnects by itself
  whenever the rapp is running, and the driver reopens the HUD only when stopped.
- **Amendment** (MINOR, approved 2026-12-17):
  - Change the §5.3 row to "Glasses reconnected → Restore the current valid operating state
    automatically where the platform allows. Otherwise, alert the driver on the phone that the
    HUD needs reopening, to be done only when the vehicle is stopped."
  - Add the same exception to §4.4 and §6.3. Applied as written.

## Reusable parts for Phase 1

_Probe parts worth reusing (spec FR-015). They are listed here, not built out. Phase 0 code is a
throwaway probe: each part needs review, tests and the constitution's module boundaries (§4.2)
before reuse._

| Probe part | What it does now | Phase 1+ use (constitution module) | Changes needed |
|---|---|---|---|
| `android-probe/.../location/LocationProbe.kt` | LocationManager GPS fixes; speed logged as null when missing, never 0 | Location Service (§3.3, §3.4) | Gate speed on the satellite count or accuracy: HarmonyOS reports assisted "GPS" fixes with speed 0 and `hasSpeed` set (C07). Add the 3 s freshness expiry (§6.1). |
| `android-probe/.../notify/NavCaptureService.kt` | NotificationListenerService filtered to Google Maps; captures extras and hashes the large icon | Navigation Parser input (§3.2, §4.6) | Parse title / text / sub-text into fields. Match icons against the table. Keep personal data (email, destination) out of logs (C05). Put it behind a provider adapter (§4.6). |
| Maneuver icon table (11 hashes, `probe-data/icons/` and the C06 table) and the field mapping in C06 | Evidence | Navigation Parser data | Add the maneuvers not seen yet. Check against each Maps update. Handle localized formats (`米`/`公里`, `分钟`, `预计…到达`, `号出口`). |
| `android-probe/.../link/LinkServer.kt`, `LinkHub.kt` | WebSocket server on `127.0.0.1:8765`, hello/ack handling | Communication Service (§4.3) | Replace the probe messages (`update`/`ack`) with the normalized HUD state. Send only on change (§6.2). Add staleness markers (§4.3). |
| `android-probe/.../link/UpdateSender.kt` | Timestamped updates at 1 or 2 Hz | Communication Service pacing | Drive it from the state machine and events instead of a fixed timer. |
| `android-probe/.../ProbeService.kt` | Foreground service (location type) owning one run; survived 15 min locked (C08) | Background service skeleton (§5.4) | Remove the test-run logic. Keep the foreground-service and permission setup. |
| `src/probe/linkClient.ts` | rapp ws client with reconnect, outage timing and acks | rapp communication layer (§4.4) | Keep reconnect and freshness. Drop the probe logging. |
| `src/probe/HudProbeScene.ts` | Static/updating HUD text on the 540×220 viewport | Starting point for the HUD layouts (§1.x) | Real layouts per mode. Show "unavailable" distinctly (§3.4, §6.4). |
| `android-probe/.../mock/MockRoute.kt` | Simulated drives with mock location (GPS test provider) | Test tool only, not shipped | Keep for simulated-drive tests (§6.4). |
| `tools/probe-run.mjs`, `android-probe/.../AdbControlActivity.kt` | Unattended adb test runner: start/stop, Home/lock/wake, Bluetooth drops, simulated drives | Hardware test harness | Adapt the commands to the real app. |
| `tools/analyze-probe.mjs` (incl. `redact()`) | Log analysis, delivery/latency/notification tables, address redaction | Test analysis and privacy filter | Keep `redact()` for any logs that leave the phone (FR-018). |

Not worth reusing: `HttpLinkServer.kt` (SSE and polling are blocked by the SDK network policy,
C03), `BatteryRecorder.kt` (C11 deferred), `locationCompare.ts` (one-off comparison) and the
probe UI (`ProbeActivity.kt`).
