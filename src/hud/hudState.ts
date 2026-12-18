/**
 * Pure HUD state for the speed display (contracts/hud-link.md → HUD-side rules).
 *
 * No SDK imports, so `node --test` can run it (research R10). The scene feeds it link events and
 * messages with the rapp's own monotonic time, and renders what `display()` returns.
 *
 * Rules:
 * - `speed.value: null` is unavailable and shows `--`, never `0` (constitution §3.4).
 * - No `state` for more than 3000 ms shows `--` (spec FR-012).
 * - No connection within 5000 ms of opening, or 5000 ms after losing it, shows
 *   "Open the phone app" (spec Edge Cases).
 * - `seq` restarts with every connection; within one, older or repeated `seq` is ignored.
 */

export const STALE_AFTER_MS = 3000
export const UNREACHABLE_AFTER_MS = 5000
export const LOW_BATTERY_PCT = 20

export const MSG_UNREACHABLE = 'Open the phone app'
export const MSG_ENDED = 'Session ended — start on the phone'

export type View = 'connecting' | 'running' | 'ended' | 'unreachable'
export type Unit = 'mph' | 'kmh'

export interface HudState {
  connected: boolean
  sessionId: string | null
  /** When the HUD opened or last lost the link; null while connected. */
  downSinceMs: number | null
  lastSeq: number
  lastStateAtMs: number | null
  ended: boolean
  value: number | null
  unit: Unit
  simulated: boolean
  testMode: boolean
  phonePct: number | null
  glassesPct: number | null
}

export interface Display {
  view: View
  speedText: string
  unitText: string
  phoneBattery: string | null
  phoneLow: boolean
  glassesBattery: string | null
  glassesLow: boolean
  sim: boolean
  test: boolean
  message: string | null
}

export interface ApplyResult {
  /** Set when a `state` was applied and must be acknowledged. */
  ackSeq?: number
}

export function createHudState(nowMs: number): HudState {
  return {
    connected: false,
    sessionId: null,
    downSinceMs: nowMs,
    lastSeq: 0,
    lastStateAtMs: null,
    ended: false,
    value: null,
    unit: 'mph',
    simulated: false,
    testMode: false,
    phonePct: null,
    glassesPct: null,
  }
}

export function onConnected(s: HudState, _nowMs: number): void {
  s.connected = true
  s.downSinceMs = null
  s.lastSeq = 0
}

export function onDisconnected(s: HudState, nowMs: number): void {
  if (!s.connected) return
  s.connected = false
  s.downSinceMs = nowMs
  // The last speed must not stay on screen once the phone is gone.
  s.lastStateAtMs = null
}

export function applyMessage(s: HudState, message: unknown, nowMs: number): ApplyResult {
  if (!message || typeof message !== 'object') return {}
  const m = message as Record<string, unknown>
  if (m.t === 'session') {
    if (m.state === 'ended') {
      s.ended = true
      s.lastStateAtMs = null
    }
    return {}
  }
  if (m.t !== 'state' || typeof m.seq !== 'number') return {}
  const speed = m.speed as Record<string, unknown> | undefined
  if (!speed || typeof speed !== 'object') return {}
  // A new session may restart seq on the same connection; accept it rather than freeze.
  const sessionId = typeof m.sessionId === 'string' ? m.sessionId : null
  if (sessionId !== null && sessionId !== s.sessionId) {
    s.sessionId = sessionId
    s.lastSeq = 0
  }
  if (m.seq <= s.lastSeq) return {}

  s.lastSeq = m.seq
  s.lastStateAtMs = nowMs
  s.ended = false
  s.value = typeof speed.value === 'number' && Number.isFinite(speed.value) ? Math.round(speed.value) : null
  s.unit = speed.unit === 'kmh' ? 'kmh' : 'mph'
  s.simulated = m.simulated === true
  s.testMode = m.testMode === true
  const battery = (m.battery ?? {}) as Record<string, unknown>
  s.phonePct = pct(battery.phonePct)
  s.glassesPct = pct(battery.glassesPct)
  return { ackSeq: m.seq }
}

export function display(s: HudState, nowMs: number): Display {
  const base: Display = {
    view: 'running',
    speedText: '--',
    unitText: s.unit === 'kmh' ? 'km/h' : 'mph',
    phoneBattery: null,
    phoneLow: false,
    glassesBattery: null,
    glassesLow: false,
    sim: false,
    test: false,
    message: null,
  }
  if (!s.connected) {
    const downFor = s.downSinceMs === null ? 0 : nowMs - s.downSinceMs
    if (downFor >= UNREACHABLE_AFTER_MS) return { ...base, view: 'unreachable', message: MSG_UNREACHABLE }
    return { ...base, view: s.lastSeq === 0 && !s.ended ? 'connecting' : 'running' }
  }
  if (s.ended) return { ...base, view: 'ended', message: MSG_ENDED }

  const fresh = s.lastStateAtMs !== null && nowMs - s.lastStateAtMs <= STALE_AFTER_MS
  return {
    ...base,
    speedText: fresh && s.value !== null ? String(s.value) : '--',
    phoneBattery: fresh && s.phonePct !== null ? `${s.phonePct}%` : null,
    phoneLow: fresh && s.phonePct !== null && s.phonePct < LOW_BATTERY_PCT,
    glassesBattery: fresh && s.glassesPct !== null ? `${s.glassesPct}%` : null,
    glassesLow: fresh && s.glassesPct !== null && s.glassesPct < LOW_BATTERY_PCT,
    sim: fresh && s.simulated,
    test: s.testMode,
  }
}

function pct(v: unknown): number | null {
  return typeof v === 'number' && Number.isFinite(v) && v >= 0 && v <= 100 ? Math.round(v) : null
}
