import { appContext, logger, timers, WebSocket } from 'rapp'
import { BUILD_STAMP } from './buildStamp'

/**
 * HUD side of the phone link (contracts/hud-link.md). The companion app is the server on
 * ws://127.0.0.1:8765/hud; this client connects, says hello, passes messages to the scene,
 * acks applied states and sends commands. Adapted from the Phase 0 probe's linkClient.ts.
 */

export const LINK_URL = 'ws://127.0.0.1:8765/hud'
const BACKOFF_MS = [500, 1000, 2000]

export interface HudLinkCallbacks {
  onConnected(): void
  onDisconnected(): void
  onMessage(message: unknown): void
}

export type HudCommand =
  | { action: 'setUnit'; unit: 'mph' | 'kmh' }
  | { action: 'end'; reason: 'menu' | 'dispose' }
  | { action: 'start' }

export class HudLink {
  private attempt = 0
  private everOpened = false
  private stopped = false
  private ws: WebSocket | null = null
  private open = false

  constructor(private readonly cb: HudLinkCallbacks) {}

  start(): void {
    this.connect()
  }

  stop(): void {
    this.stopped = true
    try { this.ws?.close(1000, 'stop') } catch { /* already closed */ }
  }

  get isOpen(): boolean {
    return this.open
  }

  ack(seq: number, recvMonoMs: number): void {
    this.send({ t: 'ack', seq, recvMonoMs, visible: appContext.isSceneVisible('glasses') })
  }

  sendCmd(cmd: HudCommand): boolean {
    return this.send({ t: 'cmd', ...cmd })
  }

  private connect(): void {
    if (this.stopped) return
    let ws: WebSocket
    try {
      ws = new WebSocket(LINK_URL)
    } catch (error) {
      this.onDown(`construct: ${errorText(error)}`)
      return
    }
    this.ws = ws
    ws.onopen = () => {
      this.open = true
      const reason = this.everOpened ? 'reconnect' : 'open'
      this.everOpened = true
      this.attempt = 0
      this.send({ t: 'hello', proto: 1, build: BUILD_STAMP, leaderType: appContext.leaderType ?? 'unknown', reason })
      this.cb.onConnected()
    }
    ws.onmessage = event => {
      if (typeof event.data !== 'string') return
      try {
        this.cb.onMessage(JSON.parse(event.data))
      } catch {
        void logger.warn('[hud] bad JSON from phone')
      }
    }
    ws.onerror = () => { /* onclose follows */ }
    ws.onclose = () => {
      const wasOpen = this.open
      this.open = false
      this.ws = null
      if (wasOpen) this.cb.onDisconnected()
      this.onDown('closed')
    }
  }

  private onDown(detail: string): void {
    if (this.stopped) return
    const delay = BACKOFF_MS[Math.min(this.attempt, BACKOFF_MS.length - 1)]
    this.attempt += 1
    if (this.attempt === 1 || this.attempt % 30 === 0) void logger.info(`[hud] link down (${detail}), retrying`)
    timers.setTimeout(() => this.connect(), delay)
  }

  private send(message: object): boolean {
    if (!this.open || !this.ws) return false
    try {
      this.ws.send(JSON.stringify(message))
      return true
    } catch {
      return false
    }
  }
}

function errorText(error: unknown): string {
  if (error && typeof error === 'object' && 'code' in error) return String((error as { code: unknown }).code)
  return error instanceof Error ? error.message : String(error)
}
