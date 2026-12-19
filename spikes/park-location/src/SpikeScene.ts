import { Column, Text, UIScene, appContext, location, performance, state, timers, type UI } from 'rapp'

/**
 * Phase 3 feasibility spike (specs/roadmap.md → Phase 3; constitution 3.0.0 §4.1, §7.2).
 *
 * Question: can a Park-only rapp show speed from the RayNeo SDK's phone location?
 *  F1 speed present, rate, accuracy, lag (compared with the companion's log of the same fixes)
 *  F2 fixes keep arriving with the phone screen off / Host in the background
 *  F3 errors when permission is refused, location is off, or there are no satellites
 *
 * Privacy (spec FR-021 style): latitude and longitude are NEVER logged or shown. Logs carry only
 * speed, heading, accuracy, timing and null flags. Lines start with "SPIKE " for `rapp logs`.
 */

const GREEN = 0x44ff66
const INTERVAL_MS = 1000
const SUMMARY_MS = 10_000

type Fix = {
  latitude: number | null
  longitude: number | null
  accuracyMeters: number | null
  speedMetersPerSecond: number | null
  headingDegrees: number | null
  timestampMs: number | null
}

function log(event: string, data: Record<string, unknown> = {}): void {
  console.log('SPIKE ' + JSON.stringify({ e: event, wall: Date.now(), mono: Math.round(performance.now()), ...data }))
}

export class SpikeScene extends UIScene {
  private readonly line1 = state('starting…')
  private readonly line2 = state('')
  private readonly line3 = state('')

  private fixes = 0
  private withSpeed = 0
  private withHeading = 0
  private lastFixMono: number | null = null
  private maxGapMs = 0
  private lastError = ''
  private windowFixes = 0
  private windowWithSpeed = 0

  protected override onCreate(): void {
    super.onCreate()
    this.line1.set('spike ready')
    this.line3.set('step 1: screen')
    log('start')
    timers.setInterval(() => this.summary(), SUMMARY_MS)
    // Every SDK call the HUD has never used is tried separately, after the first frame, so a
    // feature this Host lacks shows up as a step error on the glasses instead of a blank screen.
    timers.setTimeout(() => this.step('visibility', () => {
      log('visibility0', { glasses: appContext.isSceneVisible('glasses'), phone: appContext.isSceneVisible('phone') })
      appContext.onSceneVisibilityChanged(({ target, visible }) => log('visibility', { target, visible }))
    }), 1500)
    timers.setTimeout(() => { this.line3.set('step 3: location'); void this.run() }, 3000)
  }

  private step(name: string, fn: () => void): void {
    this.line3.set(`step: ${name}`)
    try { fn(); log('step-ok', { name }) } catch (err) { this.fail(name, err) }
  }

  protected override buildContent(): UI {
    return Column({ justify: 'center' }, [
      Text({ str: this.line1, align: 'center' }).style({ width: 508, height: 80, fontSize: 64, textColor: GREEN }),
      Text({ str: this.line2, align: 'center' }).style({ width: 508, height: 30, fontSize: 22, textColor: GREEN }),
      Text({ str: this.line3, align: 'center' }).style({ width: 508, height: 30, fontSize: 20, textColor: GREEN }),
    ]).style({ width: 540, height: 220, padding: { left: 16, right: 16, top: 10, bottom: 10 }, background: 0x000000 })
  }

  private async run(): Promise<void> {
    let phone: typeof location.phone
    try { phone = location.phone } catch (err) { this.fail('location.phone', err); return }
    try {
      const c = await phone.capabilities()
      log('capabilities', {
        available: c.available, streaming: c.streaming, target: c.target,
        coordinateSystem: c.coordinateSystem, accuracy: c.accuracy,
      })
      if (!c.available) { this.line1.set('no location'); return }
    } catch (err) {
      this.fail('capabilities', err)
      return
    }
    try {
      const watcher = await phone.watchPosition({ accuracy: 'precise', intervalMs: INTERVAL_MS })
      log('watching', { intervalMs: INTERVAL_MS })
      watcher.onUpdate(fix => this.onFix(fix as Fix))
      watcher.onError(err => this.fail('watch', err))
      this.container.registerSceneCleanup(() => { void watcher.stop(); log('stopped') })
    } catch (err) {
      this.fail('watchPosition', err)
    }
  }

  private onFix(f: Fix): void {
    const now = performance.now()
    const gap = this.lastFixMono === null ? 0 : now - this.lastFixMono
    this.lastFixMono = now
    if (gap > this.maxGapMs) this.maxGapMs = gap
    this.fixes++
    this.windowFixes++
    const hasSpeed = f.speedMetersPerSecond !== null && f.speedMetersPerSecond !== undefined
    if (hasSpeed) { this.withSpeed++; this.windowWithSpeed++ }
    if (f.headingDegrees !== null && f.headingDegrees !== undefined) this.withHeading++
    const ageMs = f.timestampMs ? Date.now() - f.timestampMs : null
    log('fix', {
      n: this.fixes,
      speed: hasSpeed ? Math.round(f.speedMetersPerSecond! * 1000) / 1000 : null,
      heading: f.headingDegrees === null || f.headingDegrees === undefined ? null : Math.round(f.headingDegrees),
      acc: f.accuracyMeters === null || f.accuracyMeters === undefined ? null : Math.round(f.accuracyMeters * 10) / 10,
      ts: f.timestampMs,
      ageMs,
      gapMs: Math.round(gap),
      hasPosition: f.latitude !== null && f.longitude !== null,
    })
    this.line1.set(hasSpeed ? `${Math.round(f.speedMetersPerSecond! * 2.236936)} mph` : '-- mph')
    this.line2.set(`fixes ${this.fixes}  speed ${this.withSpeed}  gap ${(gap / 1000).toFixed(1)}s`)
    this.line3.set(`acc ${f.accuracyMeters === null ? '--' : Math.round(f.accuracyMeters)} m  age ${ageMs === null ? '--' : (ageMs / 1000).toFixed(1)}s  ${this.lastError}`)
  }

  private summary(): void {
    const since = this.lastFixMono === null ? null : Math.round(performance.now() - this.lastFixMono)
    log('summary', {
      fixes: this.fixes, withSpeed: this.withSpeed, withHeading: this.withHeading,
      window: this.windowFixes, windowWithSpeed: this.windowWithSpeed,
      maxGapMs: Math.round(this.maxGapMs), sinceLastFixMs: since, lastError: this.lastError,
    })
    this.windowFixes = 0
    this.windowWithSpeed = 0
    if (since !== null && since > 5000) this.line2.set(`no fix for ${(since / 1000).toFixed(0)} s (fixes ${this.fixes})`)
  }

  private fail(where: string, err: unknown): void {
    const code = (err as { code?: string })?.code ?? String(err).slice(0, 60)
    this.lastError = code
    log('error', { where, code })
    this.line3.set(`error ${code}`)
  }
}
