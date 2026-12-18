import { location, performance, timers } from 'rapp'
import { record } from './probeLog'

/**
 * One-off comparison of the SDK's own phone location (research.md R5). Comparison only:
 * the SDK docs say rapp location stops when the app goes to the background, so the Android
 * LocationManager stays the speed source (constitution §3.1, §3.3).
 */
export async function runLocationComparison(watchMs = 60_000): Promise<void> {
  try {
    const capabilities = await location.phone.capabilities()
    record('rappLocation', { stage: 'capabilities', ...capabilities })
    if (!capabilities.available) return

    const fix = await location.phone.getCurrentPosition({ accuracy: 'precise', timeoutMs: 15_000 })
    record('rappLocation', { stage: 'current', ...redact(fix) })

    const watcher = await location.phone.watchPosition({ accuracy: 'precise', intervalMs: 1000 })
    const startedMono = performance.now()
    let count = 0
    let withSpeed = 0
    const offUpdate = watcher.onUpdate(update => {
      count += 1
      if (update.speedMetersPerSecond !== null) withSpeed += 1
    })
    const offError = watcher.onError(error => record('rappLocation', { stage: 'error', code: error.code }))
    await timers.promises.setTimeout(watchMs)
    offUpdate()
    offError()
    await watcher.stop()
    record('rappLocation', {
      stage: 'watch',
      durationMs: performance.now() - startedMono,
      fixes: count,
      fixesWithSpeed: withSpeed,
    })
  } catch (error) {
    const code = error && typeof error === 'object' && 'code' in error ? String((error as { code: unknown }).code) : String(error)
    record('rappLocation', { stage: 'failed', code })
  }
}

/** Drops coordinates so no location leaves the device in the log (spec FR-018). */
function redact(fix: { accuracyMeters: number | null; speedMetersPerSecond: number | null; headingDegrees: number | null; timestampMs: number; coordinateSystem: string }) {
  return {
    accuracyMeters: fix.accuracyMeters,
    speedMetersPerSecond: fix.speedMetersPerSecond,
    headingDegrees: fix.headingDegrees,
    timestampMs: fix.timestampMs,
    coordinateSystem: fix.coordinateSystem,
  }
}
