#!/usr/bin/env node
// Runs one Phase 0 probe run over adb, unattended: fills in the test conditions it can read from
// the phone, starts the run, watches it, applies scheduled interruptions, stops it, pulls the log
// and prints the analysis. Node built-ins only.
//
//   node tools/probe-run.mjs --procedure P3 --transport ws --rate 2 --minutes 10 \
//       --interrupt 2:bt-off:30 --interrupt 4:airplane:30 --interrupt 7:restart
//
// Options
//   --procedure P1..P6       (required)
//   --transport ws|wss|sse|poll   default ws. Also switches the rapp's TRANSPORT constant and
//                            waits for the dev server to redeploy it when it differs.
//   --rate 1|2               default 2
//   --minutes N              run length, default 10
//   --travel stationary|walking|passenger   default stationary. Never driving (spec FR-016).
//   --p2 P2a|P2b|P2c   --session driving|walking   --loc-interval 500|1000
//   --phone-settings TEXT   --glasses-model TEXT   --glasses-firmware TEXT   --notes TEXT
//   --stay-awake             keep the phone screen on while on USB for the run (restored after)
//   --no-dev-server          the rapp was installed from an RPK (e.g. a release build), not pushed
//                            by `npm run dev`: skip the dev-server HUD check before the run
//   --front probe|host|maps  app to bring to the front once the run has started (P2a: probe,
//                            P2b/P2c: maps). Noted in the run log.
//   --poll SECONDS           progress interval, default 30
//   --recovery-wait SECONDS  after an interruption, how long to wait for updates to come back by
//                            themselves before restarting the rapp as a manual step, default 60
//   --interrupt MIN:ACTION[:SECONDS]   repeatable. ACTION is one of:
//       restart        restart the rapp with `rapp restart` through the dev server ("force-stop
//                      and reopen the glasses probe")
//       bt-off:S       phone Bluetooth off for S seconds (stand-in for "glasses out of range")
//       airplane:S     airplane mode on with Bluetooth and Wi-Fi turned back on, for S seconds
//       home           press Home, sending the probe to the background (P5 step 1)
//       front          bring the probe back to the front
//       lock           turn the screen off (the phone locks) and report the phone as unplugged
//                      (`dumpsys battery unplug`), so power saving applies as it would off the
//                      charger (P5 step 2, C08)
//       wake           turn the screen back on and reset the battery report; the tester unlocks
//
// Before starting, and after a transport switch, it checks with `rapp ui summarize --target
// glasses` that the HUD is displayed, and restarts the rapp once if it isn't. During the run it
// records each change of that displayed flag as a note in the run log.
//
// Needs adb on PATH. ANDROID_ADB_SERVER_PORT defaults to 15037 (5037 is in a Windows excluded
// port range on this workstation). `npm run dev` must be running and the glasses paired.
import { execFileSync, spawnSync } from 'node:child_process'
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { parseJsonl } from './analyze-probe.mjs'

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..')
const PKG = 'dev.googlemaphud.probe'
const CONTROL = `${PKG}/.AdbControlActivity`
const RUNS_DIR = `/sdcard/Android/data/${PKG}/files/runs`
const LOCAL_RUNS = join(ROOT, 'probe-data', 'runs')
const LINK_CLIENT = join(ROOT, 'src', 'probe', 'linkClient.ts')
const RAPP_CLI = join(ROOT, 'node_modules', '@rayneo', 'rapp-pack', 'packer', 'cli.mjs')
const env = { ...process.env, ANDROID_ADB_SERVER_PORT: process.env.ANDROID_ADB_SERVER_PORT || '15037' }

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const q = (s) => `'${String(s).replace(/'/g, `'\\''`)}'`
const stamp = () => new Date().toTimeString().slice(0, 8)
const say = (msg) => console.log(`[${stamp()}] ${msg}`)

function adb(args) {
  return execFileSync('adb', args, { env, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] })
}
function sh(cmd) {
  return adb(['shell', cmd]).trim()
}
function trySh(cmd) {
  try { return sh(cmd) } catch (e) { return `ERROR ${e.stderr || e.message}`.trim() }
}

function parseArgs(argv) {
  const o = { interrupt: [] }
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i]
    if (!a.startsWith('--')) throw new Error(`unexpected argument ${a}`)
    const key = a.slice(2)
    if (key === 'stay-awake') { o.stayAwake = true; continue }
    if (key === 'no-dev-server') { o.noDevServer = true; continue }
    const v = argv[++i]
    if (v === undefined) throw new Error(`${a} needs a value`)
    if (key === 'interrupt') o.interrupt.push(v)
    else o[key] = v
  }
  return o
}

function parseInterrupts(list) {
  const allowed = new Set(['restart', 'bt-off', 'airplane', 'home', 'front', 'lock', 'wake'])
  return list.map((s) => {
    const [min, action, secs] = s.split(':')
    if (!allowed.has(action)) throw new Error(`unknown interruption ${action}`)
    if (['bt-off', 'airplane'].includes(action) && !(Number(secs) > 0)) throw new Error(`${action} needs seconds, e.g. 5:${action}:30`)
    return { atMs: Number(min) * 60000, action, secs: Number(secs) || 0, done: false, label: s }
  }).sort((a, b) => a.atMs - b.atMs)
}

function versionOf(pkg) {
  const out = trySh(`dumpsys package ${pkg} | grep -m1 versionName`)
  const m = out.match(/versionName=(\S+)/)
  return m ? m[1] : 'not installed'
}

function readConditions(o) {
  const prop = (p) => trySh(`getprop ${p}`)
  const harmony = prop('hw_sc.build.platform.version')
  const api = prop('ro.build.version.sdk')
  const gms = versionOf('com.google.android.gms')
  const sdkPkg = JSON.parse(readFileSync(join(ROOT, 'node_modules', '@rayneo', 'rapp-pack', 'package.json'), 'utf8'))
  return {
    phoneModel: `${prop('ro.product.manufacturer')} ${prop('ro.product.model')}`,
    phoneOs: `${harmony ? `HarmonyOS ${harmony}` : `Android ${prop('ro.build.version.release')}`} (API ${api}); GMS/microG ${gms}`,
    glassesModel: o['glasses-model'] || '',
    glassesFirmware: o['glasses-firmware'] || '',
    hostAppVersion: `com.rayneo.venus.pub ${versionOf('com.rayneo.venus.pub')}`,
    sdkVersion: `${sdkPkg.name} ${sdkPkg.version}`,
    mapsVersion: versionOf('com.google.android.apps.maps'),
    phoneSettings: o['phone-settings'] || '',
  }
}

function control(extras) {
  const parts = Object.entries(extras).map(([k, v]) => (typeof v === 'number' ? `--ei ${k} ${v}` : `--es ${k} ${q(v)}`))
  trySh('logcat -c')
  const out = sh(`am start -W -n ${CONTROL} ${parts.join(' ')}`)
  if (/Error|Exception|denied/i.test(out)) throw new Error(`am start failed: ${out}`)
  return lastControlLog()
}
function lastControlLog() {
  const lines = trySh('logcat -d -v brief -s ProbeAdb:I').split(/\r?\n/).filter((l) => l.includes('ProbeAdb'))
  return lines.length ? lines[lines.length - 1].replace(/^.*?ProbeAdb\(\s*\d+\):\s*/, '') : '(no ProbeAdb log line)'
}
const note = (text) => { const r = control({ cmd: 'note', text }); say(`note: ${text} -> ${r}`) }

function listRuns() {
  const out = trySh(`ls ${RUNS_DIR}`)
  return out.startsWith('ERROR') ? [] : out.split(/\s+/).filter((f) => f.endsWith('.jsonl'))
}

function pull(file) {
  mkdirSync(LOCAL_RUNS, { recursive: true })
  const local = join(LOCAL_RUNS, file)
  try {
    adb(['pull', `${RUNS_DIR}/${file}`, local])
  } catch (error) {
    // The run keeps recording on the phone when USB drops; carry on with the last copy.
    if (!existsSync(local)) throw error
    say(`adb pull failed (${String(error.message).split(/\r?\n/)[0]}); using the last copy`)
  }
  return local
}

function snapshot(local, startedAtMs) {
  // Tolerates a half-written last line.
  const text = readFileSync(local, 'utf8')
  const { records } = parseJsonl(text.slice(0, text.lastIndexOf('\n') + 1))
  const now = Date.now()
  let sent = 0, acks = 0, recentAcks = 0, recentSent = 0, notVisible = 0, hellos = 0, link = '-', lastBuild = '-'
  for (const r of records) {
    if (r.rec === 'sent') { sent++; if (now - r.atMs < 60000) recentSent++ }
    else if (r.rec === 'ack') { acks++; if (now - r.atMs < 60000) recentAcks++; if (r.visible === false) notVisible++ }
    else if (r.rec === 'link') link = r.state
    else if (r.rec === 'glasses-event' && r.kind === 'hello') { hellos++; lastBuild = r.build ?? '-' }
  }
  const min = ((now - startedAtMs) / 60000).toFixed(1)
  return { acks, line: `${min} min | sent ${sent} acked ${acks} (last 60 s: ${recentAcks}/${recentSent}) | not visible ${notVisible} | link ${link} | hellos ${hellos} build ${lastBuild}`, lastBuild, hellos }
}

// ---- rapp-side changes, picked up by the running `npm run dev` ----
// The dev server only reaches the RayNeo AI app while that app is in front (seen on HarmonyOS
// 4.2), so bring it forward before every change that needs a redeploy.
function foregroundHost() {
  trySh('monkey -p com.rayneo.venus.pub -c android.intent.category.LAUNCHER 1')
}

const FRONT_APPS = {
  probe: 'am start -n dev.googlemaphud.probe/.ProbeActivity',
  host: 'monkey -p com.rayneo.venus.pub -c android.intent.category.LAUNCHER 1',
  maps: 'monkey -p com.google.android.apps.maps -c android.intent.category.LAUNCHER 1',
}

// ---- the SDK's own dev-server commands (docs: debug-and-push.md) ----
function rapp(args, timeoutMs = 60000) {
  return execFileSync(process.execPath, [RAPP_CLI, ...args], {
    cwd: ROOT, encoding: 'utf8', timeout: timeoutMs, stdio: ['ignore', 'pipe', 'pipe'],
  })
}
/** displayed: true | false | null (unknown), from `rapp ui summarize --target glasses`. */
function glassesDisplay() {
  try {
    const first = rapp(['ui', 'summarize', '--target', 'glasses']).split(/\r?\n/)[0]
    const m = first.match(/displayed=(true|false)/)
    return { displayed: m ? m[1] === 'true' : null, line: first }
  } catch (e) {
    return { displayed: null, line: `summarize failed: ${(e.stderr || e.message).toString().trim().slice(0, 200)}` }
  }
}
function restartRapp() {
  try {
    const out = rapp(['restart']).trim()
    const j = JSON.parse(out.slice(out.indexOf('{')))
    return `${j.ok ? 'ok' : 'failed'} phase=${j.phase ?? '-'} firstFrame=${j.firstFrame ?? '-'}${j.message ? ` ${j.message}` : ''}`
  } catch (e) {
    return `restart failed: ${(e.stderr || e.message).toString().trim().slice(0, 200)}`
  }
}
async function ensureHud() {
  let d = glassesDisplay()
  say(`HUD check: ${d.line}`)
  if (d.displayed === true) return
  // "No connected Host" only means the RayNeo AI app is in the background (e.g. after a P2 run
  // with another app in front), not that the HUD is down. Bring it forward and look again
  // before restarting anything: a restart would take down a working HUD.
  for (let i = 0; d.displayed === null && i < 6; i++) {
    foregroundHost()
    await sleep(5000)
    d = glassesDisplay()
    say(`HUD check (host in front): ${d.line}`)
  }
  if (d.displayed === true) return
  say('HUD not displayed; restarting the rapp')
  await restartWithRetry()
  await sleep(10000)
  d = glassesDisplay()
  say(`HUD check: ${d.line}`)
  if (d.displayed !== true) throw new Error('HUD still not displayed after a restart; are the glasses awake?')
}
function currentTransport() {
  return readFileSync(LINK_CLIENT, 'utf8').match(/export const TRANSPORT: Transport = '(\w+)'/)?.[1]
}
function setTransport(t) {
  const src = readFileSync(LINK_CLIENT, 'utf8')
  writeFileSync(LINK_CLIENT, src.replace(/export const TRANSPORT: Transport = '\w+'/, `export const TRANSPORT: Transport = '${t}'`))
}

// ---- interruptions; restore() undoes whatever is still in effect ----
const pending = { airplane: false, btOff: false, stayOn: null, unplugged: false }
function bluetooth(on) {
  const r = trySh(`svc bluetooth ${on ? 'enable' : 'disable'}`)
  if (r.startsWith('ERROR')) trySh(`cmd bluetooth_manager ${on ? 'enable' : 'disable'}`)
}
function airplane(on) {
  const r = trySh(`cmd connectivity airplane-mode ${on ? 'enable' : 'disable'}`)
  if (r.startsWith('ERROR')) throw new Error(`airplane mode change refused: ${r}`)
}
function restore() {
  if (pending.airplane) { try { airplane(false) } catch {} pending.airplane = false; say('restored: airplane mode off') }
  if (pending.btOff) { bluetooth(true); pending.btOff = false; say('restored: Bluetooth on') }
  if (pending.unplugged) { trySh('dumpsys battery reset'); pending.unplugged = false; say('restored: battery report reset') }
  if (pending.stayOn !== null) { trySh(`settings put global stay_on_while_plugged_in ${pending.stayOn}`); say(`restored: stay_on_while_plugged_in=${pending.stayOn}`); pending.stayOn = null }
}

/** `rapp restart`, retried while the RayNeo AI app is briefly unreachable ("No connected Host"). */
async function restartWithRetry(tries = 3) {
  let r = ''
  for (let i = 0; i < tries; i++) {
    foregroundHost()
    r = restartRapp()
    say(`rapp restart -> ${r}`)
    if (r.startsWith('ok')) return r
    await sleep(10000)
  }
  return r
}

const ackCount = (ctx) => snapshot(pull(ctx.file), ctx.startedAtMs).acks
/** Waits up to `secs` for an ack beyond `base`; returns the seconds it took, or null. */
async function waitForAcks(ctx, base, secs) {
  const t0 = Date.now()
  while (Date.now() - t0 < secs * 1000) {
    await sleep(5000)
    if (ackCount(ctx) > base) return Math.round((Date.now() - t0) / 1000)
  }
  return null
}

/**
 * After an interruption: did updates come back by themselves, and how fast (quickstart P3 step 3)?
 * If not within RECOVERY_WAIT_S, restart the rapp as a manual step and log that separately.
 */
let RECOVERY_WAIT_S = 60 // --recovery-wait
async function checkRecovery(ctx, label, base) {
  const s = await waitForAcks(ctx, base, RECOVERY_WAIT_S)
  if (s !== null) { note(`${label}: updates flowing again ${s} s after the interruption ended, without manual steps`); return }
  note(`${label}: no updates ${RECOVERY_WAIT_S} s after the interruption ended; manual step: rapp restart`)
  const r = await restartWithRetry()
  const base2 = ackCount(ctx)
  const s2 = await waitForAcks(ctx, base2, RECOVERY_WAIT_S)
  note(s2 !== null
    ? `${label}: updates flowing again ${s2} s after the manual rapp restart (${r})`
    : `${label}: still no updates ${RECOVERY_WAIT_S} s after the manual rapp restart (${r})`)
}

async function interrupt(it, ctx) {
  if (it.action === 'home') {
    trySh('input keyevent KEYCODE_HOME')
    note('pressed Home: the probe is in the background')
    return
  }
  if (it.action === 'lock') {
    pending.unplugged = true; trySh('dumpsys battery unplug')
    trySh('input keyevent KEYCODE_SLEEP')
    note('screen off and locked; battery reported as unplugged')
    return
  }
  if (it.action === 'wake') {
    trySh('dumpsys battery reset'); pending.unplugged = false
    trySh('input keyevent KEYCODE_WAKEUP')
    note('screen on; battery report reset (the phone stays locked until the tester unlocks it)')
    return
  }
  if (it.action === 'front') {
    trySh(FRONT_APPS.probe)
    note('brought the probe back to the front')
    return
  }
  if (it.action === 'restart') {
    note('interruption (a): rapp restarted with `rapp restart` (force-stop and reopen)')
    const r = await restartWithRetry()
    if (!r.startsWith('ok')) { note(`interruption (a): restart did not go through (${r})`); return }
    await checkRecovery(ctx, 'interruption (a)', ackCount(ctx))
    return
  }
  if (it.action === 'bt-off') {
    note(`interruption (b, stand-in): phone Bluetooth off for ${it.secs} s`)
    pending.btOff = true; bluetooth(false)
    await sleep(it.secs * 1000)
    bluetooth(true); pending.btOff = false
    note('interruption (b): phone Bluetooth back on')
    await checkRecovery(ctx, 'interruption (b)', ackCount(ctx))
    return
  }
  if (it.action === 'airplane') {
    note(`interruption (c): airplane mode on, Bluetooth and Wi-Fi turned back on, for ${it.secs} s`)
    pending.airplane = true; airplane(true)
    await sleep(2000)
    bluetooth(true); trySh('svc wifi enable')
    await sleep(it.secs * 1000)
    airplane(false); pending.airplane = false
    note('interruption (c): airplane mode off')
    await checkRecovery(ctx, 'interruption (c)', ackCount(ctx))
  }
}

async function main() {
  const o = parseArgs(process.argv.slice(2))
  if (!o.procedure) throw new Error('--procedure is required (P1..P6)')
  if (o['recovery-wait'] !== undefined) {
    RECOVERY_WAIT_S = Number(o['recovery-wait'])
    if (!(RECOVERY_WAIT_S > 0)) throw new Error('--recovery-wait needs a number of seconds')
  }
  const travel = o.travel || 'stationary'
  if (!['stationary', 'walking', 'passenger'].includes(travel)) throw new Error('travel must be stationary, walking or passenger (never driving)')
  const transport = o.transport || 'ws'
  const rate = Number(o.rate || 2)
  const minutes = Number(o.minutes || 10)
  const pollMs = Number(o.poll || 30) * 1000
  const interrupts = parseInterrupts(o.interrupt)
  if (o.front && !FRONT_APPS[o.front]) throw new Error('--front must be probe, host or maps')

  const devices = adb(['devices']).split(/\r?\n/).filter((l) => /\tdevice$/.test(l))
  if (devices.length !== 1) throw new Error(`need exactly one adb device, found ${devices.length}`)

  if (currentTransport() !== transport) {
    say(`switching the rapp transport ${currentTransport()} -> ${transport}; waiting 30 s for the dev server to redeploy`)
    foregroundHost()
    setTransport(transport)
    await sleep(30000)
  }
  // P4 only reads Google Maps notifications on the phone; the glasses play no part.
  const needsHud = !['P4', 'P5'].includes(o.procedure) // P4 captures notifications, P5 records location
  if (needsHud && !o.noDevServer) await ensureHud()

  if (o.stayAwake) {
    pending.stayOn = trySh('settings get global stay_on_while_plugged_in') || '0'
    trySh('settings put global stay_on_while_plugged_in 7')
    trySh('input keyevent KEYCODE_WAKEUP')
  }

  const conditions = readConditions(o)
  if (o.stayAwake) conditions.phoneSettings = [conditions.phoneSettings, 'screen kept on while on USB (stay_on_while_plugged_in)'].filter(Boolean).join('; ')
  say(`conditions: ${JSON.stringify(conditions)}`)

  // Run IDs have minute resolution, so a second run in the same minute would share a log file.
  const status = control({ cmd: 'status' })
  if (!/run=none/.test(status)) throw new Error(`a run is already active (${status}); stop it first`)
  const minuteTaken = () => {
    const d = new Date()
    const p = (n) => String(n).padStart(2, '0')
    const prefix = `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}-${p(d.getHours())}${p(d.getMinutes())}-`
    return listRuns().some((f) => f.startsWith(prefix))
  }
  while (minuteTaken()) { say('a run log already exists for this minute; waiting for the next minute'); await sleep(5000) }

  const startExtras = { cmd: 'start', procedure: o.procedure, transport, rate, travel, ...conditions }
  if (o.p2) startExtras.p2 = o.p2
  if (o.session) startExtras.session = o.session
  if (o['loc-interval']) startExtras.locInterval = Number(o['loc-interval'])
  say(`start -> ${control(startExtras)}`)

  let file
  for (let i = 0; i < 10 && !file; i++) {
    await sleep(500)
    const m = control({ cmd: 'status' }).match(/run=(\S+)/)
    if (m && m[1] !== 'none' && listRuns().includes(`${m[1]}.jsonl`)) file = `${m[1]}.jsonl`
  }
  if (!file) throw new Error('the probe did not report a running run; check the ProbeAdb log line above')
  const startedAtMs = Date.now()
  say(`run log ${file}; running ${minutes} min`)
  if (o.front) {
    trySh(FRONT_APPS[o.front])
    note(`brought ${o.front} to the front`)
  }

  let stopped = false
  const stop = async (outcome, notes) => {
    if (stopped) return
    stopped = true
    restore()
    for (let i = 1; ; i++) {
      try {
        say(`stop -> ${control({ cmd: 'stop', outcome, notes })}`)
        break
      } catch (error) {
        if (i >= 10) throw error
        say(`stop failed (adb unavailable?); retry ${i} of 9 in 30 s`)
        await sleep(30000)
      }
    }
  }
  process.on('SIGINT', async () => { await stop('aborted', 'runner interrupted'); process.exit(130) })

  try {
    const endAt = startedAtMs + minutes * 60000
    let lastDisplayed = true
    let everAcked = false
    let nextPoll = startedAtMs + Math.min(pollMs, 15000)
    while (Date.now() < endAt) {
      // Interrupting a link that never came up measures nothing, so hold interruptions until
      // the glasses have answered (the 90 s guard below ends runs where they never do).
      // Home and front only move the probe between foreground and background, so they never wait.
      const linkAction = (it) => ['restart', 'bt-off', 'airplane'].includes(it.action)
      if (!everAcked && interrupts.some(linkAction)) everAcked = snapshot(pull(file), startedAtMs).acks > 0
      const due = interrupts.find((it) => !it.done && Date.now() - startedAtMs >= it.atMs && (everAcked || !linkAction(it)))
      if (due) { due.done = true; await interrupt(due, { file, startedAtMs }); continue }
      if (Date.now() >= nextPoll) {
        const snap = snapshot(pull(file), startedAtMs)
        const d = glassesDisplay()
        say(`${snap.line} | hud ${d.displayed}`)
        if (d.displayed !== lastDisplayed) {
          note(`glasses display: displayed=${d.displayed} (${d.line.slice(0, 120)})`)
          lastDisplayed = d.displayed
        }
        nextPoll += pollMs
        // Don't spend a whole unattended run on a rapp that isn't there. P2 sends no updates, so
        // there it is the glasses' hello that shows the rapp connected; P4 needs no glasses.
        const heard = o.procedure === 'P2' ? snap.hellos > 0 : snap.acks > 0
        if (needsHud && !heard && Date.now() - startedAtMs > 90000) {
          await stop('blocked', `no ${o.procedure === 'P2' ? 'hello' : 'ack'} from the glasses in the first 90 s; rapp not running?`)
          process.exitCode = 2
          break
        }
      }
      await sleep(1000)
    }
    await stop('completed', o.notes || `unattended run via tools/probe-run.mjs; interruptions: ${interrupts.map((i) => i.label).join(', ') || 'none'}`)
  } catch (e) {
    await stop('aborted', `runner error: ${e.message}`)
    throw e
  }

  await sleep(3000)
  const local = pull(file)
  const text = readFileSync(local, 'utf8')
  if (!text.includes('"rec":"run-end"')) say('WARNING: the pulled log has no run-end record')
  say(`pulled ${local}`)
  const r = spawnSync(process.execPath, [join(ROOT, 'tools', 'analyze-probe.mjs'), local], { encoding: 'utf8' })
  process.stdout.write(r.stdout)
  if (r.stderr) process.stderr.write(r.stderr)
}

main().catch((e) => { restore(); console.error(`probe-run: ${e.message}`); process.exit(1) })
