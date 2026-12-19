# Roadmap after Phase 2 — Release Plan

**Status**: Draft for owner review (2026-12-18). Source: the owner's release plan of 2026-12-18,
with the owner's answers of the same day (licence, distribution, navigation hint, Mapbox question).
**Constitution**: amendment 3.0.0 approved by the owner on 2026-12-18 and applied; §7.2 now holds
these phases.

## Goal

Ship a first release that works and says exactly what it does:

- **Park rapp** (from RayNeo Park), useful on its own: speed and basic stats.
- **HUD Companion** (optional Android app): adds the native GPS pipeline with enhanced speed
  processing, phone battery, and Google Maps navigation.
- **Open-source code** on GitHub, free of keys, credentials, personal location data and test logs.

Then keep improving it from road tests and user feedback.

## Where the project stands (end of Phase 2)

| Area | Bench | Road |
|---|---|---|
| Speed on opening the HUD, Basic view, Standby after 120 s | ✅ V1, V5 | ⏳ |
| Google Maps navigation guide, arrival, early stop | ✅ V2, V4 (simulated drives) | ⏳ |
| Navigation with the phone locked / another app in front | ✅ V3 (10.3 min locked) | ⏳ |
| 8-point direction | ✅ V9 bench (simulated bearings) | ⏳ SC-005 |
| Privacy of logs, storage, HUD messages, repo | ✅ V7 | — |
| 30-minute session with stops (SC-004) | ⏳ V6 skipped | ⏳ |
| Battery use (Phase 1 V5) | ⏳ deferred | ⏳ |
| Missing turn icons (slight/sharp, U-turn, keep, left exit, other roundabouts) | ⏳ learn on real drives (V8) | ⏳ |

Today the Park rapp does nothing without the companion: all data comes from the companion over the
local link (constitution §4.1).

## What the RayNeo SDK allows a Park-only rapp to do

Checked against `@rayneo/rapp-pack` 1.0.0 `API_REFERENCE.md` (2026-12-18). Re-check with each new
SDK release.

| Need | SDK support | Consequence |
|---|---|---|
| Speed | `location.phone.watchPosition({intervalMs: 250–60000})` returns `speedMetersPerSecond`, `headingDegrees` (direction of travel), `accuracyMeters`, `timestampMs`; fields may be `null` | **Park-only speed is plausible.** Must be measured: is speed actually filled on this phone, how often, how accurate, how far behind the car? |
| Running with the phone locked | "定位仅在前台采集" — location is collected only while the rapp runs in the foreground | **Main risk.** Must test whether a Park rapp shown on the glasses keeps getting fixes with the phone screen off and the Host app in the background on HarmonyOS |
| Direction | `headingDegrees` is the direction of travel | Same 8-point logic as the companion can run in the rapp |
| Google Maps navigation | No notification API anywhere in the SDK | **Park-only cannot read Google Maps navigation.** Navigation needs HUD Companion |
| SDK's own map navigation (`GeoMap`, `MapNavigation`) | `GeoMap` is a phone-only map whose provider the Host injects (not on the glasses). `MapNavigation` binds a navigation session id, but SDK 1.0.0 has no public API to create a session. Mapbox appears only in RayNeo's sample "Maps" app, which draws its glasses mini map from Mapbox tiles with its own Mapbox account | Not usable for navigation today; a Mapbox integration would be our own (see "Mapbox: cost and terms") |
| Phone battery | No battery API | Park-only hides the phone battery; Companion mode shows it |
| Glasses battery | No API (Phase 1 R1) | Hidden in both modes |
| Settings (units) | A phone page via `scenes.phone` + `appContext.runScene(..., { on: 'phone' })` | Park-only gets its own units page on the phone; no HUD controls (Phase 1 decision) |
| Permissions | Declared in the manifest; the Host asks on first use | Park-only must handle a refused location permission with a clear HUD message |

## Mapbox: cost and terms (checked 2026-12-18)

Owner question: is Mapbox free, so that basic functions could move to it; if not, how to cover the
fee? Source: the official pricing page <https://www.mapbox.com/pricing> (updated 2026-12-14).

**What Mapbox could add.** None of the Basic view needs a map service: speed and direction come from
GPS, time from the phone. Mapbox would only matter for *in-app navigation* (destination search,
route, turn-by-turn guidance on the glasses, without Google Maps), speed limits (Directions
`maxspeed` annotation, beta) and map tiles (a glasses mini map).

| Product | Free each month | Then |
|---|---|---|
| Maps SDK for mobile | 25 000 monthly active users | $4.00 per 1 000 users |
| Navigation SDK v3, metered | 100 monthly active users **and** 1 000 trips | $0.30 per user; $0.08 per trip |
| Navigation SDK v3, unlimited trips | 10 monthly active users | contact sales |
| Directions API | 100 000 requests | $2.00 per 1 000 |
| Vector Tiles API | 200 000 requests | $0.25 per 1 000 |

**The blocker.** The same page says: *"A Commercial Application License is also required for
non-production and/or production use of Mapbox services for vehicle usage (including …
applications primarily intended for use within vehicles …)"*, sold only through Mapbox sales. A
driving HUD is primarily a vehicle application, so **Mapbox is not free for this project even
inside the free tiers**, and its price is unknown until sales quote it. Two more frictions:
RayNeo Park forbids service keys in code, and an open-source app cannot hide a Mapbox token
(it would need a proxy server, which §4.5 rules out).

**Recommendation.** Do not migrate anything to Mapbox for release 1. Basic speed needs no map
service, and Google Maps navigation through HUD Companion costs nothing. If in-app navigation or
speed limits become a goal (Phase 5), compare first:

1. **Mapbox with a vehicle licence**: ask sales for a quote; costs then grow with users and trips,
   so it needs a way to pay (sponsorship such as GitHub Sponsors, or a paid tier), and a token
   strategy that meets RayNeo's no-keys rule.
2. **OpenStreetMap on the device**: free data (ODbL, attribution required) with on-device routing
   and speed limits (offline packs of the driver's region). No fee and no server, but a large
   engineering task and big downloads.
3. **Stay with Google Maps via HUD Companion** (today): free, best guidance quality, Android only.

## RayNeo Park publishing rules (checked 2026-12-18)

Source: <https://open.rayneo.com/portal/guide/index.html> (iO series; the console needs a login
and was not read).

- **Release package only**: "dev 包不能上架". Release keys with `rapp signing init --type
  app-release`, build with `rapp build --mode release`. The public key
  (`developer-public.spki.der`, in the repo root) is bound to the app at first upload and
  practically cannot change, so **every later version must be signed with the same private key:
  keep it backed up and out of the repository and CI logs.**
- **Accounts**: developer registration, then "App 帐号认证" linking the platform account to a
  RayNeo AI App account before submitting.
- **Developer entity**: the guide asks for a legal entity, credentials, filing information,
  technical and emergency contacts, a privacy-policy URL and a user-agreement URL. *Open question:
  whether an individual developer can publish; ask RayNeo.*
- **Listing**: name, one-line intro, a description with "features and prerequisites (phone,
  network, account, glasses)", one of 8 fixed categories (`urban_mobility` fits), increasing
  `versionCode`, no claims such as "官方/第一/最佳", developer story without URLs.
- **Art**: 256×256 PNG icon; exactly 3 detail images (338×210, composited on RayNeo's glasses frame
  and scene); no prices or download buttons in the art.
- **Privacy**: a `privacy.md` per language (Mainland China template for Chinese, Overseas template
  for English) that matches what the app really does and names a contact; say which data is
  collected, why, where it is stored and for how long; ask for permissions on first use and explain
  why; degrade gracefully when refused.
- **Network**: every host the rapp contacts must be declared in `networkHosts`; contacting an
  undeclared host is a rejection reason.
- **Quality**: "能力诚实" (capability honesty); do not show sensitive information in full on the
  glasses; do not store service keys in code.

**Pointing users to HUD Companion on GitHub.** The guide has no rule about external links,
companion apps or APKs, and it expects listings to state prerequisites, so naming HUD Companion as
an optional requirement fits the model. The SDK offers `externalLinks` to open the system browser,
which is the sanctioned way to send the user to a web page; nothing is downloaded by the rapp
itself. Because the rules are silent, **confirm with RayNeo developer support before submission**
(one question: may the listing, the intro page and the settings page link to the GitHub page of an
optional companion APK?). On the Android side, installing an APK from GitHub is legal; the user
must allow "install unknown apps", and the install guide must say so.

## Constitution amendment 3.0.0 (approved 2026-12-18, applied)

A MAJOR change, now in `.specify/memory/constitution.md` (new §4.7 Configuration Selection and
Disclosure):

- **§4.1 / §4.2 / §4.4**: the companion becomes optional. Two supported configurations:
  *Park-only* (the rapp reads phone location itself and runs the speed and direction logic) and
  *Companion* (today's architecture). Business logic may live in the rapp for Park-only.
- **§5 / MVP criteria**: Park-only has no navigation and no phone battery; the HUD must never imply
  otherwise. Automatic choice: Companion mode when the companion answers, Park-only otherwise.
- **§3**: data-source rules (validity, freshness, no inferred speed) apply to the rapp's location
  source too.
- **§7.2**: replace Phases 3–5 with the phases below (Phase 3 was merged into Phase 2; distance
  left, ETA and exit number from Phase 5 are done).

## Phases

### Phase 2 close-out — Road validation (branch `003-app-state-machine`)

Owner's step 1. **Every driving test with a separate driver; the tester is a passenger.**

| Test | What it proves | Spec item |
|---|---|---|
| Speed vs the car's speedometer | Real speed and lag (Phase 1 accepted 1–2 s) | Phase 1 SC-002 |
| Turns on a real route | Arrow, next distance, distance left, ETA vs Maps; new icons saved for V8 | SC-009, SC-010 |
| Arrival at a real destination | The frozen-notification rule at real speeds (T048) | FR-006a |
| Direction outdoors | 8-point label vs real heading, ≥ 90 % | SC-005 (V9) |
| Daylight readability | Readable in sun, nothing distracting | H3 (road) |
| 30-minute stop | No unwanted mode change | SC-004 (V6) |
| Screen-off use | Long drive with the phone locked | SC-003 (road) |
| Recovery after a connection drop | Alert, manual reopen, same session (H2 limitation) | Phase 1 FR-017/018 |
| Battery (optional here) | % per hour, phone and glasses | Phase 1 V5 |

**Exit**: every row recorded in `specs/003-app-state-machine/report/validation-report.md`; T044
done; pull request merged into `main`.

### Phase 3 — Park-only mode and the split (spec `004-park-standalone`)

Owner's step 2. Starts with a feasibility spike, because its results decide the release scope.

1. **Spike (bench, then outdoors)** on a small test rapp. *Indoor part done 2026-12-18
   (`spikes/park-location/REPORT.md`): location reaches the rapp at 1 fix/s, keeps running with
   the phone locked, reports `LOCATION_UNAVAILABLE` and recovers when location is switched off and
   on; but 0 of 574 fixes carried a speed, even at 5 m accuracy. F1 needs an outdoor run while
   moving; if speed stays absent, Park-only cannot show speed and release 1 needs HUD Companion.*
   - F1: `location.phone.watchPosition` fills `speedMetersPerSecond`? Rate, accuracy, lag against
     the companion side by side (same drive, both logged).
   - F2: fixes keep arriving with the phone screen off and the Host in the background for ≥ 10 min.
   - F3: refused permission, location off, no satellites: which errors arrive, how fast.
   - F4: confirm there is still no notification access from a rapp.
   - **Go / no-go** for Park-only speed, recorded like Phase 0.
2. **If go**: move the speed normaliser, freshness rules and heading logic into shared TypeScript
   (rapp), keeping the companion's Kotlin version for Companion mode; add a phone intro page and a
   settings page (units per item, as FR-010b; the HUD Companion explanation and link); add a mode
   indicator so the user knows which mode is active.
3. **Mode choice**: Companion mode when the companion's link answers, Park-only otherwise; switch
   without restarting the HUD; never mix sources silently.
4. **Validate both modes independently**: startup, permissions, stale data, disconnection,
   switching between modes, screen off.

**If no-go**: Park-only shows a clear "Install HUD Companion" message, and the release is
Companion-only (owner's fallback).

**Exit**: a mode × feature table proven on hardware in both modes.

### Phase 4 — First release (spec `005-release-1`)

Owner's steps 3 and 4.

- **Scope from evidence**: describe only what works in the packaged release. Draft (to be
  confirmed by Phases 2–3):

  | Feature | Park rapp alone | With HUD Companion |
  |---|---|---|
  | Speed, time, direction | ✅ if the spike passes | ✅ (enhanced processing) |
  | Phone battery | — | ✅ |
  | Google Maps navigation guide | — | ✅ |
  | Standby when the HUD closes | ✅ (rapp stops) | ✅ |

- **Park submission**: find RayNeo Park's submission rules (package, signing, review, listing
  text, privacy declaration); build and test the signed release package on a clean install;
  accurate screenshots (from the glasses, no real places in view); privacy information matching
  the V7 audit.
- **HUD Companion distribution (owner: GitHub only)**: signed release APK (no debug tools, test
  mode off by default) on GitHub Releases, built by GitHub Actions:
  - **beta**: a build every day (only when `main` changed), as a pre-release, under its own
    application id (`dev.googlemaphud.companion.beta`) so it can sit next to stable;
  - **stable**: a build every week from a tagged commit, after the unit tests pass;
  - signing keys as encrypted GitHub secrets, never in the repository or logs (the owner decides
    whether to put the release key in CI or sign stable builds by hand);
  - the Park rapp is **not** built in CI for the store: its release key is bound to the listing
    forever, so it is signed by hand;
  - install guide: allow "install unknown apps", location "all the time", the HarmonyOS launch
    settings, notification access.
- **Pointing users to HUD Companion (owner: intro page and settings)**: the Park rapp's phone intro
  page and its settings page explain in two or three sentences that speed works on its own and that
  Google Maps navigation and phone battery need the optional HUD Companion, with a link that opens
  the GitHub page through `externalLinks`. Nothing about it on the glasses while driving. Confirm
  with RayNeo support first (see "RayNeo Park publishing rules").
- **Open-source release (owner: MIT licence)**: add `LICENSE` (MIT); note the third-party
  licences used (RayNeo SDK terms, Apache 2.0 parts, and OpenStreetMap ODbL if it is ever used);
  audit the whole git history (not just the tree) for
  keys, credentials, coordinates and logs; keep `probe-data/` and keystores ignored; README with
  both modes and their requirements; contribution notes.
- **Exit**: Park listing submitted, Companion release published, repository audited and tagged
  `v1.0.0`.

### Phase 5 — After launch (rolling)

Owner's step 5, driven by road tests and feedback, one spec per item:

- Battery use (phone and glasses), in both modes.
- Speed lag (smoothing, fix rate).
- Turn icons learned from real drives (V8 tooling).
- Readability at night and in sun; visual distraction.
- More navigation: road name (optional), other providers (Waze; Amap/Baidu on Chinese phones),
  speed limits only with an offline data source (§4.5).
- Better recovery after link drops if the Host gains an exit/reopen signal.

## Decisions

Made by the owner on 2026-12-18:

- **Licence**: MIT.
- **HUD Companion distribution**: GitHub Releases, with GitHub Actions building a daily beta and a
  weekly stable release.
- **Navigation hint in Park-only**: a brief explanation on the app's intro page and in its settings.
- **Mapbox**: check whether it is free (done: not free for vehicle apps, see above).
- **Constitution amendment 3.0.0**: approved and applied.

Still open:

1. Run the Phase 3 spike before or alongside the road validation. *A spike is a short, throwaway
   experiment that answers one question before anything is built for real: here, a tiny test rapp
   that only reads `location.phone` and logs speed, side by side with the companion, to learn
   whether Park-only speed is good enough and survives a locked phone.* F1 at walking pace, F3 and
   F4 need no driving.
2. Whether to ask Mapbox sales for a vehicle-licence quote now, or leave in-app navigation for
   Phase 5.
3. Questions for RayNeo developer support: individual developer allowed; links to an optional
   companion on GitHub allowed.
4. Release signing in CI: put the Companion's release key in GitHub secrets, or sign stable builds
   by hand.

## Risks

- Park-only location may stop with the phone locked (F2); then Park-only is limited to an unlocked
  phone or dropped.
- A Google Maps update can change its notification layout or icons; the companion falls back to
  the neutral marker and hides unparsed items (never wrong data), but navigation quality drops
  until the table and parser are updated.
- Host limitations remain: no exit signal from the HUD (H2), manual reopen after a link drop, hot
  deploys over a running HUD fail (development only).
- Store review may question the notification listener and background location; the privacy
  record (V7) is the answer.
- RayNeo Park may require a legal entity, which an individual developer may not have.
- Losing the Park release key ends updates to the listing; keep offline backups.
- Mapbox (if ever used) needs a vehicle commercial licence of unknown price.
- Reading another app's notifications is done on the user's own phone with their permission; keep
  it local and never redistribute Maps content, as today.
