import { Column, Custom, PathBuilder, Row, Space, Text, UIScene, state, timers, type UI } from 'rapp'
import { LinkClient, type LinkState } from './linkClient'
import { runLocationComparison } from './locationCompare'
import { startVisibilityLog } from './probeLog'

/**
 * Phase 0 HUD probe for RayNeo iO (spec Story 1 and 2; plan.md → Constraints).
 * 540×220 canvas, #44FF66 on black, text ≥ 18 px, content inside the safe area
 * x 16–524 / y 8–212. Fixed content first; live speed once the link is up.
 */
/** Set to true for the one-off SDK location comparison build (research.md R5, quickstart P5). */
const RUN_LOCATION_COMPARISON = false

const GREEN = 0x44ff66
const BLACK = 0x000000
const LINE = 4 // icon line width (guide minimum 2 px)

export class HudProbeScene extends UIScene {
  /** "--" means unavailable (constitution §3.4); 88 is the fixed P1 test value. */
  private readonly speed = state('88')
  private readonly status = state('P0 · link: none · --:--')
  private linkState = 'none'
  private stale = false
  private client: LinkClient | null = null

  protected override onCreate(): void {
    super.onCreate()
    startVisibilityLog()
    this.refreshStatus()
    // Once a minute, so a frozen frame can be told from a live one (research.md R3).
    timers.setInterval(() => this.refreshStatus(), 60_000)
    this.client = new LinkClient({
      onSpeed: speed => this.speed.set(speed === null ? '--' : String(Math.round(speed))),
      onState: (linkState: LinkState) => {
        this.linkState = linkState
        this.refreshStatus()
      },
      onStale: stale => {
        this.stale = stale
        this.refreshStatus()
      },
    })
    this.client.start()
    this.container.registerSceneCleanup(() => this.client?.stop())
    if (RUN_LOCATION_COMPARISON) void runLocationComparison()
  }

  protected override buildContent(): UI {
    return Column({ justify: 'center' }, [
      Row({ align: 'center' }, [
        Column({ justify: 'center' }, [
          Text({ str: this.speed }).style({ width: 300, height: 120, fontSize: 112, textColor: GREEN }),
          Text({ str: 'km/h' }).style({ width: 300, height: 32, fontSize: 28, textColor: GREEN }),
        ]).style({ width: 300, height: 156 }),
        Space(40),
        turnArrow(),
      ]).style({ width: 508, height: 156 }),
      Space(12),
      Text({ str: this.status }).style({ width: 508, height: 28, fontSize: 20, textColor: GREEN }),
    ]).style({ width: 540, height: 220, padding: { left: 16, right: 16, top: 8, bottom: 8 }, background: BLACK })
  }

  private refreshStatus(): void {
    const now = new Date()
    const hh = String(now.getHours()).padStart(2, '0')
    const mm = String(now.getMinutes()).padStart(2, '0')
    const staleMark = this.stale ? ' · STALE' : ''
    this.status.set(`P0 · link: ${this.linkState}${staleMark} · ${hh}:${mm}`)
  }
}

/** Fixed left-turn arrow drawn as strokes (no fills, per the glasses UI guide). */
function turnArrow(): UI {
  return Custom({
    draw: ({ canvas, rect }) => {
      const x = rect?.x ?? 0
      const y = rect?.y ?? 0
      const paint = { color: GREEN, style: 'stroke' as const, strokeWidth: LINE, strokeCap: 'round' as const, strokeJoin: 'round' as const, antiAlias: true }
      // Stem up from the bottom, then left, ending in an arrow head.
      const stem = new PathBuilder()
        .moveTo(x + 120, y + 140)
        .lineTo(x + 120, y + 70)
        .quadTo(x + 120, y + 40, x + 90, y + 40)
        .lineTo(x + 30, y + 40)
        .build()
      const head = new PathBuilder()
        .moveTo(x + 55, y + 15)
        .lineTo(x + 30, y + 40)
        .lineTo(x + 55, y + 65)
        .build()
      canvas.drawPath(paint, stem)
      canvas.drawPath(paint, head)
    },
  }).style({ width: 150, height: 150 })
}
