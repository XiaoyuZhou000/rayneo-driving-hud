import { appContext, logger, performance } from 'rapp'
import { BUILD_STAMP } from './buildStamp'

/**
 * Visibility and lifecycle events for the phone log (contracts/link-protocol.md → event).
 * Events are queued until the link client drains them, and always written to the SDK logger,
 * so persistence tests (spec Story 1) still have evidence when no link is up.
 */
export type ProbeEvent = { t: 'event'; kind: string; atMonoMs: number } & Record<string, unknown>

const MAX_QUEUE = 200
const queue: ProbeEvent[] = []
let started = false

export function record(kind: string, fields: Record<string, unknown> = {}): void {
  const event: ProbeEvent = { t: 'event', kind, atMonoMs: performance.now(), ...fields }
  queue.push(event)
  if (queue.length > MAX_QUEUE) queue.shift()
  void logger.info(`[probe] ${JSON.stringify(event)}`)
}

/** Removes and returns all queued events. */
export function drain(): ProbeEvent[] {
  return queue.splice(0, queue.length)
}

/** Fields for the `hello` event; leaderType feeds data-model.md TestConditions.leaderType. */
export function helloFields(): Record<string, unknown> {
  return {
    leaderType: appContext.leaderType ?? 'unknown',
    glassesVisible: appContext.isSceneVisible('glasses'),
    sdkVersion: '@rayneo/rapp-pack 1.0.0',
    appVersion: '0.1.0+1',
    build: BUILD_STAMP,
  }
}

export function startVisibilityLog(): void {
  if (started) return
  started = true
  record('start', helloFields())
  record('visibility', { target: 'glasses', visible: appContext.isSceneVisible('glasses'), initial: true })
  appContext.onSceneVisibilityChanged(({ target, visible }) => {
    record('visibility', { target, visible })
  })
}
