#!/usr/bin/env node
// Phase 0 probe log analysis (specs/001-phase0-feasibility/contracts/log-records.md).
// Usage:
//   node tools/analyze-probe.mjs <run.jsonl> [more.jsonl ...]   → Markdown tables on stdout
//   node tools/analyze-probe.mjs --self-check                   → verifies metrics on a known sample
// Node built-ins only.

import { readFileSync } from 'node:fs'
import { basename } from 'node:path'

// ---------- parsing ----------

export function parseJsonl(text) {
  const records = []
  const bad = []
  text.split(/\r?\n/).forEach((line, i) => {
    if (!line.trim()) return
    try {
      records.push(JSON.parse(line))
    } catch {
      bad.push(i + 1)
    }
  })
  return { records, bad }
}

export function groupRuns(records) {
  const runs = new Map()
  for (const r of records) {
    const id = r.run ?? 'unknown'
    if (!runs.has(id)) runs.set(id, { runId: id, start: null, end: null, byRec: new Map() })
    const run = runs.get(id)
    if (r.rec === 'run-start') run.start = r
    else if (r.rec === 'run-end') run.end = r
    if (!run.byRec.has(r.rec)) run.byRec.set(r.rec, [])
    run.byRec.get(r.rec).push(r)
  }
  return [...runs.values()]
}

const recs = (run, rec) => run.byRec.get(rec) ?? []

// ---------- helpers ----------

export function percentile(values, p) {
  if (values.length === 0) return null
  const sorted = [...values].sort((a, b) => a - b)
  const rank = Math.ceil((p / 100) * sorted.length) - 1
  return sorted[Math.min(Math.max(rank, 0), sorted.length - 1)]
}

const MIN_PERCENTILE_SAMPLES = 100 // data-model.md Measurement.sampleCount

function table(headers, rows) {
  const line = cells => `| ${cells.map(c => String(c ?? '')).join(' | ')} |`
  return [line(headers), line(headers.map(() => '---')), ...rows.map(line)].join('\n')
}

const fmt = (n, digits = 1) => (n === null || n === undefined || Number.isNaN(n) ? '—' : Number(n).toFixed(digits))
const pct = n => (n === null ? '—' : `${(n * 100).toFixed(1)}%`)

/** A Measurement row (data-model.md Measurement.runId/metric/value/sampleCount/device). */
function measurement(runId, metric, value, sampleCount, device) {
  return { runId, metric, value, sampleCount, ...(device ? { device } : {}) }
}

// Replace anything that looks like an address or place name in examples (spec FR-018).
export function redact(text) {
  if (typeof text !== 'string') return text
  return text
    // Maps puts the signed-in account's email in its post-arrival notification.
    .replace(/[\w.+-]+@[\w-]+(\.[\w-]+)+/g, '<email>')
    .replace(/-?\d{1,3}\.\d{3,},\s*-?\d{1,3}\.\d{3,}/g, '<addr>')
    .replace(/\b(onto|on|toward|towards|to|via|at|near|from)\s+([A-Z0-9][^,;·•\n]*)/g, '$1 <addr>')
    .replace(/[一-鿿]{2,}(路|街|道|大道|巷|桥|高速|环路|广场|站)/g, '<addr>')
    // Chinese-language Maps: "驶向 X" (head toward), "进入 X" (enter), "沿 X" (along), "前往 X 的" (trip to X).
    .replace(/(驶向|驶入|进入|转入|沿着?|朝|经由|前往|去往|到达)\s*[^，。；·•\n]+?(?=的|，|。|；|·|•|\n|$)/g, '$1<addr>')
    // Bare street names such as "N 1st St" or "Oak Wy N".
    .replace(/\b(?:(?:N|S|E|W|NE|NW|SE|SW)\s+)?(?:[A-Z0-9][\w.'-]*\s+){1,3}(?:St|Ave|Rd|Blvd|Way|Wy|Pl|Dr|Ln|Hwy|Pkwy|Ct|Ter|Cir|Street|Avenue|Road|Drive|Lane)\b\.?(?:\s+(?:N|S|E|W|NE|NW|SE|SW)\b)?/g, '<addr>')
    // Highway numbers such as "I-1 N", "SR 1" or a state route "XX-1" place the route too.
    .replace(/\b(?:I|US|SR|[A-Z]{2}|Hwy|Highway|Route)[- ]?\d{1,4}[A-Z]?\b(?:\s+(?:N|S|E|W|North|South|East|West)\b)?/g, '<addr>')
    // Exit numbers ("175 号出口", "Exit 175") identify the interchange.
    .replace(/\b\d{1,4}[A-Z]?(\s*号出口)/g, '<n>$1')
    .replace(/\b(Exit)\s+\d{1,4}[A-Z]?\b/gi, '$1 <n>')
    // A house number left in front of a redacted street ("9999 <addr>").
    .replace(/\b\d{2,6}\s+<addr>/g, '<addr>')
    // Catch-all: destination and place names ("Some Place apts", "Town, ST 12345") have no fixed
    // shape, so every remaining Latin-script word that is not a navigation word goes, and so do ZIP codes.
    .replace(/\b\d{5}(?:-\d{4})?\b/g, '<addr>')
    .replace(/(?<![<\w])[A-Za-z][\w.'&-]*/g, (w) => (NAV_WORDS.has(w.toLowerCase()) ? w : '<addr>'))
    .replace(/<addr>(?:\s+<addr>)+/g, '<addr>')
}

// English words Maps uses in instructions; anything else in Latin script is treated as a name.
const NAV_WORDS = new Set(('turn left right slight sharp keep continue straight head onto on to toward towards via at the and then ' +
  'take exit ramp merge roundabout destination arrive arrived your is will be in of a an u-turn make use lane lanes ' +
  'north south east west n s e w ne nw se sw km mi ft m min mins hr hrs h am pm eta starting navigation').split(' '))

// ---------- P3-link ----------

export function linkMetrics(run) {
  const sent = recs(run, 'sent')
  const acks = recs(run, 'ack')
  const sentBySeq = new Map(sent.map(s => [s.seq, s]))
  const firstAck = new Map()
  for (const a of acks) if (!firstAck.has(a.seq)) firstAck.set(a.seq, a)

  // Updates sent before the glasses first connected in this run can't be delivered (no client yet).
  // deliveryShare counts from the first server-side `link open`; the raw share is reported too.
  const firstOpenAt = recs(run, 'link').find(l => l.state === 'open')?.atMs ?? null
  const counted = firstOpenAt === null ? sent : sent.filter(s => s.atMs >= firstOpenAt)
  const countedSeqs = new Set(counted.map(s => s.seq))

  const delays = []
  let visibleAcks = 0
  let visibleCounted = 0
  for (const [seq, a] of firstAck) {
    const s = sentBySeq.get(seq)
    if (!s) continue
    if (a.visible === true) {
      visibleAcks += 1
      if (countedSeqs.has(seq)) visibleCounted += 1
      delays.push((a.ackMonoMs - s.sentMonoMs) / 2) // spec FR-005: half the round trip
    }
  }

  const ackTimes = [...firstAck.values()].map(a => a.ackMonoMs).sort((x, y) => x - y)
  let longestGapMs = 0
  for (let i = 1; i < ackTimes.length; i++) longestGapMs = Math.max(longestGapMs, ackTimes[i] - ackTimes[i - 1])

  // A reconnect whose outage began before this run started is the gap between runs (no server
  // was listening), not an interruption during the run.
  const startAt = run.start?.atMs ?? -Infinity
  const allReconnects = recs(run, 'glasses-event').filter(e => e.kind === 'reconnect')
  const reconnects = allReconnects.filter(r => r.atMs - (r.outageMs ?? 0) >= startAt)
  const enough = delays.length >= MIN_PERCENTILE_SAMPLES
  return {
    sent: sent.length,
    sentBeforeConnect: sent.length - counted.length,
    acked: firstAck.size,
    ackedVisible: visibleAcks,
    deliveryShare: counted.length ? visibleCounted / counted.length : null,
    rawDeliveryShare: sent.length ? visibleAcks / sent.length : null,
    carriedOverReconnects: allReconnects.length - reconnects.length,
    delayP50Ms: enough ? percentile(delays, 50) : null,
    delayP95Ms: enough ? percentile(delays, 95) : null,
    delayMaxMs: delays.length ? Math.max(...delays) : null,
    delaySamples: delays.length,
    longestGapMs,
    reconnects: reconnects.map(r => ({ attempts: r.attempts, outageMs: r.outageMs })),
  }
}

function reportLink(run) {
  const m = linkMetrics(run)
  const rateHz = recs(run, 'sent')[0]?.rateHz ?? '—'
  const transport = run.start?.conditions?.transport ?? '—'
  const lines = [`### ${run.runId} — P3-link (${transport}, ${rateHz} Hz)`, '']
  lines.push(table(['Measure', 'Value'], [
    ['Sent', m.sent],
    ['Sent before the glasses first connected', m.sentBeforeConnect],
    ['Acked', m.acked],
    ['Acked with visible: true', m.ackedVisible],
    ['deliveryShare (from first connection)', pct(m.deliveryShare)],
    ['Raw share (all sent)', pct(m.rawDeliveryShare)],
    ['delayP50Ms', m.delayP50Ms === null ? `insufficient samples (${m.delaySamples} < ${MIN_PERCENTILE_SAMPLES})` : fmt(m.delayP50Ms)],
    ['delayP95Ms', m.delayP95Ms === null ? `insufficient samples (${m.delaySamples} < ${MIN_PERCENTILE_SAMPLES})` : fmt(m.delayP95Ms)],
    ['Delay max (ms)', fmt(m.delayMaxMs)],
    ['Longest gap between acks (ms)', fmt(m.longestGapMs, 0)],
    ['Reconnects during the run', m.reconnects.length],
    ['Reconnects carried over from before the run (ignored)', m.carriedOverReconnects],
  ]))
  if (m.reconnects.length) {
    lines.push('', table(['#', 'Attempts', 'reconnectMs (outage)'], m.reconnects.map((r, i) => [i + 1, r.attempts, fmt(r.outageMs, 0)])))
  }
  const pass = m.deliveryShare !== null && m.deliveryShare >= 0.95 && m.delayP95Ms !== null && m.delayP95Ms <= 500
  lines.push('', `SC-004 bar (≥ 95% shown, p95 ≤ 500 ms): **${pass ? 'met' : 'not met'}**` +
    (rateHz === 2 ? '' : ' (SC-004 applies to 2 Hz runs)'))
  lines.push('', '_Delay = half the acknowledged round trip; see research.md R4 for what it does not include._')
  const measurements = [
    measurement(run.runId, 'deliveryShare', m.deliveryShare, m.sent - m.sentBeforeConnect),
    measurement(run.runId, 'delayP50Ms', m.delayP50Ms, m.delaySamples),
    measurement(run.runId, 'delayP95Ms', m.delayP95Ms, m.delaySamples),
    ...m.reconnects.map(r => measurement(run.runId, 'reconnectMs', r.outageMs, 1)),
  ]
  return { text: lines.join('\n'), measurements }
}

// ---------- P2-persist ----------

export function persistMetrics(run) {
  const startAt = run.start?.atMs ?? null
  const endAt = run.end?.atMs ?? null
  const changes = recs(run, 'glasses-event').filter(e => e.kind === 'visibility' && (e.target ?? 'glasses') === 'glasses')
  // Visible minutes measured from the phone clock: visible from start until the first false.
  let visibleMs = null
  if (startAt !== null && endAt !== null) {
    visibleMs = 0
    let visibleSince = startAt
    let visible = true
    for (const c of changes) {
      if (c.visible === false && visible) { visibleMs += c.atMs - visibleSince; visible = false }
      if (c.visible === true && !visible) { visibleSince = c.atMs; visible = true }
    }
    if (visible) visibleMs += endAt - visibleSince
  }
  const firstLoss = changes.find(c => c.visible === false && !c.initial)
  return {
    durationMin: startAt !== null && endAt !== null ? (endAt - startAt) / 60000 : null,
    uptimeMin: visibleMs === null ? null : visibleMs / 60000,
    firstLossMin: firstLoss && startAt !== null ? (firstLoss.atMs - startAt) / 60000 : null,
    changes,
    notes: recs(run, 'note'),
  }
}

function reportPersist(run) {
  const m = persistMetrics(run)
  const cond = run.start?.conditions?.p2Condition ?? ''
  const lines = [`### ${run.runId} — ${run.start?.procedure ?? ''} ${cond}`.trimEnd(), '']
  lines.push(table(['Measure', 'Value'], [
    ['Run length (min)', fmt(m.durationMin)],
    ['uptimeMin (glasses visible)', fmt(m.uptimeMin)],
    ['First loss of display (min after start)', m.firstLossMin === null ? 'none' : fmt(m.firstLossMin)],
  ]))
  if (m.changes.length) {
    lines.push('', table(['Phone time', 'Visible', 'Note'], m.changes.map(c => [new Date(c.atMs).toISOString(), c.visible, c.initial ? 'initial' : ''])))
  }
  if (m.notes.length) {
    lines.push('', table(['Phone time', 'Note'], m.notes.map(n => [new Date(n.atMs).toISOString(), n.text])))
  }
  if (run.start?.procedure === 'P2-persist') {
    const pass = m.uptimeMin !== null && m.uptimeMin >= 60 && m.firstLossMin === null
    lines.push('', `SC-003 bar (≥ 60 min visible, no loss): **${pass ? 'met' : 'not met'}**`)
  }
  lines.push('', '_Visibility events reach the phone log only while the link is up; check the rapp logger and the tester notes for gaps._')
  return { text: lines.join('\n'), measurements: [measurement(run.runId, 'uptimeMin', m.uptimeMin, m.changes.length)] }
}

// ---------- P4-notify ----------

export function notifyMetrics(runs) {
  const samples = runs.flatMap(run => recs(run, 'notif'))
  const live = samples.filter(s => s.event !== 'removed')
  const fieldStats = (subset) => {
    const stats = new Map()
    for (const s of subset) {
      for (const [k, v] of Object.entries(s.extras ?? {})) {
        if (!stats.has(k)) stats.set(k, { count: 0, example: null, form: typeof v === 'string' && v.startsWith('<') ? 'other' : Array.isArray(v) ? 'text lines' : typeof v === 'string' ? 'text' : typeof v })
        const st = stats.get(k)
        st.count += 1
        if (st.example === null && v !== '' && v !== null) st.example = Array.isArray(v) ? v.join(' / ') : v
      }
    }
    return stats
  }
  const icons = new Map()
  for (const s of live) {
    const h = s.iconHashes?.large?.sha256
    if (h) icons.set(h, (icons.get(h) ?? 0) + 1)
  }
  const removals = samples.filter(s => s.event === 'removed')
  return {
    total: live.length,
    driving: live.filter(s => s.sessionMode === 'driving').length,
    overall: fieldStats(live),
    drivingOnly: fieldStats(live.filter(s => s.sessionMode === 'driving')),
    icons,
    removals,
  }
}

function reportNotify(runs) {
  const m = notifyMetrics(runs)
  const fieldTable = (stats, total) => table(
    ['Extras key', 'Present', 'Share', 'Form', 'Example (redacted)'],
    [...stats.entries()].sort((a, b) => b[1].count - a[1].count)
      .map(([k, st]) => [k, st.count, total ? pct(st.count / total) : '—', st.form, redact(String(st.example ?? '')).slice(0, 80)]),
  )
  const lines = [`### P4-notify — ${runs.map(r => r.runId).join(', ')}`, '']
  lines.push(`Navigation notification events (posted/updated): ${m.total}; driving-mode: ${m.driving}`, '')
  lines.push('**All sessions** (Measurement.metric `fieldPresence`)', '', fieldTable(m.overall, m.total), '')
  lines.push('**Driving sessions only** (SC-005 must also hold here)', '', m.driving ? fieldTable(m.drivingOnly, m.driving) : '_No driving-mode session captured yet (spec FR-008 requires ≥ 1)._', '')
  lines.push(`Distinct large-icon images: ${m.icons.size}`, '')
  if (m.icons.size) lines.push(table(['Icon sha256 (first 12)', 'Seen'], [...m.icons.entries()].sort((a, b) => b[1] - a[1]).map(([h, c]) => [h.slice(0, 12), c])), '')
  lines.push(`Removal events: ${m.removals.length}` + (m.removals.length ? ` (last at ${new Date(m.removals.at(-1).atMs).toISOString()})` : ''))
  lines.push('', '_Map extras keys to maneuver type, distance, road name, remaining distance/time, ETA and exit number by hand in the report._')
  const measurements = [...m.overall.entries()].map(([k, st]) => ({ ...measurement(runs[0]?.runId, 'fieldPresence', m.total ? st.count / m.total : null, m.total), field: k }))
  return { text: lines.join('\n'), measurements }
}

// ---------- P5-platform / P6-battery ----------

export function fixMetrics(run) {
  const fixes = recs(run, 'fix')
  const phase = f => (!f.screenOn ? 'screen-off' : f.background ? 'background' : 'foreground')
  const out = new Map()
  for (const p of ['foreground', 'background', 'screen-off']) {
    const sub = fixes.filter(f => phase(f) === p)
    if (sub.length < 2) { out.set(p, { fixes: sub.length, fixRateHz: null, withSpeed: sub.length ? sub.filter(f => f.hasSpeed).length / sub.length : null }); continue }
    const span = (sub.at(-1).atMs - sub[0].atMs) / 1000
    out.set(p, { fixes: sub.length, fixRateHz: span > 0 ? (sub.length - 1) / span : null, withSpeed: sub.filter(f => f.hasSpeed).length / sub.length })
  }
  return out
}

export function batteryMetrics(run) {
  const result = {}
  for (const device of ['phone', 'glasses']) {
    const marks = recs(run, 'battery').filter(b => b.device === device)
    if (marks.length < 2) { result[device] = null; continue }
    const first = marks[0]
    const last = marks.at(-1)
    const hours = (last.atMs - first.atMs) / 3_600_000
    result[device] = hours > 0 ? (first.levelPct - last.levelPct) / hours : null
  }
  return result
}

function reportPlatform(run, { includeNotes = true } = {}) {
  const lines = [`### ${run.runId} — ${run.start?.procedure ?? ''}`, '']
  const measurements = []
  const fm = fixMetrics(run)
  if ([...fm.values()].some(v => v.fixes)) {
    lines.push(table(['Phase', 'Fixes', 'fixRateHz', 'Share with speed'], [...fm.entries()].map(([p, v]) => [p, v.fixes, fmt(v.fixRateHz, 2), pct(v.withSpeed)])), '')
    for (const [p, v] of fm) measurements.push({ ...measurement(run.runId, 'fixRateHz', v.fixRateHz, v.fixes), phase: p })
  }
  const bm = batteryMetrics(run)
  if (bm.phone !== null || bm.glasses !== null) {
    lines.push(table(['Device', 'batteryPctPerHour'], [['phone', fmt(bm.phone, 2)], ['glasses', fmt(bm.glasses, 2)]]), '')
    for (const device of ['phone', 'glasses']) measurements.push(measurement(run.runId, 'batteryPctPerHour', bm[device], recs(run, 'battery').filter(b => b.device === device).length, device))
  }
  const rappLoc = recs(run, 'glasses-event').filter(e => e.kind === 'rappLocation')
  if (rappLoc.length) lines.push(table(['SDK location stage', 'Detail'], rappLoc.map(e => [e.stage, JSON.stringify({ ...e, kind: undefined, stage: undefined, atMs: undefined, run: undefined, rec: undefined })])), '')
  const notes = recs(run, 'note')
  if (includeNotes && notes.length) lines.push(table(['Phone time', 'Note'], notes.map(n => [new Date(n.atMs).toISOString(), n.text])))
  return { text: lines.join('\n'), measurements }
}

// ---------- run summary ----------

function reportConditions(run) {
  const hello = recs(run, 'glasses-event').find(e => e.kind === 'hello')
  const c = {
    ...(run.start?.conditions ?? {}),
    ...(hello?.leaderType ? { leaderType: hello.leaderType } : {}),
    ...(run.end?.conditionsUpdate ?? {}),
  }
  return table(['Condition', 'Value'], [
    ['runId', run.runId],
    ['procedure', run.start?.procedure ?? '—'],
    ['capabilityIds', (run.start?.capabilityIds ?? []).join(', ')],
    ['startedAt / endedAt', `${run.start?.startedAt ?? '—'} / ${run.end?.endedAt ?? '—'}`],
    ['outcome', run.end?.outcome ?? '(no run-end)'],
    ...Object.entries(c).map(([k, v]) => [k, v]),
    ['notes', run.end?.notes ?? ''],
  ])
}

export function analyze(records) {
  const runs = groupRuns(records).filter(r => r.start)
  const out = []
  const measurements = []
  const notifyRuns = runs.filter(r => r.start.procedure === 'P4-notify')
  for (const run of runs) {
    out.push(`## ${run.runId}`, '', reportConditions(run), '')
    let part = null
    switch (run.start.procedure) {
      case 'P3-link': part = reportLink(run); break
      case 'P2-persist': {
        part = reportPersist(run)
        const extra = reportPlatform(run, { includeNotes: false }) // battery during P2c (research.md R8)
        if (extra.measurements.length) { part.text += '\n\n' + extra.text; part.measurements.push(...extra.measurements) }
        break
      }
      case 'P5-platform': case 'P6-battery': {
        part = reportPlatform(run)
        if (recs(run, 'sent').length) { const l = reportLink(run); part.text += '\n\n' + l.text; part.measurements.push(...l.measurements) }
        break
      }
      case 'P1-static': part = { text: reportPersist(run).text, measurements: [] }; break
      default: break
    }
    if (part) { out.push(part.text, ''); measurements.push(...part.measurements) }
  }
  if (notifyRuns.length) {
    const n = reportNotify(notifyRuns)
    out.push('## Notification capture (all P4 runs)', '', n.text, '')
    measurements.push(...n.measurements)
  }
  return { markdown: out.join('\n'), measurements }
}

// ---------- self-check ----------

function selfCheck() {
  const lines = []
  const run = 'selfcheck-P3'
  lines.push({ rec: 'run-start', run, atMs: 0, procedure: 'P3-link', capabilityIds: ['C03', 'C04'], conditions: { transport: 'ws' }, startedAt: 'x' })
  // 20 sent at 2 Hz; acks for 1..18; seq 18 not visible → 17 shown. Round trips 2*(10..26) ms.
  for (let seq = 1; seq <= 20; seq++) lines.push({ rec: 'sent', run, atMs: seq * 500, seq, sentMonoMs: seq * 500, transport: 'ws', rateHz: 2 })
  for (let seq = 1; seq <= 18; seq++) {
    const delay = 9 + seq // one-way 10..27 ms
    lines.push({ rec: 'ack', run, atMs: seq * 500 + 2 * delay, seq, ackMonoMs: seq * 500 + 2 * delay, visible: seq !== 18 })
  }
  lines.push({ rec: 'ack', run, atMs: 1, seq: 3, ackMonoMs: 99999, visible: true }) // duplicate ack must be ignored
  lines.push({ rec: 'run-end', run, atMs: 10_000, outcome: 'completed', endedAt: 'y' })

  const runs = groupRuns(lines)
  const m = linkMetrics(runs[0])
  const delays = Array.from({ length: 17 }, (_, i) => 10 + i) // seq 1..17 visible
  const checks = [
    ['sent', m.sent, 20],
    ['acked', m.acked, 18],
    ['ackedVisible', m.ackedVisible, 17],
    ['deliveryShare', m.deliveryShare, 17 / 20],
    ['delaySamples', m.delaySamples, 17],
    ['p50 (direct)', percentile(delays, 50), 18],
    ['p95 (direct)', percentile(delays, 95), 26],
    ['p50 hidden below 100 samples', m.delayP50Ms, null],
    ['delayMax', m.delayMaxMs, 26],
    ['redact', redact('Turn left onto Main Street'), 'Turn left onto <addr>'],
    ['redact zh toward', redact('驶向N 2nd St'), '驶向<addr>'],
    ['redact bare street', redact('N 1st St'), '<addr>'],
    ['redact zh trip to', redact('让下次前往Some Place apts的行程变得更轻松'), '让下次前往<addr>的行程变得更轻松'],
    ['redact email', redact('someone.1@example.com'), '<email>'],
    ['redact highway', redact('I-1 N'), '<addr>'],
    ['redact state route', redact('XX-1'), '<addr>'],
    ['redact exit zh', redact('12 号出口 / I-1 N'), '<n> 号出口 / <addr>'],
    ['redact exit en', redact('Take exit 12 toward Town'), 'Take exit <n> toward <addr>'],
    ['redact house number', redact('9999 2nd Ave NE, Town, ST'), '<addr>, <addr>, <addr>'],
    ['redact place and zip', redact('Lot B2 Garage  / Town, ST 12345'), '<addr>  / <addr>, <addr>'],
    ['redact zh with place', redact('Some Place apts  •  4 分钟'), '<addr>  •  4 分钟'],
    ['redact keeps times', redact('1 小时 25 分钟 · 6.3 公里 · 预计01:27到达'), '1 小时 25 分钟 · 6.3 公里 · 预计01:27到达'],
  ]
  let failed = 0
  for (const [name, got, want] of checks) {
    const ok = typeof want === 'number' ? Math.abs(got - want) < 1e-9 : got === want
    if (!ok) failed += 1
    console.log(`${ok ? 'ok  ' : 'FAIL'} ${name}: got ${got}, want ${want}`)
  }
  console.log(failed ? `${failed} check(s) failed` : 'self-check passed')
  return failed ? 1 : 0
}

// ---------- CLI ----------

function main(argv) {
  if (argv.includes('--self-check')) return selfCheck()
  const files = argv.filter(a => !a.startsWith('--'))
  if (!files.length) {
    console.error('Usage: node tools/analyze-probe.mjs <run.jsonl> [...] | --self-check')
    return 2
  }
  const all = []
  for (const f of files) {
    const { records, bad } = parseJsonl(readFileSync(f, 'utf8'))
    if (bad.length) console.error(`${basename(f)}: skipped ${bad.length} unreadable line(s): ${bad.slice(0, 5).join(', ')}`)
    all.push(...records)
  }
  const { markdown, measurements } = analyze(all)
  console.log(markdown)
  if (argv.includes('--json')) console.log('\n```json\n' + JSON.stringify(measurements, null, 2) + '\n```')
  return 0
}

if (process.argv[1] && basename(process.argv[1]) === 'analyze-probe.mjs') {
  process.exitCode = main(process.argv.slice(2))
}
