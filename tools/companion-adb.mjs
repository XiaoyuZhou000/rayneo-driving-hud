#!/usr/bin/env node
// Drives the Phase 1 companion's debug adb commands for hardware validation (tasks T046;
// quickstart). The Phase 0 runner, tools/probe-run.mjs, is left unchanged so Phase 0 procedures
// still work.
//
//   node tools/companion-adb.mjs status
//   node tools/companion-adb.mjs session-start | session-end
//   node tools/companion-adb.mjs test-mode on|off
//   node tools/companion-adb.mjs unit mph|kmh
//   node tools/companion-adb.mjs distance-unit next|left imperial|metric   (HUD distances, one per item)
//   node tools/companion-adb.mjs travel "passenger" --separate-driver
//   node tools/companion-adb.mjs mock-start <route> [speedKmh] [holdS]   (debug build, simulated drive)
//   node tools/companion-adb.mjs mock-stop
//   node tools/companion-adb.mjs pull            (copies test logs into probe-data/phase1/)
//
// Uses ANDROID_ADB_SERVER_PORT and ANDROID_SERIAL from the environment, like adb itself.
// Commands go through AdbControlActivity, which only the adb shell may start (DUMP permission).
import { spawnSync } from 'node:child_process'
import { mkdirSync } from 'node:fs'

const PKG = 'dev.googlemaphud.companion'
const ACTIVITY = `${PKG}/.debug.AdbControlActivity`
const LOG_DIR = `/sdcard/Android/data/${PKG}/files/testlogs`
const OUT_DIR = 'probe-data/phase1'
const ICON_OUT = 'probe-data/icons-new'

function adb(args, { quiet = false } = {}) {
  const r = spawnSync('adb', args, { encoding: 'utf8', env: { ...process.env, MSYS_NO_PATHCONV: '1' } })
  if (r.status !== 0 && !quiet) throw new Error(`adb ${args.join(' ')} failed: ${(r.stderr || r.stdout).trim()}`)
  return (r.stdout || '').trim()
}

function sleep(ms) {
  Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, ms)
}

/** Sends one command and returns the line AdbControlActivity logs under the tag HudAdb. */
function command(cmd, extras = []) {
  adb(['logcat', '-c'], { quiet: true })
  adb(['shell', 'am', 'start', '-n', ACTIVITY, '--es', 'cmd', cmd, ...extras])
  for (let i = 0; i < 20; i++) {
    sleep(250)
    const line = adb(['logcat', '-d', '-s', 'HudAdb:I'], { quiet: true }).split('\n').filter((l) => l.includes('HudAdb')).pop()
    if (line) return line.replace(/^.*HudAdb\s*:\s*/, '')
  }
  return '(no reply within 5 s)'
}

function pull() {
  mkdirSync(OUT_DIR, { recursive: true })
  const files = adb(['shell', 'ls', LOG_DIR], { quiet: true }).split(/\s+/).filter((f) => f.endsWith('.jsonl'))
  for (const f of files) adb(['pull', `${LOG_DIR}/${f}`, `${OUT_DIR}/${f}`], { quiet: true })
  // Unknown maneuver icons saved in test mode (plain arrows; label them with tools/icons.mjs).
  mkdirSync(ICON_OUT, { recursive: true })
  const icons = adb(['shell', 'ls', `${LOG_DIR}/icons`], { quiet: true }).split(/\s+/).filter((f) => /^[0-9a-f]{64}\.png$/.test(f))
  for (const f of icons) adb(['pull', `${LOG_DIR}/icons/${f}`, `${ICON_OUT}/${f}`], { quiet: true })
  return `pulled ${files.length} log(s) into ${OUT_DIR}/ and ${icons.length} unknown icon(s) into ${ICON_OUT}/ (git-ignored)`
}

const [cmd, ...rest] = process.argv.slice(2)
let out
switch (cmd) {
  case 'status':
  case 'session-start':
  case 'session-end':
  case 'mock-stop':
    out = command(cmd)
    break
  case 'test-mode':
  case 'unit':
    out = command(cmd, ['--es', 'value', rest[0] ?? ''])
    break
  case 'distance-unit':
    out = command('distance-unit', ['--es', 'item', rest[0] ?? '', '--es', 'value', rest[1] ?? ''])
    break
  case 'travel':
    out = command('travel', ['--es', 'value', rest[0] ?? 'stationary', '--ez', 'separateDriver', String(rest.includes('--separate-driver'))])
    break
  case 'mock-start':
    out = command('mock-start', ['--es', 'route', rest[0] ?? '', '--ei', 'speedKmh', rest[1] ?? '40', '--ei', 'holdS', rest[2] ?? '10'])
    break
  case 'pull':
    out = pull()
    break
  default:
    out = 'usage: node tools/companion-adb.mjs status | session-start | session-end | test-mode on|off | unit mph|kmh | distance-unit next|left imperial|metric | travel <mode> [--separate-driver] | mock-start <route> [kmh] [holdS] | mock-stop | pull'
}
console.log(out)
