import { Column, Custom, PathBuilder, Row, Space, Text, UIScene, performance, state, timers, type UI } from 'rapp'
import { HudLink } from './hudLink'
import { applyMessage, createHudState, display, onConnected, onDisconnected, type Display, type HudState } from './hudState'

/**
 * Phase 1 speed HUD (spec FR-014, FR-015, FR-015a, FR-009a; contracts/hud-link.md).
 *
 * 540 × 220 canvas, #44FF66 on black, text ≥ 18 px, no animations (SDK glasses UI guide;
 * constitution §1.4). Speed is the dominant element. Small text markers only (plain Latin text in
 * the guide's Roboto Condensed, no special glyphs, no solid green blocks): phone battery as a
 * stroked phone outline plus "82%" ("LOW" below 20%) top right, SIM / TEST top left.
 * No glasses icon: the SDK gives apps no glasses battery level (research R1).
 *
 * No controls on the HUD (owner decision after check H1, 2026-12-17): the unit is chosen in the
 * phone app only, and sessions end from the phone. The touchpad's double tap is reserved by the
 * RayNeo AI app for its assistant, and single taps on HUD buttons were unreliable. The HUD only
 * shows; it still sends nothing but acks and hello.
 */

const GREEN = 0x44ff66
const BLACK = 0x000000
const RENDER_MS = 250

export class SpeedHudScene extends UIScene {
  private readonly speed = state('--')
  private readonly unit = state('mph')
  private readonly battery = state('')
  private readonly markers = state('')
  private readonly message = state('')

  private hud: HudState = createHudState(performance.now())
  private link: HudLink | null = null
  private last: Display | null = null

  protected override onCreate(): void {
    super.onCreate()
    this.hud = createHudState(performance.now())
    this.link = new HudLink({
      onConnected: () => { onConnected(this.hud, performance.now()); this.render() },
      onDisconnected: () => { onDisconnected(this.hud, performance.now()); this.render() },
      onMessage: message => {
        const now = performance.now()
        const r = applyMessage(this.hud, message, now)
        if (r.ackSeq !== undefined) this.link?.ack(r.ackSeq, now)
        this.render()
      },
    })
    this.link.start()
    timers.setInterval(() => this.render(), RENDER_MS)
    this.container.registerSceneCleanup(() => this.link?.stop())
    this.render()
  }

  protected override buildContent(): UI {
    return Column({ justify: 'center' }, [
        // Top row: SIM / TEST markers left, phone battery right.
        Row({ align: 'center', justify: 'between' }, [
          Text({ str: this.markers, align: 'start' }).style({ width: 200, height: 28, fontSize: 20, textColor: GREEN }),
          Row({ align: 'center', justify: 'end' }, [
            phoneIcon(),
            Space(6),
            Text({ str: this.battery, align: 'start' }).style({ width: 96, height: 28, fontSize: 20, textColor: GREEN }),
          ]).style({ width: 120, height: 28 }),
        ]).style({ width: 508, height: 28 }),
        // Speed and unit, dominant.
        Row({ align: 'end', justify: 'center' }, [
          Text({ str: this.speed, align: 'end' }).style({ width: 300, height: 130, fontSize: 116, textColor: GREEN }),
          Space(12),
          Text({ str: this.unit, align: 'start' }).style({ width: 110, height: 40, fontSize: 32, textColor: GREEN }),
        ]).style({ width: 508, height: 130 }),
        // Message line ("Open the phone app", "Session ended — start on the phone").
        Text({ str: this.message, align: 'center' }).style({ width: 508, height: 30, fontSize: 20, textColor: GREEN }),
      ]).style({ width: 540, height: 220, padding: { left: 16, right: 16, top: 6, bottom: 6 }, background: BLACK })
      // Best-effort exit signal (research R3, tasks T041): the phone ends the session on it only
      // if hardware check H2 shows it isn't also sent on a Bluetooth drop.
      .onDispose(() => { this.link?.sendCmd({ action: 'end', reason: 'dispose' }) })
  }

  // ---- render ----

  private render(): void {
    const d = display(this.hud, performance.now())
    if (this.last && sameDisplay(this.last, d)) return
    this.last = d
    this.speed.set(d.speedText)
    this.unit.set(d.view === 'running' || d.view === 'connecting' ? d.unitText : '')
    // Low battery adds "LOW" as text; it never covers the speed (spec Edge Cases).
    this.battery.set(d.phoneBattery === null ? '--' : `${d.phoneBattery}${d.phoneLow ? ' LOW' : ''}`)
    this.markers.set([d.sim ? 'SIM' : '', d.test ? 'TEST' : ''].filter(Boolean).join(' '))
    this.message.set(d.message ?? '')
  }
}

/** Phone outline, 14 × 24, 2 px strokes, no fill (SDK glasses UI guide: icons ≥ 2 px lines). */
function phoneIcon(): UI {
  return Custom({
    draw: ({ canvas, rect }) => {
      const x = (rect?.x ?? 0) + 1
      const y = (rect?.y ?? 0) + 1
      const paint = { color: GREEN, style: 'stroke' as const, strokeWidth: 2, strokeCap: 'round' as const, strokeJoin: 'round' as const, antiAlias: true }
      const body = new PathBuilder()
        .moveTo(x + 3, y)
        .lineTo(x + 11, y)
        .quadTo(x + 14, y, x + 14, y + 3)
        .lineTo(x + 14, y + 21)
        .quadTo(x + 14, y + 24, x + 11, y + 24)
        .lineTo(x + 3, y + 24)
        .quadTo(x, y + 24, x, y + 21)
        .lineTo(x, y + 3)
        .quadTo(x, y, x + 3, y)
        .build()
      const button = new PathBuilder().moveTo(x + 5, y + 20).lineTo(x + 9, y + 20).build()
      canvas.drawPath(paint, body)
      canvas.drawPath(paint, button)
    },
  }).style({ width: 18, height: 28 })
}

function sameDisplay(a: Display, b: Display): boolean {
  return a.view === b.view && a.speedText === b.speedText && a.unitText === b.unitText &&
    a.phoneBattery === b.phoneBattery && a.phoneLow === b.phoneLow && a.glassesBattery === b.glassesBattery &&
    a.glassesLow === b.glassesLow && a.sim === b.sim && a.test === b.test && a.message === b.message
}
