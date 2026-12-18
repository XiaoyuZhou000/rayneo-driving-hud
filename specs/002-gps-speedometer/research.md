# Research: Phase 1 — GPS Speedometer

Decisions that resolve the plan's open technical questions. Each one builds on Phase 0 evidence
([feasibility report](../001-phase0-feasibility/report/feasibility-report.md)) or on the installed
SDK documentation (`@rayneo/rapp-pack` 1.0.0, `api/API_REFERENCE.md`, `docs/zh/device/`).

## R1. Glasses battery level

- **Decision**: In Phase 1 the HUD shows only the **phone's** battery percentage. The glasses'
  percentage is hidden: the protocol has a field for it, which stays `null`.
- **Rationale**:
  - The SDK 1.0.0 reference, type definitions and device docs (location, sensors, scanner,
    clipboard) have no battery API for apps. The only battery mentions are in the glasses UI guide.
  - The RayNeo AI app shows the glasses level, but there's no documented way for an app to read
    it. Reading it any other way would break constitution §4.5 (spec FR-015a).
  - The phone level is available from Android's standard battery broadcast, with no permission.
- **Alternatives considered**:
  - Reading the Host's UI or Bluetooth battery service: undocumented or reverse-engineered, so
    ruled out.
  - Asking RayNeo for an API: worth doing, but outside the project. Recorded as a risk.
- **Follow-up**: If a later SDK adds a battery API, fill `battery.glasses` with no protocol change.

## R2. Glasses input for the unit toggle and "End session"

- **Decision**:
  - Normally the HUD shows no controls. A press of **Confirm** on the RayNeo phone touchpad opens
    a small menu with two focusable items: **"mph / km/h"** and **"End session"**.
  - The menu closes after 5 s with no input, or after an item is chosen.
  - The HUD sends the choice to the phone, which owns the setting and the session.
- **Rationale**:
  - The SDK delivers glasses input as focus moves and Confirm presses from the Host's built-in
    touchpad (`scenes.phone: "dpad"`, the default). Focusable elements get `click` events
    (API_REFERENCE §Input: `focusable: true` plus `.onEvent('click')`).
  - Keeping the controls hidden protects the low-clutter rule (constitution §1.4). Touching the
    menu isn't needed during normal driving (§6.4).
- **Revised during implementation**: the SDK draws its focus ring around the focused element
  (API_REFERENCE, "existing focus ring ... still apply"), so a focusable full-screen root would
  outline the whole HUD. The first build therefore uses the small marker from the start: a
  focusable "MENU" text in the bottom-left corner, the only focusable element while the menu is
  closed. Plain Latin text is used instead of a "≡" glyph, because the glasses font (Roboto
  Condensed per the UI guide) is not confirmed to have it.
- **Revised again after check H1 on hardware (2026-12-17)**:
  - Focusable `Text` with `.onEvent('click')` received no Confirm at all. SDK `Button` with
    `.onClick()`, as in the SDK template, does. Focus appears only after the first swipe.
  - The hidden menu is replaced by **two small Buttons** in the bottom row: "Use km/h" / "Use mph"
    (one Confirm switches the unit, FR-009a) and "End" (first Confirm arms it as "Confirm end" for
    3 s, a second Confirm ends the session; in the ended view it reads "Start").
  - Reason: hiding Buttons needed a state-bound `disabled` style, whose builds failed to draw.
    That failure later turned out to be the Host's general refusal of hot updates over a running
    HUD (see quickstart, "Deploying a HUD change"), so a hidden menu may be possible after all.
    The two-button layout is kept because it is simpler and proven.
- **Result of H1**: Confirm reached a Button once (unit switched, build `p1-hud-0.1.0-b5`), but
  single taps were unreliable on build b6 and the double tap is reserved by the RayNeo AI app for
  its assistant.
- **Final decision (owner, 2026-12-17)**: no controls on the HUD for now. The unit is chosen in
  the phone app; sessions end from the phone. The `cmd` messages stay in the protocol for later.
- **Alternatives considered**:
  - A permanent unit button: adds clutter.
  - Toggling with a long-press: the SDK documents no long-press on glasses.
  - Voice: out of scope.

## R3. Telling a deliberate HUD close from a platform close

- **Decision**:
  - **"End session" in the HUD menu** is the sure way to end from the glasses. It sends
    `{"t":"cmd","action":"end"}`.
  - As a best effort, the HUD's root UI also sends `cmd end` with `reason: "dispose"` from
    `.onDispose()`.
  - Any other loss of the link counts as a disconnection: the session keeps running and the phone
    alerts the driver (spec FR-001a, FR-017).
- **Rationale**:
  - `UIScene` has no `onDestroy` or `onHide` lifecycle method. The only teardown hook is
    `.onDispose()` on the returned UI (API_REFERENCE, timer section).
  - Phase 0 showed that a Bluetooth drop ends the rapp with no prompt. Whether `.onDispose()`
    runs then, or when the driver exits through the Host, is unknown.
  - The spec says that when the phone can't tell, the session keeps running.
- **Result of H2 (2026-12-17)**: `.onDispose()` never delivered `cmd end` (✕ close in the
  RayNeo AI app, dev-tool restart, Bluetooth drop). Closing the HUD on purpose therefore gives the
  disconnection alert and the session must be ended from the phone (known limitation).
- **To verify** (hardware check H2): whether `.onDispose()` delivers `cmd end` when the driver
  exits through the Host, and whether it stays silent on a Bluetooth drop.
  - If it fires in both cases, drop the `dispose` path: a Bluetooth drop must not end the session.
  - If it never fires, exiting through the Host gives a false "HUD disconnected" alert. Record
    that as a known limitation.

## R4. Starting a session when the HUD opens

- **Decision**:
  - The companion app runs one foreground service, `HudService`, with two modes:
    - **Waiting**: only the loopback link server runs. Location is off and the notification says
      "Waiting for HUD".
    - **Session**: location and delivery are on.
  - A `hello` from the HUD starts a session if none is running (spec FR-001).
  - `HudService` starts when the driver opens the companion app, and at boot if the driver allows
    it (default on).
- **Rationale**:
  - The rapp SDK has client networking only, so the phone must host the server (Phase 0 R1).
  - HarmonyOS stops ordinary background work, so a foreground service is what kept the Phase 0
    probe alive for 15 minutes with the phone locked (C08).
  - On Android 12 (API 31, this phone), starting location from the background needs either a
    foreground service started while the app was visible, or background location permission.
    Holding `ACCESS_BACKGROUND_LOCATION` ("Allow all the time") covers boot start and HUD-triggered
    start. The Phase 0 probe already held it.
- **Alternatives considered**:
  - Starting the service only from the phone app: then opening the HUD alone couldn't start a
    session, which breaks FR-001 and SC-009.
  - A wake-up intent from the rapp: the SDK has no way to start an Android app.
- **Cost**: the waiting mode is one idle socket. The SC-007 battery measurement includes it (spec
  Assumptions).

## R5. Which location fixes count as valid speed

- **Request**: while a session runs, `LocationManager.requestLocationUpdates(GPS_PROVIDER,
  500 ms, 0 m)` plus a `GnssStatus` callback (spec FR-004, FR-005). The chip usually delivers
  1 Hz; 2 Hz is taken when offered. Updates stop in waiting mode.
- **Decision**: a fix counts as **valid speed** only if all of these hold:
  1. It comes from `LocationManager.GPS_PROVIDER`.
  2. It reports at least 4 satellites used in the fix. The satellite count comes from the
     `satellites` extra, or else from the latest `GnssStatus` used-in-fix count, no more than
     2 s old.
  3. `hasSpeed()` is true.
  4. Horizontal accuracy is 25 m or better.
  5. If `hasSpeedAccuracy()`, the speed accuracy is 2 m/s or better.
  6. Speed is at most 70 m/s (252 km/h), and differs by no more than 12 m/s per second elapsed
     from the previous fix that passed rules 1–5, if that fix is no more than 2 s older.
     Comparing with the previous candidate rather than the last accepted fix means a genuine jump
     costs at most two readings and can never lock speed out.

  Every other fix is logged as rejected, with the reason. Mock fixes (`isMock` on API 31+,
  `isFromMockProvider` before that) are valid but carry `simulated: true`. That shows the test
  marker on the HUD (spec Edge Cases).
- **Rationale**:
  - Phase 0 (C07) saw HarmonyOS QUICKGPS fixes on the GPS provider with 0 satellites, accuracy
    30 m, speed 0 and `hasSpeed` true. Rules 2 and 4 each reject those.
  - Rules 5 and 6 drop the rare outliers that GNSS chips produce at a cold start or under bridges.
  - The thresholds are starting values. The outdoor runs (quickstart V3) log the accuracy and
    satellite numbers so they can be tuned (spec Assumptions).
- **Alternatives considered**:
  - Deriving speed from position changes: forbidden as "inferred" data (§3.4, spec Edge Cases).
  - Fused location: needs Play Services (§3.3).

## R6. Smoothing, standstill and freshness

- **Decision**:
  - **Freshness**: a fix's age is `elapsedRealtimeNanos() − location.elapsedRealtimeNanos`. With
    no valid fix newer than 3000 ms, the state is **unavailable** (FR-007).
  - **Standstill**: if the newest valid speed is below 0.83 m/s (3 km/h), the shown speed is
    **0** at once. Smoothing doesn't hold it back (FR-008, FR-008a).
  - **Smoothing**: otherwise the shown speed is the mean of the valid speeds with fix times in the
    last 2000 ms. At 1 Hz that's 2 readings, so the added lag is about 0.5 s. The window is
    cleared whenever the state goes unavailable, so readings are never mixed across a gap.
  - **Display**: convert to the chosen unit and round half-up to a whole number.
- **Rationale**: a short mean is the simplest filter that steadies ±1 jitter at 1 Hz and meets the
  "no more than ~1 s delay" limit in FR-008a. A Kalman filter is unnecessary for a single scalar
  at this rate.
- **Alternatives considered**: hysteresis (option C at clarify, not chosen); exponential
  smoothing (harder to bound its delay).

## R7. Link, pacing and disconnection detection

- **Decision**:
  - **Transport**: WebSocket on `ws://127.0.0.1:8765/hud`, the transport proven in Phase 0
    (C03, C04). It is bound to the **loopback address only**, not `0.0.0.0` as the probe was, so
    the speed stream can't be reached from the local network.
  - **Pacing**: the phone sends a `state` message:
    - when the shown state changes (new value, unit, validity or battery), or a newer accepted
      fix is included;
    - at least once per second as a heartbeat;
    - never more than 2 per second (spec FR-010; constitution §6.2 "avoid transmitting unchanged
      data when practical", where the 1 Hz minimum doubles as the freshness heartbeat for FR-012).
  - The HUD acks each state, as in Phase 0.
  - **Disconnection** (phone side): the socket closes, or no ack arrives for 5 s. The alert fires
    once the HUD has stayed disconnected for 5 s, which is inside the spec's 10 s and lets brief
    blips pass silently. It plays one sound with vibration (a high-importance channel with
    `setOnlyAlertOnce`) and is cancelled when the HUD reconnects (FR-017).
  - **Staleness** (HUD side): no `state` for 3000 ms by the HUD's own clock shows "--"
    (FR-012). Reconnect back-off is unchanged from Phase 0: 0.5, 1, 2, then every 2 s.
- **Rationale**: Phase 0 measured p95 ≈ 10 ms on this link, so the 500 ms budget (FR-011) is
  spent almost entirely on the GPS fix arriving and being processed.
- **Latency measurement**: the phone logs the fix-to-send time. The HUD's ack gives the round
  trip, and half of it is the delivery estimate. Their sum is checked against SC-002.

## R8. Logs, summaries and test mode

- **Decision**:
  - **Normal use**: one `SessionSummary` JSON object per session, kept in a single file in app
    storage. The newest 100 are kept (spec FR-024a, Assumptions).
  - **Test mode** (a switch in the app, off by default): adds a JSONL log per session in the
    Phase 0 style, with no coordinates (FR-024b). It records `run-start` conditions, accepted and
    rejected fixes with their reasons, sent states, acks, link changes and battery.
  - Logs are copied off with `adb pull` into the git-ignored `probe-data/phase1/`.
  - A new analyser, `tools/analyze-speed.mjs`, reuses `redact()` from `tools/analyze-probe.mjs`.
- **Rationale**: matches the privacy decisions, and keeps the Phase 0 tooling and habits.

## R9. Reference speed and the Google Maps comparison

- **Decision**:
  - In outdoor validation the passenger films, with a separate camera or phone, the reference GPS
    speed display and the companion phone showing Google Maps' speedometer in driving navigation,
    with a visible clock.
  - Afterwards the passenger writes down the readings at steady-speed moments, about every 10 s,
    in a CSV (`time, referenceKmh, mapsKmh`). `analyze-speed.mjs` joins them to the HUD speed in
    the test log by time.
  - The video stays on the owner's devices (spec FR-022a, FR-024).
- **Rationale**: no test may need the driver to read anything, and reading another app's screen
  automatically is out of scope for Phase 1. Filming and writing the readings down later keeps
  the passenger's eyes free and gives time-aligned samples.
- **Alternatives considered**:
  - Live manual notes: poor time alignment.
  - Screen-reading Maps: a feasibility item for after SC-011, not Phase 1.

## R10. Builds and packaging

- **Decision**:
  - **Rapp**: dev builds keep package `dev.googlemaphud.rayneoio`. Release builds use
    `dev.googlemaphud.rayneoio.release` (Phase 0, FR-019), produced by `tools/build-release.mjs`.
    The script swaps the package and display name, runs `rapp build --mode release`, and always
    restores `manifest.json` and the string files afterwards.
  - **Companion**: a new Gradle project `android/`, application id `dev.googlemaphud.companion`.
    Release builds are signed with a local keystore listed in a git-ignored
    `android/keystore.properties`. With no keystore, the debug build is used.
- **Rationale**: Phase 0 showed the Host refuses a same-name package with a different signature,
  and editing the manifest by hand was error-prone.
- **Testing stack**:
  - Kotlin unit tests (JUnit 4, JVM, no device) for speed validity, smoothing, sessions, battery
    staleness and alert timing, all with an injected clock.
  - Node's built-in test runner (`node --test`) for the rapp's pure HUD-state module. It has no
    SDK imports, and Node ≥ 22.18 runs `.ts` with type stripping.
  - Hardware checks per [quickstart.md](quickstart.md).
