# Google Map HUD for RayNeo iO

TypeScript rapp project built with the official RayNeo iO SDK (`@rayneo/rapp-pack` 1.0.0). It currently runs the **Phase 0 feasibility probe**; the navigation HUD itself has not been implemented yet.

## Phase 0 probes

- `src/probe/`: glasses probe (fixed HUD, live test value, visibility logging, link client).
- `android-probe/`: throwaway Android probe (link servers, notification capture, GPS, battery).
- `tools/analyze-probe.mjs`: turns probe logs into report tables (`--self-check` verifies it).
- `tools/probe-run.mjs`: runs one probe run unattended over adb. It fills in the phone-side
  conditions, starts the run, applies scheduled interruptions, stops it, pulls the log and prints
  the analysis. Options are in the file header. It controls the probe through
  `AdbControlActivity`, which only callers holding `DUMP` (the adb shell) can reach.

How to run the tests: [specs/001-phase0-feasibility/quickstart.md](specs/001-phase0-feasibility/quickstart.md).
Raw logs go to the git-ignored `probe-data/` folder. Never run a test while driving.

## Develop

Requires Node.js 22.18+ or 24.11+ and the RayNeo AI app with developer mode enabled.

```powershell
npm install
npm run check
npm run build
npm run dev
```

`npm run build` writes a development-signed `.rpk` to `build/`. For live preview, pair the RayNeo AI app with an iO device or simulator, then connect it to the dev server shown by `npm run dev`.

The current app ID is `dev.googlemaphud.rayneoio`. Choose an ID owned by your team before publishing.

See the [official RayNeo iO development guide](https://open.rayneo.com/portal/guide/index.html) for device setup and packaging.
