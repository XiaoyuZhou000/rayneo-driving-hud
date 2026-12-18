/**
 * Pure HUD state (Phase 1 contracts/hud-link.md and Phase 2 contracts/hud-link-v1.1.md → HUD-side
 * rules). No SDK imports, so `node --test` can run it. The scene feeds it link events and messages
 * with the rapp's own monotonic time, and renders what `display()` returns.
 *
 * Rules:
 * - `speed.value: null` is unavailable and shows `--`, never `0` (constitution §3.4).
 * - No `state` for more than 3000 ms blanks speed, heading, time, battery and the guide.
 * - No connection within 5000 ms of opening, or 5000 ms after losing it, shows "Open the phone app".
 * - `seq` restarts with every connection (and with a new session id).
 * - The phone decides the view (`standby` | `basic` | `navigation` | `arrived`); a state without a
 *   view is Phase 1 behaviour, `basic`.
 */

export const STALE_AFTER_MS = 3000
export const UNREACHABLE_AFTER_MS = 5000
export const LOW_BATTERY_PCT = 20

export const MSG_UNREACHABLE = 'Open the phone app'
export const MSG_STANDBY = 'Standby'
export const MSG_ARRIVED = 'Arrived'

export type PhoneView = 'standby' | 'basic' | 'navigation' | 'arrived'
export type View = 'connecting' | 'unreachable' | PhoneView
export type Unit = 'mph' | 'kmh'

/** Maneuver ids the HUD can draw (Phase 2 data-model ManeuverId). */
export const MANEUVERS = [
  'straight', 'turn-left', 'turn-right', 'slight-left', 'slight-right', 'sharp-left', 'sharp-right',
  'uturn-left', 'uturn-right', 'keep-left', 'keep-right', 'merge', 'exit-left', 'exit-right',
  'roundabout-left', 'roundabout-straight', 'roundabout-right', 'roundabout-uturn',
  'destination-ahead', 'arrive-left', 'arrive-right', 'unknown',
] as const
export type Maneuver = (typeof MANEUVERS)[number]

export interface NavDisplay {
  next: string | null
  action: Maneuver | null
  exit: string | null
  left: string | null
  eta: string | null
}

export interface HudState {
  connected: boolean
  sessionId: string | null
  /** When the HUD opened or last lost the link; null while connected. */
  downSinceMs: number | null
  lastSeq: number
  lastStateAtMs: number | null
  phoneView: PhoneView
  value: number | null
  unit: Unit
  simulated: boolean
  testMode: boolean
  phonePct: number | null
  glassesPct: number | null
  time: string | null
  heading: string | null
  nav: NavDisplay | null
}

export interface Display {
  view: View
  speedText: string
  unitText: string
  timeText: string | null
  headingText: string
  phoneBattery: string | null
  phoneLow: boolean
  glassesBattery: string | null
  glassesLow: boolean
  sim: boolean
  test: boolean
  message: string | null
  /** Present in the navigation and arrived views; items are null when hidden. */
  nav: NavDisplay | null
}

export interface ApplyResult {
  /** Set when a `state` was applied and must be acknowledged. */
  ackSeq?: number
}

const EMPTY_NAV: NavDisplay = { next: null, action: null, exit: null, left: null, eta: null }

export function createHudState(nowMs: number): HudState {
  return {
    connected: false,
    sessionId: null,
    downSinceMs: nowMs,
    lastSeq: 0,
    lastStateAtMs: null,
    phoneView: 'basic',
    value: null,
    unit: 'mph',
    simulated: false,
    testMode: false,
    phonePct: null,
    glassesPct: null,
    time: null,
    heading: null,
    nav: null,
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
  // Nothing from the phone may stay on screen once it is gone.
  s.lastStateAtMs = null
}

export function applyMessage(s: HudState, message: unknown, nowMs: number): ApplyResult {
  if (!message || typeof message !== 'object') return {}
  const m = message as Record<string, unknown>
  if (m.t === 'session') {
    // Phase 1 phones end a session with this message; Phase 2 sends view "standby" instead.
    if (m.state === 'ended') {
      s.phoneView = 'standby'
      s.lastStateAtMs = null
    }
    return {}
  }
  if (m.t !== 'state' || typeof m.seq !== 'number') return {}
  const speed = m.speed as Record<string, unknown> | undefined
  if (!speed || typeof speed !== 'object') return {}
  const sessionId = typeof m.sessionId === 'string' ? m.sessionId : null
  if (sessionId !== null && sessionId !== s.sessionId) {
    s.sessionId = sessionId
    s.lastSeq = 0
  }
  if (m.seq <= s.lastSeq) return {}

  s.lastSeq = m.seq
  s.lastStateAtMs = nowMs
  s.phoneView = phoneView(m.view)
  s.value = typeof speed.value === 'number' && Number.isFinite(speed.value) ? Math.round(speed.value) : null
  s.unit = speed.unit === 'kmh' ? 'kmh' : 'mph'
  s.simulated = m.simulated === true
  s.testMode = m.testMode === true
  const battery = (m.battery ?? {}) as Record<string, unknown>
  s.phonePct = pct(battery.phonePct)
  s.glassesPct = pct(battery.glassesPct)
  s.time = text(m.time)
  s.heading = text(m.heading)
  s.nav = navFrom(m.nav)
  return { ackSeq: m.seq }
}

export function display(s: HudState, nowMs: number): Display {
  const base: Display = {
    view: 'basic',
    speedText: '--',
    unitText: s.unit === 'kmh' ? 'km/h' : 'mph',
    timeText: null,
    headingText: '--',
    phoneBattery: null,
    phoneLow: false,
    glassesBattery: null,
    glassesLow: false,
    sim: false,
    test: false,
    message: null,
    nav: null,
  }
  if (!s.connected) {
    const downFor = s.downSinceMs === null ? 0 : nowMs - s.downSinceMs
    if (downFor >= UNREACHABLE_AFTER_MS) return { ...base, view: 'unreachable', message: MSG_UNREACHABLE }
    return { ...base, view: s.lastSeq === 0 && s.phoneView !== 'standby' ? 'connecting' : s.phoneView }
  }
  if (s.phoneView === 'standby') return { ...base, view: 'standby', message: MSG_STANDBY }

  const fresh = s.lastStateAtMs !== null && nowMs - s.lastStateAtMs <= STALE_AFTER_MS
  const withNav = s.phoneView === 'navigation' || s.phoneView === 'arrived'
  return {
    ...base,
    view: s.phoneView,
    speedText: fresh && s.value !== null ? String(s.value) : '--',
    timeText: fresh ? s.time : null,
    headingText: fresh && s.heading !== null ? s.heading : '--',
    phoneBattery: fresh && s.phonePct !== null ? `${s.phonePct}%` : null,
    phoneLow: fresh && s.phonePct !== null && s.phonePct < LOW_BATTERY_PCT,
    glassesBattery: fresh && s.glassesPct !== null ? `${s.glassesPct}%` : null,
    glassesLow: fresh && s.glassesPct !== null && s.glassesPct < LOW_BATTERY_PCT,
    sim: fresh && s.simulated,
    test: s.testMode,
    message: s.phoneView === 'arrived' ? MSG_ARRIVED : null,
    nav: withNav ? (fresh && s.nav ? s.nav : { ...EMPTY_NAV }) : null,
  }
}

function phoneView(v: unknown): PhoneView {
  return v === 'standby' || v === 'navigation' || v === 'arrived' ? v : 'basic'
}

function navFrom(v: unknown): NavDisplay | null {
  if (!v || typeof v !== 'object') return null
  const n = v as Record<string, unknown>
  const action = typeof n.action === 'string'
    ? ((MANEUVERS as readonly string[]).includes(n.action) ? (n.action as Maneuver) : 'unknown')
    : null
  return { next: text(n.next), action, exit: text(n.exit), left: text(n.left), eta: text(n.eta) }
}

function text(v: unknown): string | null {
  return typeof v === 'string' && v.length > 0 ? v : null
}

function pct(v: unknown): number | null {
  return typeof v === 'number' && Number.isFinite(v) && v >= 0 && v <= 100 ? Math.round(v) : null
}
