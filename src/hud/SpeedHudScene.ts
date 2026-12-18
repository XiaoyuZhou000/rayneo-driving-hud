import { Column, Custom, PathBuilder, Row, Space, Text, UIScene, performance, state, timers, type UI } from 'rapp'
import { HudLink } from './hudLink'
import { applyMessage, createHudState, display, onConnected, onDisconnected, type Display, type HudState } from './hudState'
import { ArrowModel, drawManeuver } from './maneuverArrows'

/**
 * Phase 2 HUD (spec FR-005, FR-010–FR-018; contracts/hud-link-v1.1.md; research R9).
 *
 * 540 × 220 canvas, #44FF66 on black, text ≥ 18 px, strokes ≥ 2 px, no fills, no animations, no
 * controls (Phase 1 decision). The phone decides the view; this scene only draws it.
 *
 * - Top line (every view except Standby): time and SIM/TEST on the left, 8-point direction in the
 *   middle, phone icon and battery on the right.
 * - Basic: speed large across the full width, unit under it.
 * - Navigation / Arrived: speed on the left and the maneuver arrow with its distance on the right,
 *   at the same size (owner decision); exit number by the arrow; bottom line with distance left
 *   and ETA, or "Arrived".
 * - Standby / unreachable: a short message, no driving information.
 *
 * Layout switches by changing state-bound widths and texts, as the SDK template does; nodes are
 * never added or removed (only proven methods are used on this Host).
 */

const GREEN = 0x44ff66
const BLACK = 0x000000
const RENDER_MS = 250
const FULL = 508
const HALF = 254
const ARROW = 88
const EXIT_W = 70
/**
 * Hidden guide parts shrink to this size, never to 0: on this Host a 0 × 0 node (Custom above all)
 * fails the first draw with NativeMicroCommandSink status=-4 and leaves the HUD blank.
 */
const HIDDEN = 2

export class SpeedHudScene extends UIScene {
  private readonly timeLine = state('')
  private readonly heading = state('')
  private readonly battery = state('')
  private readonly speed = state('--')
  private readonly unit = state('mph')
  private readonly speedWidth = state(FULL - HIDDEN)
  private readonly speedSize = state(108)
  private readonly guideWidth = state(HIDDEN)
  private readonly arrowSize = state(HIDDEN)
  private readonly exitWidth = state(HIDDEN)
  private readonly arrow = state(new ArrowModel())
  private readonly next = state('')
  private readonly exit = state('')
  private readonly bottom = state('')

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
      // Top line: time and markers | direction | phone battery.
      Row({ align: 'center', justify: 'between' }, [
        Text({ str: this.timeLine, align: 'start' }).style({ width: 200, height: 26, fontSize: 20, textColor: GREEN }),
        Text({ str: this.heading, align: 'center' }).style({ width: 96, height: 26, fontSize: 20, textColor: GREEN }),
        Row({ align: 'center', justify: 'end' }, [
          phoneIcon(),
          Space(6),
          Text({ str: this.battery, align: 'start' }).style({ width: 96, height: 26, fontSize: 20, textColor: GREEN }),
        ]).style({ width: 120, height: 26 }),
      ]).style({ width: FULL, height: 26 }),
      // Body: speed column | guide column (2 px wide outside navigation, never 0).
      Row({ align: 'center', justify: 'start' }, [
        Column({ align: 'center', justify: 'center' }, [
          Text({ str: this.speed, align: 'center' }).style({ width: this.speedWidth, height: 112, fontSize: this.speedSize, textColor: GREEN }),
          Text({ str: this.unit, align: 'center' }).style({ width: this.speedWidth, height: 30, fontSize: 24, textColor: GREEN }),
        ]).style({ width: this.speedWidth, height: 150 }),
        Column({ align: 'center', justify: 'center' }, [
          Row({ align: 'center', justify: 'center' }, [
            Custom({
              bind: this.arrow,
              draw: ({ context, canvas, rect }) => {
                if (!rect || rect.width < 8) return
                drawManeuver(canvas, rect.x + 2, rect.y + 2, Math.min(rect.width, rect.height) - 4, context.action)
              },
            }).style({ width: this.arrowSize, height: this.arrowSize }),
            Text({ str: this.exit, align: 'start' }).style({ width: this.exitWidth, height: 26, fontSize: 20, textColor: GREEN }),
          ]).style({ width: this.guideWidth, height: ARROW + 4 }),
          Text({ str: this.next, align: 'center' }).style({ width: this.guideWidth, height: 48, fontSize: 40, textColor: GREEN }),
        ]).style({ width: this.guideWidth, height: 150 }),
      ]).style({ width: FULL, height: 150 }),
      // Bottom line: distance left and ETA, or a message.
      Text({ str: this.bottom, align: 'center' }).style({ width: FULL, height: 26, fontSize: 20, textColor: GREEN }),
    ]).style({ width: 540, height: 220, padding: { left: 16, right: 16, top: 6, bottom: 6 }, background: BLACK })
  }

  // ---- render ----

  private render(): void {
    const d = display(this.hud, performance.now())
    if (this.last && sameDisplay(this.last, d)) return
    this.last = d
    const quiet = d.view === 'standby' || d.view === 'unreachable'
    const guide = d.view === 'navigation' || d.view === 'arrived'

    this.timeLine.set(quiet ? '' : [d.timeText ?? '', d.sim ? 'SIM' : '', d.test ? 'TEST' : ''].filter(Boolean).join('  '))
    this.heading.set(quiet ? '' : d.headingText)
    this.battery.set(quiet ? '' : d.phoneBattery === null ? '--' : `${d.phoneBattery}${d.phoneLow ? ' LOW' : ''}`)

    this.speed.set(quiet ? '' : d.speedText)
    this.unit.set(quiet ? '' : d.unitText)
    this.speedWidth.set(guide ? HALF : FULL - HIDDEN)
    this.speedSize.set(guide ? 80 : 108)
    this.guideWidth.set(guide ? HALF : HIDDEN)
    this.arrowSize.set(guide ? ARROW : HIDDEN)
    this.exitWidth.set(guide ? EXIT_W : HIDDEN)

    const nav = d.nav
    this.arrow.update(draft => { draft.action = guide && nav?.action ? nav.action : '' })
    this.next.set(d.view === 'navigation' ? (nav?.next ?? '') : '')
    this.exit.set(guide && nav?.exit ? `Exit ${nav.exit}` : '')

    if (quiet || d.view === 'arrived') this.bottom.set(d.message ?? '')
    else if (d.view === 'navigation') this.bottom.set([nav?.left ?? '', nav?.eta ? `ETA ${nav.eta}` : ''].filter(Boolean).join('   ·   '))
    else this.bottom.set('')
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
  }).style({ width: 18, height: 26 })
}

function sameDisplay(a: Display, b: Display): boolean {
  return a.view === b.view && a.speedText === b.speedText && a.unitText === b.unitText &&
    a.timeText === b.timeText && a.headingText === b.headingText &&
    a.phoneBattery === b.phoneBattery && a.phoneLow === b.phoneLow &&
    a.sim === b.sim && a.test === b.test && a.message === b.message &&
    JSON.stringify(a.nav) === JSON.stringify(b.nav)
}
