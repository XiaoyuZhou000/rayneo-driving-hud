# Research: Phase 0 — Technical Feasibility

**Date**: 2026-12-16 | **Plan**: [plan.md](plan.md)

Sources: the official SDK docs and type declarations bundled with the installed package
(`node_modules/@rayneo/rapp-pack` 1.0.0: `docs/en-us/**`, `api/index.d.ts`,
`packer/agent/skill/**`), the project's `manifest.json` and `README.md`, and the constitution.
Where the docs leave a question open, the decision is **what the probe tests**, not an assumed
answer (constitution §7.1).

---

## R1. Where does the rapp's code run, and which address can it reach?

**Decision**: The glasses probe logs `appContext.leaderType` (`phone` / `glasses`) on start and
tries the link addresses in this order: `127.0.0.1` (same device as the phone probe), then the
phone's current LAN or hotspot IPv4 address. Both are listed in `manifest.json` `networkHosts`.

**Rationale**: The SDK describes a Host that runs the app and "binds a render Port for each
supported target". The README says glasses are paired through the RayNeo AI phone app. That
suggests the code runs on the phone and only rendering is sent to the glasses, in which case
`127.0.0.1` reaches the Android probe directly. The docs never say so explicitly, and
`leaderType` can be `glasses`, so this is measured rather than assumed.

**Alternatives considered**: Hard-coding the LAN address was rejected: `networkHosts` takes
exact IPs only (no wildcards or ports), so a changing DHCP address would break the link. It
stays the fallback and is recorded as a risk.

**Risk recorded for the report**: If code runs on the glasses, the link needs a stable phone IP
(hotspot or static), and `networkHosts` must be rebuilt for each address.

## R2. Which local transports can the rapp use?

**Decision**: The Android probe hosts every server. The rapp connects as a client. Transports
measured, in order of priority:

1. **WebSocket** (`WebSocket` / `WebSocketClient`): primary candidate. Two-way, so the
   acknowledgment travels on the same connection.
2. **HTTP Server-Sent Events** (`http.openSse`): second candidate. Server push over plain HTTP;
   acknowledgments are sent as small HTTP POSTs.
3. **HTTP polling** (`fetch` every 250 ms): baseline, to show what the simplest option costs.
4. **Raw TCP** (`TcpSocket`): optional. Tested only if both WebSocket and SSE fail.

Plain `ws://` and `http://` are tried first. If the Host rejects cleartext, the fallback is
`wss://` with a self-signed certificate, authorized through the SDK's documented
`webSocketTrust.authorize` and fingerprint pairing.

**Rationale**: The SDK network module lists only clients (HTTP, SSE, stream, fetch, WebSocket,
TCP, TLS, DNS) and no listening socket, so the companion app must be the server. The constitution
(§4.3) names HTTP and WebSocket as preferred candidates and leaves the final choice to the
evidence. Each message is a few hundred bytes, far below the 1 MiB WebSocket limit and the
128 KiB TCP chunk limit.

**Alternatives considered**: Bluetooth or proprietary glasses channels were rejected as
reverse-engineered (§4.5). Cloud relays were rejected (§4.5, FR-017).

**Open question for the probe**: whether the Host allows cleartext to private addresses. It
isn't documented; a `NETWORK_ERROR` or `TLS_ERROR` on `ws://127.0.0.1` answers it.

## R3. Can the glasses display stay on without interaction?

**Decision**: Treat this as unknown and test it empirically (spec Story 1). The probe:

- declares `scenes.glasses: "always"` in the manifest;
- subscribes to `appContext.onSceneVisibilityChanged` and logs every change with a timestamp;
- updates a small on-screen clock once a minute so a frozen frame can be told from a live one;
- runs once with the phone idle, once with Google Maps in the foreground (no route), and once
  during active navigation.

**Rationale**: The SDK has no keep-screen-on, wake-lock or display-timeout API. Its glasses UI
guide defines a **Persistent** display state ("user-started navigation …; not overridden by
ordinary notifications; offers a hide/exit item"), but says these are *interaction design states,
not SDK APIs*, and that "whole-device screen-off … is managed by the Host". So the timeout
belongs to the Host and firmware, and only a device test can show it. The visibility events give
the exact time it ends, but no cause ("no reason is provided"), so the tester notes the cause
by hand.

**Alternatives considered**: Repeated redraws or fake input to keep the display awake were
rejected. They would be a workaround outside the documented contract, and the spec's gate
(FR-013b) wants tested, documented workarounds, not hacks. If the display times out, the report
lists Host settings (developer or display options) as the first workaround to try, within the
2-day timebox (FR-013d).

## R4. How is the phone-to-glasses delay measured?

**Decision**: Each update carries `seq` and the phone's monotonic `sentAtMs`. The rapp updates
its on-screen state, checks `appContext.isSceneVisible('glasses')`, and sends back an
acknowledgment with `seq`, `visible`, and its own receive and apply times. The phone records the
ack time, and the delay is (ack time − sent time) / 2, as clarified in the spec.

**Rationale**: The phone and glasses clocks aren't synchronized, so half the round trip avoids
comparing them. The owner chose this over video measurement.

**Known limitation (must be stated in the report)**: The SDK guide warns that "a transport ACK
does not mean the screen has displayed" and that the Host's callback rate is not the glasses
frame rate. If R1 shows the code runs on the phone, the acknowledgment fires when the scene
state changes on the phone. That is **before** the Host sends the frame to the glasses, so the
measured delay leaves out the phone-to-glasses render hop. The report must say so next to
SC-004. It should also note that a one-off slow-motion video check would close the gap if the
owner wants one later. This doesn't change the chosen method; it limits what the number proves.

## R5. Speed source for the location checks

**Decision**: The Android probe uses `LocationManager` with the GPS provider, requesting updates
every 500 ms and 1000 ms, inside a foreground service of type `location`. It logs `hasSpeed()`,
speed, bearing, altitude, accuracy and fix age. Missing speed is logged as `null`, not 0
(§3.4).

**Rationale**: Constitution §3.3 asks for native APIs and names LocationManager. microG supplies
the network location, but GPS doesn't depend on Play Services.

**Comparison only**: The rapp SDK has its own `location.phone.watchPosition` (with
`speedMetersPerSecond`), but the docs say it "runs in the foreground only and stops when the
application stops / goes to the background". It therefore can't be the primary speed source with
Google Maps in the foreground. The probe records it once, as a side-by-side reference, and the
report notes this point under §3.1.

## R6. What can be read from Google Maps navigation notifications?

**Decision**: A `NotificationListenerService` keeps only notifications from
`com.google.android.apps.maps`. For each post, update and removal it logs: time, notification
id/tag, channel id, category, the ongoing flag, every string-like `extras` key (title, text,
subText, bigText, infoText, summaryText, and any others found), the template name, action titles,
and a hash and size for the small and large icon (the large icon bitmap saved as PNG in
`probe-data/`). Removal events record how navigation ended (spec Story 3, scenario 4).

**Rationale**: The constitution's data map (§3.2) names notifications as the source. Google Maps'
layout is not documented and may change between versions (spec Edge Cases), so the probe
captures everything raw and the analysis decides which fields are usable. The maneuver arrow is
expected to be only an image, so saved icons with hashes let the report count distinct maneuver
images (Story 3, scenario 3).

**Privacy**: Raw logs and icons stay in the git-ignored `probe-data/`. The report shows field
names, counts and redacted examples only (FR-018).

## R7. Can the glasses app start automatically?

**Decision**: Record it as "no documented mechanism" unless the device test finds one. The
probe checks only official routes: (a) whether the RayNeo AI app offers an auto-start or
"open with" setting for a rapp, and (b) whether the Host's public app-launch UI accepts an
Android intent or link that is documented for third parties.

**Rationale**: The SDK has no launch-from-outside API. `externalLinks` returns deep-link
callbacks to an app that is **already running**, `AppFunctions` are called by the RayNeo Agent,
and `jobs` "do not survive application exit and do not provide OS background wakeups".
Inspecting undocumented private intents would conflict with §4.5, so it's out of scope.

**Expected verdict**: Medium–High criticality; likely Conditional Go (the user opens the app
once per drive) or No-Go. Under FR-013c this doesn't block Phase 1 by itself.

## R8. Background, screen-off and battery on HarmonyOS 4.2

**Decision**:

- **Background location / screen-off**: Run the foreground service (`location` and `dataSync`
  types) for 15 minutes in the background and 15 minutes with the screen off. Log fix rate,
  link messages and notification captures. Repeat once with the HarmonyOS battery settings
  changed (App launch → manage manually; allow background activity), and record the settings
  used.
- **Battery**: Measure during the same 60-minute persistent-display run with 2 Hz updates
  (this resolves the 30 vs 60 minute mismatch noted after clarification). Phone: the
  `BatteryManager` level and charge counter at the start and end. Glasses: the battery level
  shown in the RayNeo AI app at the start and end. Report %/hour for each device. There is no
  pass/fail bar in Phase 0.

**Rationale**: The constitution (§5.4) highlights HarmonyOS battery management. Measuring
battery during the persistence run saves a separate hour and reflects realistic load.

## R9. Toolchain

**Decision**: Use the Android SDK already installed (`%LOCALAPPDATA%\Android\Sdk`, `adb`
present) and Java (present). The Gradle wrapper is generated in `android-probe/`, since Gradle
isn't installed globally and the wrapper downloads it once. The rapp uses the existing
`npm run check/build/dev` scripts, and the analysis script runs on the installed Node.js.
HarmonyOS 4.2 installs APKs through `adb`, with USB debugging enabled in developer options.

**Alternatives considered**: Android Studio was not required. It can open `android-probe/` if
the owner prefers.

---

## Summary of unknowns → probe items

| # | Unknown | Answered by |
|---|---|---|
| R1 | Where the rapp runs; reachable address | `leaderType` log + connection attempts |
| R2 | Allowed transports; cleartext to local IPs | Transport runs (WebSocket, SSE, polling) |
| R3 | Display timeout, behavior with Maps in front | 60-minute visibility logs × 3 conditions |
| R4 | Delay limits | Echo method + limitation note |
| R6 | Navigation fields available | Notification capture across ≥ 3 sessions (≥ 1 driving as passenger) |
| R7 | Auto-start | Host settings check |
| R8 | Background, screen-off, battery | 15-minute runs + 60-minute battery run |

No item from the Technical Context remains unresolved for planning purposes.
