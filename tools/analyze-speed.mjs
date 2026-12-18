#!/usr/bin/env node
// Phase 1 validation metrics from a companion test-mode log (specs/002-gps-speedometer,
// contracts/session-records.md §2) and an optional reference CSV (research R9).
//
//   node tools/analyze-speed.mjs probe-data/phase1/<sessionId>.jsonl [--reference <file.csv>] [--json]
//   node tools/analyze-speed.mjs --self-check
//
// Output: one row per data-model.md ValidationResult (runId, criterion, value, sampleCount,
// verdict). Node built-ins only. The output holds only numbers and this script's own wording and
// reason codes: no free text from logs, and the log itself holds no coordinates (spec FR-024).
// (analyze-probe.mjs's redact() is for notification text and would mangle these notes.)
import { readFileSync } from 'node:fs'
import { basename } from 'node:path'

const KMH_PER = { kmh: 1, mph: 1.609344 }
const MPS_TO_KMH = 3.6

// ---------- helpers ----------

export function parseLog(text) {
  return text.split(/\r?\n/).filter(Boolean).map((line, i) => {
    try { return JSON.parse(line) } catch { throw new Error(`line ${i + 1} is not JSON`) }
  })
}

const recs = (log, rec) => log.filter((r) => r.rec === rec)

export function percentile(values, p) {
  if (values.length === 0) return null
  const s = [...values].sort((a, b) => a - b)
  const idx = Math.min(s.length - 1, Math.max(0, Math.ceil((p / 100) * s.length) - 1))
  return s[idx]
}

const median = (v) => percentile(v, 50)
const round = (x, d = 1) => (x === null || x === undefined ? null : Math.round(x * 10 ** d) / 10 ** d)
const row = (runId, criterion, value, sampleCount, verdict, note = '') => ({ runId, criterion, value, sampleCount, verdict, note })

/** Share of whole seconds in [from, to) that contain at least one of `times`. */
function coverage(times, from, to) {
  const seconds = Math.floor((to - from) / 1000)
  if (seconds <= 0) return { share: null, seconds: 0 }
  const hit = new Set(times.filter((t) => t >= from && t < to).map((t) => Math.floor((t - from) / 1000)))
  return { share: hit.size / seconds, seconds }
}

/** Periods of [start, end) by phone state: front (companion in front, screen on), background, locked. */
export function periods(log) {
  const start = log[0]?.mono ?? 0
  const end = log[log.length - 1]?.mono ?? start
  let screenOn = true
  let companionFront = false
  let current = 'background'
  let since = start
  const out = []
  const classify = () => (!screenOn ? 'locked' : companionFront ? 'front' : 'background')
  for (const r of log) {
    if (r.rec === 'screen') screenOn = !!r.on
    else if (r.rec === 'foreground') companionFront = r.app === 'companion'
    else continue
    const next = classify()
    if (next !== current) {
      out.push({ kind: current, from: since, to: r.mono })
      current = next
      since = r.mono
    }
  }
  out.push({ kind: current, from: since, to: end })
  return out.filter((p) => p.to - p.from >= 1000)
}

// ---------- metrics ----------

export function analyze(unsorted, referenceRows = null) {
  // Records are written in time order; sort defensively (stable) by the phone clock.
  const log = [...unsorted].sort((a, b) => (a.mono ?? 0) - (b.mono ?? 0))
  const start = recs(log, 'run-start')[0]
  if (!start) throw new Error('no run-start record')
  const runId = start.sessionId
  const out = []
  const fixes = recs(log, 'fix')
  const accepted = fixes.filter((f) => f.result === 'accepted')
  const states = recs(log, 'state')
  const acks = recs(log, 'ack')
  const ackBySeq = new Map(acks.map((a) => [a.seq, a]))

  // SC-006: accepted fixes at ≥ 1 Hz for ≥ 95% of background and locked periods.
  for (const kind of ['background', 'locked']) {
    const ps = periods(log).filter((p) => p.kind === kind)
    if (ps.length === 0) continue
    let hit = 0
    let total = 0
    for (const p of ps) {
      const c = coverage(accepted.map((f) => f.fixMono), p.from, p.to)
      hit += (c.share ?? 0) * c.seconds
      total += c.seconds
    }
    const share = total ? hit / total : null
    out.push(row(runId, `SC-006 (${kind})`, round(share * 100), total, share !== null && share >= 0.95 ? 'met' : 'not met', `% of ${total} s with an accepted fix`))
  }

  // SC-002: refresh ≥ 1 Hz while valid, and fix-to-display p95 ≤ 500 ms.
  const validStates = states.filter((s) => s.value !== null)
  if (validStates.length > 1) {
    // Refresh: only over stretches where speed was valid (a state with a value until the next state).
    const validTimes = []
    let validSeconds = 0
    for (let i = 0; i < states.length - 1; i++) {
      if (states[i].value === null) continue
      const from = states[i].mono
      const to = states[i + 1].mono
      validSeconds += (to - from) / 1000
      if (ackBySeq.get(states[i].seq)?.visible) validTimes.push(from)
    }
    const hitSeconds = new Set(validTimes.map((t) => Math.floor(t / 1000))).size
    const share = validSeconds > 0 ? Math.min(1, hitSeconds / Math.round(validSeconds)) : null
    out.push(row(runId, 'SC-002 (refresh)', round(share * 100), Math.round(validSeconds), share >= 0.95 ? 'met' : 'not met', '% of seconds with valid speed that had a displayed update'))
    // Delay: only the first update carrying each new fix (heartbeats repeat an older fix).
    const seenFix = new Set()
    const delays = []
    for (const s of validStates) {
      if (s.fixAgeMs === null || s.fixAgeMs === undefined) continue
      const fixMono = Math.round(s.mono - s.fixAgeMs)
      if (seenFix.has(fixMono)) continue
      seenFix.add(fixMono)
      const a = ackBySeq.get(s.seq)
      if (!a || a.rttMs === null || a.rttMs === undefined) continue
      delays.push(s.fixAgeMs + a.rttMs / 2)
    }
    const p95 = percentile(delays, 95)
    out.push(row(runId, 'SC-002 (delay p95 ms)', round(p95, 0), delays.length, p95 !== null && p95 <= 500 ? 'met' : 'not met', 'new fix to display: fix age at send + half the ack round trip'))
    const visible = acks.filter((a) => a.visible).length
    out.push(row(runId, 'HUD visible (info)', round((visible / Math.max(1, acks.length)) * 100), acks.length, 'reported', '% of acks with the glasses scene visible'))
  }

  // SC-002a: steadiness at ≥ 20 km/h (12 mph): consecutive displayed values differ by ≤ 1.
  const fast = []
  for (let i = 1; i < validStates.length; i++) {
    const a = validStates[i - 1]
    const b = validStates[i]
    if (a.unit !== b.unit) continue
    if (b.value * KMH_PER[b.unit] < 20 || a.value * KMH_PER[a.unit] < 20) continue
    fast.push(Math.abs(b.value - a.value))
  }
  if (fast.length) {
    const share = fast.filter((d) => d <= 1).length / fast.length
    out.push(row(runId, 'SC-002a (steadiness)', round(share * 100), fast.length, share >= 0.9 ? 'met' : 'not met', '% of consecutive updates changing by ≤ 1 unit'))
  }

  // SC-003: "--" within 3 s of the last accepted fix. Lapses that span a HUD link drop are
  // skipped: the HUD shows "--" by itself the moment the link closes (contracts/hud-link.md).
  const linkDrops = recs(log, 'link').filter((l) => l.event === 'close' || l.event === 'ackTimeout').map((l) => l.mono)
  const lapses = []
  for (let i = 1; i < states.length; i++) {
    if (states[i].value === null && states[i - 1].value !== null) {
      const lastFix = [...accepted].reverse().find((f) => f.fixMono <= states[i].mono)
      if (!lastFix) continue
      if (linkDrops.some((t) => t > lastFix.fixMono && t < states[i].mono)) continue
      lapses.push(states[i].mono - lastFix.fixMono)
    }
  }
  if (lapses.length) {
    const worst = Math.max(...lapses)
    out.push(row(runId, 'SC-003 (time to "--" ms)', worst, lapses.length, worst <= 3250 ? 'met' : 'not met', 'worst case after the last accepted fix'))
  }

  // SC-004: 0 within 3 s of stopping.
  const stops = []
  for (let i = 1; i < accepted.length; i++) {
    if (accepted[i].speedMps < 0.83 && accepted[i - 1].speedMps >= 0.83) {
      const shown = states.find((s) => s.mono >= accepted[i].fixMono && s.value === 0)
      if (shown) stops.push(shown.mono - accepted[i].fixMono)
    }
  }
  if (stops.length) {
    const worst = Math.max(...stops)
    out.push(row(runId, 'SC-004 (time to 0 ms)', worst, stops.length, worst <= 3000 ? 'met' : 'not met', 'worst case after the first standstill fix'))
  }

  // SC-007: phone battery points per hour, only if never charging.
  // Only the unplugged stretch from the start counts (a session often ends back on the charger).
  const allBattery = recs(log, 'battery').filter((b) => b.phonePct !== null && b.phonePct !== undefined)
  const firstCharging = allBattery.findIndex((b) => b.charging)
  const battery = firstCharging > 0 ? allBattery.slice(0, firstCharging) : allBattery
  if (battery.length >= 2) {
    const charging = firstCharging === 0
    const hours = (battery[battery.length - 1].mono - battery[0].mono) / 3_600_000
    if (hours > 0) {
      const perHour = (battery[0].phonePct - battery[battery.length - 1].phonePct) / hours
      out.push(row(runId, 'SC-007 (phone %/h)', round(perHour), battery.length, charging ? 'not valid (charging)' : 'reported', `${round(hours * 60, 0)} min`))
    }
  }

  // SC-001 and SC-011: HUD and Google Maps against the reference.
  if (referenceRows && referenceRows.length) {
    const startWall = Date.parse(start.startedAt)
    const hudAt = (mono) => [...states].reverse().find((s) => s.mono <= mono && s.value !== null && mono - s.mono <= 3000)
    const hudDiffs = []
    const mapsDiffs = []
    for (const r of referenceRows) {
      if (r.referenceKmh === null || r.referenceKmh < 20) continue
      const mono = start.mono + (r.wallMs - startWall)
      const s = hudAt(mono)
      if (s) hudDiffs.push(s.value * KMH_PER[s.unit] - r.referenceKmh)
      if (r.mapsKmh !== null) mapsDiffs.push(r.mapsKmh - r.referenceKmh)
    }
    const within = (d) => d.filter((x) => Math.abs(x) <= 3).length / d.length
    if (hudDiffs.length) {
      const share = within(hudDiffs)
      out.push(row(runId, 'SC-001 (HUD within ±3 km/h)', round(share * 100), hudDiffs.length, share >= 0.95 ? 'met' : 'not met', `median diff ${round(median(hudDiffs))} km/h`))
      out.push(row(runId, 'SC-011 (HUD vs reference)', round(share * 100), hudDiffs.length, 'reported', `median |diff| ${round(median(hudDiffs.map(Math.abs)))} km/h`))
    }
    if (mapsDiffs.length) {
      out.push(row(runId, 'SC-011 (Maps vs reference)', round(within(mapsDiffs) * 100), mapsDiffs.length, 'reported', `median |diff| ${round(median(mapsDiffs.map(Math.abs)))} km/h`))
    }
  }

  // Seconds where the chip saw satellites but used none (lost lock: indoors, under cover, buildings).
  const gnss = recs(log, 'gnss')
  if (gnss.length) {
    const noLock = gnss.filter((g) => g.usedInFix === 0 && g.visible > 0).length
    out.push(row(runId, 'GNSS lock (info)', round((noLock / gnss.length) * 100), gnss.length, 'reported',
      '% of GNSS status samples with satellites visible but none used in a fix'))
  }

  // Phase 2: mode transitions and how fast the HUD shows them (SC-001, SC-002).
  const modes = recs(log, 'mode')
  if (modes.length) {
    const lat = []
    for (const m of modes) {
      const shown = states.find((s) => s.mono >= m.mono && s.view === m.view)
      if (shown) lat.push(shown.mono - m.mono)
    }
    const worst = lat.length ? Math.max(...lat) : null
    const triggers = {}
    for (const m of modes) triggers[m.trigger] = (triggers[m.trigger] ?? 0) + 1
    out.push(row(runId, 'Phase 2 transitions (ms to HUD)', worst, modes.length, worst !== null && worst <= 2000 ? 'met' : 'not met',
      `worst trigger-to-state; ${Object.entries(triggers).map(([k, v]) => `${k} ${v}`).join(', ')}`))
  }
  // Phase 2: navigation updates reaching the HUD within 2 s (FR-010d, SC-009).
  const navs = recs(log, 'nav').filter((n) => n.event === 'start' || n.event === 'update')
  if (navs.length) {
    const ok = navs.filter((n) => {
      const st = states.find((s) => s.mono >= n.postMono)
      return st && st.mono - n.postMono <= 2000
    }).length
    out.push(row(runId, 'Phase 2 nav updates ≤ 2 s', round((ok / navs.length) * 100), navs.length, ok / navs.length >= 0.95 ? 'met' : 'not met', '% of Maps updates followed by a state within 2 s'))
    const failed = navs.filter((n) => n.parseFailed).length
    out.push(row(runId, 'Phase 2 parse failures (info)', failed, navs.length, 'reported', 'Maps updates with at least one unparsed item'))
  }
  const icons = recs(log, 'icon')
  if (icons.length) {
    const unknown = new Set(icons.filter((i) => i.known === false && i.hash).map((i) => i.hash))
    out.push(row(runId, 'Phase 2 unknown icons (info)', unknown.size, icons.length, 'reported', 'distinct maneuver icons not in the table (extend it, quickstart V8)'))
  }
  // Phase 2 privacy scan (SC-008): no coordinates, addresses, emails or free text in the log.
  const findings = privacyScan(log)
  out.push(row(runId, 'SC-008 privacy scan', findings.length, log.length, findings.length === 0 ? 'met' : 'not met',
    findings.length ? `first: ${findings[0]}` : 'no coordinates, emails or place text found'))

  // Rejected-fix reasons help tune research R5 thresholds.
  const reasons = {}
  for (const f of fixes) if (f.result !== 'accepted') reasons[f.result] = (reasons[f.result] ?? 0) + 1
  out.push(row(runId, 'fixes (info)', accepted.length, fixes.length, 'reported',
    `accepted of total; rejected: ${Object.entries(reasons).map(([k, v]) => `${k} ${v}`).join(', ') || 'none'}`))
  return out
}

/** Fields allowed to hold text in Phase 1/2 test logs; everything else must be numbers or codes. */
const TEXT_OK = new Set(['rec', 'sessionId', 'startedAt', 'startedBy', 'endedBy', 'unit', 'result', 'event', 'detail',
  'view', 'heading', 'next', 'action', 'exit', 'left', 'eta', 'from', 'to', 'trigger', 'hash', 'parseFailed', 'app',
  'phone', 'os', 'host', 'maps', 'sdk', 'companionVersion', 'travelMode', 'phoneSettings', 'hudBuild', 'reason'])

/** Returns descriptions of anything in the log that looks like a position, an email or place text. */
export function privacyScan(log) {
  const out = []
  const coord = /-?\d{1,3}\.\d{5,}/
  const email = /[\w.+-]+@[\w-]+\.[\w.]+/
  const cjkPlace = /[\u4e00-\u9fff]/
  const walk = (v, path) => {
    if (v === null || v === undefined) return
    if (typeof v === 'object') { for (const [k, x] of Object.entries(v)) walk(x, `${path}.${k}`); return }
    if (typeof v === 'number') { if (Number.isFinite(v) && !Number.isInteger(v) && /\.\d{5,}/.test(String(v)) && Math.abs(v) <= 180 && /lat|lon/i.test(path)) out.push(`${path} looks like a coordinate`); return }
    if (typeof v !== 'string') return
    const key = path.split('.').pop()
    if (email.test(v)) out.push(`${path} holds an email`)
    else if (path.includes('conditions')) return // device and app versions, e.g. Maps 25.35.00.798803015
    else if (coord.test(v)) out.push(`${path} holds a coordinate-like number`)
    else if (cjkPlace.test(v) && key !== 'phoneSettings') out.push(`${path} holds Chinese text`)
    else if (!TEXT_OK.has(key) && !path.includes('conditions') && v.length > 0) out.push(`${path} holds text`)
  }
  for (const r of log) walk(r, r.rec)
  return out
}

/** Reference CSV: time,referenceKmh,mapsKmh,note — time is local wall clock on the session's date. */
export function parseReference(text, startedAtIso) {
  const start = new Date(startedAtIso)
  const day = new Date(start.getFullYear(), start.getMonth(), start.getDate())
  return text.split(/\r?\n/).slice(1).filter((l) => l.trim()).map((line) => {
    const [time, ref, maps] = line.split(',')
    const [h, m, s] = time.trim().split(':').map(Number)
    const num = (v) => (v === undefined || v.trim() === '' ? null : Number(v))
    return { wallMs: day.getTime() + ((h * 60 + m) * 60 + (s || 0)) * 1000, referenceKmh: num(ref), mapsKmh: num(maps) }
  })
}

function printTable(rows) {
  console.log('| Criterion | Value | Samples | Verdict | Note |')
  console.log('|---|---|---|---|---|')
  for (const r of rows) console.log(`| ${r.criterion} | ${r.value ?? '—'} | ${r.sampleCount} | ${r.verdict} | ${r.note} |`)
}

// ---------- self-check ----------

function selfCheck() {
  const t0 = 10_000
  const log = [{ rec: 'run-start', mono: t0, sessionId: 'test', startedAt: '2026-12-20T18:00:00.000Z' }]
  let seq = 0
  // 0–20 s: in front, 10 m/s (36 km/h) at 1 Hz; each fix sent and acked with rtt 20 ms.
  log.push({ rec: 'foreground', mono: t0, app: 'companion' })
  for (let i = 0; i < 20; i++) {
    const t = t0 + i * 1000
    log.push({ rec: 'fix', mono: t + 5, fixMono: t, speedMps: 10, result: 'accepted' })
    log.push({ rec: 'state', mono: t + 10, seq: ++seq, value: 36, unit: 'kmh', fixAgeMs: 10 })
    log.push({ rec: 'ack', mono: t + 30, seq, ackMono: t + 30, visible: true, rttMs: 20 })
  }
  // 20 s: app to background; 20–30 s fixes continue; 30 s: stop (0.5 m/s) → 0 shown 400 ms later.
  log.push({ rec: 'foreground', mono: t0 + 20_000, app: 'other' })
  for (let i = 20; i < 30; i++) {
    const t = t0 + i * 1000
    log.push({ rec: 'fix', mono: t + 5, fixMono: t, speedMps: 10, result: 'accepted' })
    log.push({ rec: 'state', mono: t + 10, seq: ++seq, value: 36, unit: 'kmh', fixAgeMs: 10 })
    log.push({ rec: 'ack', mono: t + 30, seq, ackMono: t + 30, visible: true, rttMs: 20 })
  }
  log.push({ rec: 'fix', mono: t0 + 30_005, fixMono: t0 + 30_000, speedMps: 0.5, result: 'accepted' })
  log.push({ rec: 'state', mono: t0 + 30_400, seq: ++seq, value: 0, unit: 'kmh', fixAgeMs: 400 })
  log.push({ rec: 'ack', mono: t0 + 30_420, seq, ackMono: t0 + 30_420, visible: true, rttMs: 20 })
  // Heartbeats repeat the standstill fix once a second until it expires.
  for (const hb of [31_400, 32_400]) {
    log.push({ rec: 'state', mono: t0 + hb, seq: ++seq, value: 0, unit: 'kmh', fixAgeMs: hb - 30_000 })
    log.push({ rec: 'ack', mono: t0 + hb + 20, seq, ackMono: t0 + hb + 20, visible: true, rttMs: 20 })
  }
  // 30–40 s: no fixes; "--" at 33.1 s (3.1 s after the last fix).
  log.push({ rec: 'state', mono: t0 + 33_100, seq: ++seq, value: null, unit: 'kmh', fixAgeMs: null })
  log.push({ rec: 'fix', mono: t0 + 34_000, fixMono: t0 + 34_000, speedMps: 0, result: 'noSatellites' })
  log.push({ rec: 'battery', mono: t0, phonePct: 90, charging: false })
  log.push({ rec: 'battery', mono: t0 + 36_000, phonePct: 89, charging: false }) // 1 point in 36 s
  const ref = [
    { wallMs: Date.parse('2026-12-20T18:00:05.000Z'), referenceKmh: 37, mapsKmh: 35 },
    { wallMs: Date.parse('2026-12-20T18:00:15.000Z'), referenceKmh: 40, mapsKmh: 36 },
  ]
  const rows = analyze(log, ref)
  const get = (c) => rows.find((r) => r.criterion === c)
  const checks = [
    ['SC-002 refresh', get('SC-002 (refresh)').value, 100],
    ['SC-002 delay p95', get('SC-002 (delay p95 ms)').value, 20],
    ['SC-002a steadiness', get('SC-002a (steadiness)').value, 100],
    ['SC-003 time to --', get('SC-003 (time to "--" ms)').value, 3100],
    ['SC-004 time to 0', get('SC-004 (time to 0 ms)').value, 400],
    ['SC-006 background share', get('SC-006 (background)').value, 68.8], // fixes for 11 of 16 s
    ['SC-007 %/h', get('SC-007 (phone %/h)').value, 100],
    ['SC-001 share', get('SC-001 (HUD within ±3 km/h)').value, 50],
    ['SC-011 maps share', get('SC-011 (Maps vs reference)').value, 50],
    ['rejected reasons', get('fixes (info)').note.includes('noSatellites 1'), true],
    ['reference parse', parseReference('time,referenceKmh,mapsKmh,note\n10:21:30,52,,x', '2026-12-20T18:00:00.000Z')[0].mapsKmh, null],
    ['percentile', percentile([1, 2, 3, 4, 5, 6, 7, 8, 9, 10], 95), 10],
    ['privacy clean', privacyScan([{ rec: 'state', view: 'navigation', next: '0.3 mi', action: 'turn-left', eta: '2:31 PM' }]).length, 0],
    ['privacy email', privacyScan([{ rec: 'nav', exit: 'someone@example.com' }]).length, 1],
    ['privacy chinese', privacyScan([{ rec: 'nav', exit: '某某路' }]).length, 1],
    ['privacy free text', privacyScan([{ rec: 'nav', title: 'Some Road' }]).length, 1],
    ['privacy versions ok', privacyScan([{ rec: 'run-start', conditions: { maps: '25.35.00.798803015' } }]).length, 0],
  ]
  let failed = 0
  for (const [name, got, want] of checks) {
    const ok = got === want
    if (!ok) failed++
    console.log(`${ok ? 'ok  ' : 'FAIL'} ${name}: got ${got}, want ${want}`)
  }
  console.log(failed ? `${failed} check(s) failed` : 'self-check passed')
  return failed ? 1 : 0
}

// ---------- CLI ----------

const args = process.argv.slice(2)
if (args.includes('--self-check')) process.exit(selfCheck())
if (args.length && !args[0].startsWith('--')) {
  const file = args[0]
  const log = parseLog(readFileSync(file, 'utf8'))
  const refIdx = args.indexOf('--reference')
  const start = log.find((r) => r.rec === 'run-start')
  const reference = refIdx >= 0 ? parseReference(readFileSync(args[refIdx + 1], 'utf8'), start.startedAt) : null
  const rows = analyze(log, reference)
  if (args.includes('--json')) console.log(JSON.stringify(rows, null, 2))
  else {
    console.log(`# ${basename(file)}`)
    printTable(rows)
  }
} else if (process.argv[1] && process.argv[1].endsWith('analyze-speed.mjs')) {
  console.log('usage: node tools/analyze-speed.mjs <log.jsonl> [--reference <file.csv>] [--json] | --self-check')
}
