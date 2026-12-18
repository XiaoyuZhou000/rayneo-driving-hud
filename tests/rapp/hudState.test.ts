// node --test tests/rapp/  (contracts/hud-link.md → HUD-side rules; tasks T012)
import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  applyMessage,
  createHudState,
  display,
  onConnected,
  onDisconnected,
  STALE_AFTER_MS,
  UNREACHABLE_AFTER_MS,
} from '../../src/hud/hudState.ts'

function stateMsg(seq: number, value: number | null, extra: Record<string, unknown> = {}) {
  return {
    t: 'state',
    seq,
    sessionId: 's1',
    speed: { value, unit: 'mph' },
    simulated: false,
    testMode: false,
    battery: { phonePct: 82, glassesPct: null },
    sentMonoMs: 1,
    fixAgeMs: 100,
    ...extra,
  }
}

function running(now = 0) {
  const s = createHudState(now)
  onConnected(s, now)
  return s
}

test('a state message updates the display and asks for an ack', () => {
  const s = running()
  const r = applyMessage(s, stateMsg(1, 37), 10)
  assert.deepEqual(r, { ackSeq: 1 })
  const d = display(s, 10)
  assert.equal(d.view, 'running')
  assert.equal(d.speedText, '37')
  assert.equal(d.unitText, 'mph')
})

test('older or repeated seq is ignored', () => {
  const s = running()
  applyMessage(s, stateMsg(5, 40), 10)
  assert.equal(applyMessage(s, stateMsg(5, 41), 20).ackSeq, undefined)
  assert.equal(applyMessage(s, stateMsg(4, 42), 30).ackSeq, undefined)
  assert.equal(display(s, 30).speedText, '40')
})

test('seq restarts with each new connection', () => {
  const s = running()
  applyMessage(s, stateMsg(9, 40), 10)
  onDisconnected(s, 20)
  onConnected(s, 30)
  assert.equal(applyMessage(s, stateMsg(1, 12), 40).ackSeq, 1)
  assert.equal(display(s, 40).speedText, '12')
})

test('a new session id restarts seq on the same connection', () => {
  const s = running()
  applyMessage(s, stateMsg(40, 30), 10)
  assert.equal(applyMessage(s, stateMsg(1, 31, { sessionId: 's2' }), 20).ackSeq, 1)
  assert.equal(display(s, 20).speedText, '31')
})

test('null speed shows --, zero shows 0', () => {
  const s = running()
  applyMessage(s, stateMsg(1, null), 10)
  assert.equal(display(s, 10).speedText, '--')
  applyMessage(s, stateMsg(2, 0), 20)
  assert.equal(display(s, 20).speedText, '0')
})

test('no state for more than 3 s shows -- (FR-012)', () => {
  const s = running()
  applyMessage(s, stateMsg(1, 55), 1000)
  assert.equal(display(s, 1000 + STALE_AFTER_MS).speedText, '55')
  assert.equal(display(s, 1000 + STALE_AFTER_MS + 1).speedText, '--')
  applyMessage(s, stateMsg(2, 56), 1000 + STALE_AFTER_MS + 500)
  assert.equal(display(s, 1000 + STALE_AFTER_MS + 500).speedText, '56')
})

test('unit labels', () => {
  const s = running()
  applyMessage(s, stateMsg(1, 90, { speed: { value: 90, unit: 'kmh' } }), 10)
  assert.equal(display(s, 10).unitText, 'km/h')
  applyMessage(s, stateMsg(2, 56), 20)
  assert.equal(display(s, 20).unitText, 'mph')
})

test('battery marker hidden when unknown, low style below 20', () => {
  const s = running()
  applyMessage(s, stateMsg(1, 10, { battery: { phonePct: null, glassesPct: null } }), 10)
  assert.equal(display(s, 10).phoneBattery, null)
  applyMessage(s, stateMsg(2, 10, { battery: { phonePct: 19, glassesPct: null } }), 20)
  let d = display(s, 20)
  assert.equal(d.phoneBattery, '19%')
  assert.equal(d.phoneLow, true)
  applyMessage(s, stateMsg(3, 10, { battery: { phonePct: 20, glassesPct: 64 } }), 30)
  d = display(s, 30)
  assert.equal(d.phoneLow, false)
  assert.equal(d.glassesBattery, '64%')
})

test('SIM and TEST markers', () => {
  const s = running()
  applyMessage(s, stateMsg(1, 30, { simulated: true, testMode: true }), 10)
  const d = display(s, 10)
  assert.equal(d.sim, true)
  assert.equal(d.test, true)
})

test('session ended switches to the ended view; a new state resumes', () => {
  const s = running()
  applyMessage(s, stateMsg(1, 30), 10)
  assert.equal(applyMessage(s, { t: 'session', state: 'ended', endedBy: 'phone' }, 20).ackSeq, undefined)
  const d = display(s, 20)
  assert.equal(d.view, 'ended')
  assert.match(d.message ?? '', /Session ended/)
  // No staleness in the ended view.
  assert.equal(display(s, 20 + 10_000).view, 'ended')
  applyMessage(s, stateMsg(2, 31), 30)
  assert.equal(display(s, 30).view, 'running')
})

test('no connection within 5 s of opening shows "Open the phone app"', () => {
  const s = createHudState(0)
  assert.equal(display(s, UNREACHABLE_AFTER_MS - 1).view, 'connecting')
  assert.equal(display(s, UNREACHABLE_AFTER_MS - 1).speedText, '--')
  const d = display(s, UNREACHABLE_AFTER_MS)
  assert.equal(d.view, 'unreachable')
  assert.match(d.message ?? '', /Open the phone app/)
})

test('losing the phone shows -- at once and the unreachable view after 5 s', () => {
  const s = running(0)
  applyMessage(s, stateMsg(1, 44), 100)
  onDisconnected(s, 200)
  assert.equal(display(s, 300).speedText, '--')
  assert.equal(display(s, 200 + UNREACHABLE_AFTER_MS).view, 'unreachable')
  onConnected(s, 6000)
  assert.equal(display(s, 6000).view, 'running')
})

test('invalid messages are ignored', () => {
  const s = running()
  assert.equal(applyMessage(s, { t: 'state', seq: 'x' }, 10).ackSeq, undefined)
  assert.equal(applyMessage(s, null, 10).ackSeq, undefined)
  assert.equal(applyMessage(s, { t: 'nope' }, 10).ackSeq, undefined)
  assert.equal(display(s, 10).speedText, '--')
})
