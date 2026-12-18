import { appContext, fetch, http, performance, timers, WebSocket, webSocketTrust } from 'rapp'
import { drain, helloFields, record } from './probeLog'

/**
 * Glasses-side client of the probe link (contracts/link-protocol.md).
 * The phone probe is the server; this client connects, shows updates and acknowledges them.
 */

// ---- Test settings: change these before building for a given run ----------------------------
/** Transport under test: 'ws' | 'wss' | 'sse' | 'poll' (research.md R2). */
export const TRANSPORT: Transport = 'ws'
/**
 * Hosts tried in order (research.md R1). Add the phone's LAN or hotspot IPv4 here AND to
 * manifest.json networkHosts (exact address, no port) before a LAN-address test.
 */
export const HOSTS: string[] = ['127.0.0.1']
/** SHA-256 fingerprint shown in the phone probe, for 'wss' only. */
export const WSS_FINGERPRINT = ''
// -----------------------------------------------------------------------------------------------

export type Transport = 'ws' | 'wss' | 'sse' | 'poll'
export type LinkState = 'connecting' | 'open' | 'down'

const PORTS = { ws: 8765, wss: 8766, http: 8780 } as const
const BACKOFF_MS = [500, 1000, 2000]
const STALE_AFTER_MS = 3000
const POLL_MS = 250

export interface LinkCallbacks {
  onSpeed(speedKmh: number | null): void
  onState(state: LinkState, detail: string): void
  onStale(stale: boolean): void
}

interface UpdateMessage {
  t: 'update'
  run: string
  seq: number
  speedKmh: number | null
}

function isUpdate(value: unknown): value is UpdateMessage {
  const m = value as Partial<UpdateMessage> | null
  return !!m && m.t === 'update' && typeof m.seq === 'number' && 'speedKmh' in m
}

export class LinkClient {
  private lastSeq = 0
  private lastRun = ''
  private lastUpdateMono = 0
  private attempt = 0
  private hostIndex = 0
  private downSinceMono = 0
  private stale = false
  private stopped = false
  private sendRaw: ((text: string) => void) | null = null
  private closeCurrent: (() => void) | null = null

  constructor(private readonly cb: LinkCallbacks) {}

  start(): void {
    timers.setInterval(() => this.checkStale(), 500)
    this.connect()
  }

  stop(): void {
    this.stopped = true
    this.closeCurrent?.()
  }

  private get host(): string {
    return HOSTS[this.hostIndex % HOSTS.length]
  }

  private connect(): void {
    if (this.stopped) return
    this.cb.onState('connecting', `${TRANSPORT}://${this.host}`)
    switch (TRANSPORT) {
      case 'ws':
      case 'wss':
        void this.connectWebSocket(TRANSPORT)
        break
      case 'sse':
        this.connectSse()
        break
      case 'poll':
        this.connectPoll()
        break
    }
  }

  private async connectWebSocket(kind: 'ws' | 'wss'): Promise<void> {
    const url = `${kind}://${this.host}:${kind === 'ws' ? PORTS.ws : PORTS.wss}/link`
    if (kind === 'wss' && WSS_FINGERPRINT) {
      try {
        await webSocketTrust.authorize({ url, certificateSha256: WSS_FINGERPRINT })
      } catch (error) {
        this.onDown(`trust: ${errorCode(error)}`)
        return
      }
    }
    let ws: WebSocket
    try {
      ws = new WebSocket(url)
    } catch (error) {
      this.onDown(`construct: ${errorCode(error)}`)
      return
    }
    let opened = false
    ws.onopen = () => {
      opened = true
      this.sendRaw = text => ws.send(text)
      this.onOpen()
    }
    ws.onmessage = event => {
      if (typeof event.data === 'string') this.handleText(event.data)
    }
    ws.onerror = () => record('linkError', { code: 'ws-error', transport: kind })
    ws.onclose = event => {
      this.sendRaw = null
      this.onDown(`close ${event.code}${opened ? '' : ' (never opened)'}`)
    }
    this.closeCurrent = () => ws.close(1000, 'stop')
  }

  private connectSse(): void {
    const base = `http://${this.host}:${PORTS.http}`
    const task = http.openSse({ url: `${base}/sse` })
    let opened = false
    this.sendRaw = text => void this.post(base, text)
    const offEvent = task.onEvent(event => {
      if (!opened) {
        opened = true
        this.onOpen()
      }
      if (event.event === 'update') this.handleText(event.data)
    })
    const offError = task.onError(error => {
      record('linkError', { code: error.code, transport: 'sse' })
      finish(`error ${error.code}`)
    })
    const offEnd = task.onEnd(() => finish('end'))
    const finish = (detail: string) => {
      offEvent(); offError(); offEnd()
      this.sendRaw = null
      this.onDown(detail)
    }
    // The server sends a comment line on open; treat the first event or 2 s without error as open.
    timers.setTimeout(() => {
      if (!opened && this.sendRaw) {
        opened = true
        this.onOpen()
      }
    }, 2000)
    this.closeCurrent = () => void task.close()
  }

  private connectPoll(): void {
    const base = `http://${this.host}:${PORTS.http}`
    let active = true
    let opened = false
    this.sendRaw = text => void this.post(base, text)
    const loop = async (): Promise<void> => {
      while (active && !this.stopped) {
        try {
          const response = await fetch(`${base}/latest?after=${this.lastSeq}`)
          if (!opened) {
            opened = true
            this.onOpen()
          }
          if (response.status === 200) this.handleText(await response.text())
        } catch (error) {
          active = false
          this.sendRaw = null
          this.onDown(`poll: ${errorCode(error)}`)
          return
        }
        await timers.promises.setTimeout(POLL_MS)
      }
    }
    void loop()
    this.closeCurrent = () => { active = false }
  }

  private async post(base: string, text: string): Promise<void> {
    try {
      await fetch(`${base}/ack`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: text })
    } catch (error) {
      record('linkError', { code: errorCode(error), transport: TRANSPORT, during: 'ack' })
    }
  }

  private onOpen(): void {
    const outageMs = this.downSinceMono ? performance.now() - this.downSinceMono : 0
    if (this.attempt > 0) record('reconnect', { attempts: this.attempt, outageMs, transport: TRANSPORT })
    this.attempt = 0
    this.downSinceMono = 0
    this.cb.onState('open', `${TRANSPORT}://${this.host}`)
    this.send({ t: 'event', kind: 'hello', atMonoMs: performance.now(), transport: TRANSPORT, host: this.host, ...helloFields() })
    for (const event of drain()) this.send(event)
  }

  private onDown(detail: string): void {
    if (this.stopped) return
    if (!this.downSinceMono) this.downSinceMono = performance.now()
    record('linkError', { code: 'down', detail, transport: TRANSPORT, host: this.host })
    this.cb.onState('down', detail)
    const delay = BACKOFF_MS[Math.min(this.attempt, BACKOFF_MS.length - 1)]
    this.attempt += 1
    // Alternate hosts after each failed attempt when more than one is configured.
    if (HOSTS.length > 1) this.hostIndex += 1
    timers.setTimeout(() => this.connect(), delay)
  }

  private handleText(text: string): void {
    const recvMonoMs = performance.now()
    let message: unknown
    try {
      message = JSON.parse(text)
    } catch {
      record('linkError', { code: 'bad-json', transport: TRANSPORT })
      return
    }
    if (!isUpdate(message)) return
    // A new run restarts seq at 1; within a run, ignore anything not newer than what is shown.
    if (message.run !== this.lastRun) {
      this.lastRun = message.run
      this.lastSeq = 0
    }
    if (message.seq <= this.lastSeq) return
    this.lastSeq = message.seq
    this.lastUpdateMono = recvMonoMs
    this.cb.onSpeed(typeof message.speedKmh === 'number' ? message.speedKmh : null)
    if (this.stale) {
      this.stale = false
      this.cb.onStale(false)
    }
    const appliedMonoMs = performance.now()
    this.send({
      t: 'ack',
      run: message.run,
      seq: message.seq,
      recvMonoMs,
      appliedMonoMs,
      visible: appContext.isSceneVisible('glasses'),
    })
  }

  private checkStale(): void {
    if (!this.lastUpdateMono || this.stale) return
    if (performance.now() - this.lastUpdateMono > STALE_AFTER_MS) {
      this.stale = true
      this.cb.onStale(true)
    }
  }

  private send(message: object): void {
    if (!this.sendRaw) return
    try {
      this.sendRaw(JSON.stringify(message))
    } catch (error) {
      record('linkError', { code: errorCode(error), transport: TRANSPORT, during: 'send' })
    }
  }
}

function errorCode(error: unknown): string {
  if (error && typeof error === 'object' && 'code' in error) return String((error as { code: unknown }).code)
  return error instanceof Error ? error.message : String(error)
}
