# Phase 3 Spike — Park-only Location (RayNeo SDK `location.phone`)

**Date**: 2026-12-18 · **Status**: Indoor part done; outdoor movement check (F1) still open.
**Question** (specs/roadmap.md → Phase 3; constitution 3.0.0 §4.1, §7.2): can a Park rapp, with no
HUD Companion, show speed from the RayNeo SDK's phone location?

## Setup

| Item | Value |
|---|---|
| Phone / glasses / Host | HUAWEI ALT-AL10 (HarmonyOS 4.2), RayNeo iO, RayNeo AI 1.1.2 |
| SDK | `@rayneo/rapp-pack` 1.0.0 |
| Spike | `src/SpikeScene.ts`: `location.phone.watchPosition({accuracy: 'precise', intervalMs: 1000})`; shows speed, fix count, fixes with speed, gap, accuracy, fix age and the last error on the glasses. Never logs or shows coordinates |
| How it ran | Copied temporarily into the HUD project (the standalone project's pairing failed, see Notes) and pushed as the dev HUD; numbers read from the glasses with `rapp ui summarize --target glasses`, because this Host does not forward the rapp's console output |
| Conditions | Indoors, phone still on a desk, dev link over adb on Wi-Fi |

## Results

| Check | Observation | Verdict |
|---|---|---|
| Location reaches a Park rapp | Fixes from the first second, no permission prompt, no error; 1 fix per second (gap 1.0 s), fix age 0.0 s; accuracy mostly 30 m, later 5 m | ✅ works |
| **F1 speed present** | **0 of 574 fixes carried `speedMetersPerSecond`**, including fixes at 5 m accuracy. Android GPS fixes normally report speed 0 when still, not "no speed". During a simulated drive (companion mock GPS, 40 km/h) still 0 with speed: the Host's location ignores mock GPS (one 4 m fix, otherwise 30 m) | ⏳ **open, leaning no-go**: needs a real outdoor run while moving |
| F2 phone locked | 116 → 574 fixes between ~20:35 and 20:42:26 (458 in ~446 s) across a 3-minute screen lock; no stall | ✅ go |
| F3 location switched off | Location off 20:43:05–20:43:37 (system log): the rapp got `LOCATION_UNAVAILABLE`; fixes resumed by themselves when location came back, no restart needed | ✅ go (the app must clear the error on the next fix; the spike did not) |
| F4 notification access | No notification API in the SDK reference (checked earlier) | ✅ confirmed: Google Maps navigation needs HUD Companion |
| Start-up | With a clean stop → push → restart the spike starts and draws normally; the one `HOST_ERROR` came from a deploy pushed over a running app (known Host rule) | ✅ |

## What remains

**F1 outdoors, while moving.** Open the dev HUD (the spike) for 2–3 minutes during a walk at a brisk
pace or as a passenger, with a clear view of the sky:

- the middle line `fixes N  speed N …`: does the **speed** counter rise?
- the top line: does it show a speed that matches the car?

**If the speed counter stays 0 while moving**: the Host does not pass speed to rapps. Then Park-only
cannot show speed (the constitution forbids speed worked out from positions, §3.4), and release 1
follows the owner's fallback: the Park rapp needs HUD Companion for speed, and says so clearly.
Worth asking RayNeo support whether a later Host passes `speedMetersPerSecond`.

**If speed appears**: measure its lag and steadiness against the companion on the same drive (the
spike needs a log channel for that, for example sending its lines to the companion over the local
link), then build Phase 3.

## Notes

- The standalone spike project (`dev.googlemaphud.spike.location`) failed DevTool's project check
  with `MODULE_NOT_FOUND`, even after importing its package. The HUD project then failed the same
  way until the phone was restarted and the dev link moved to adb over Wi-Fi, so the standalone
  failure may have been the same connection problem; it was not retried.
- This computer had moved to a Windows "Public" Wi-Fi with no firewall rule for the dev server, and
  the USB cable dropped often. Working setup: `adb tcpip 5555` + `adb connect`, `adb reverse
  tcp:17890 tcp:17890`, dev server with `--usb --serial <phone-ip>:5555`.
- `rapp build` adds inferred permissions to `manifest.json` (it added `location` while the spike was
  in the HUD project); reverted.
