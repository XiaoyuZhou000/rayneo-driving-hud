import { PathBuilder, State } from 'rapp'
import type { Canvas } from 'rapp'

/**
 * Maneuver arrows for the Navigation view (Phase 2 data-model ManeuverId; research R9; spec FR-010a).
 *
 * Every arrow is stroked (4 px, no fill), as the SDK glasses UI guide asks, and drawn inside a square
 * box. `unknown` draws a neutral diamond, never a guessed arrow. An empty action draws nothing.
 */

const GREEN = 0x44ff66
const LINE = 4
const HEAD = 0.2 // arrow-head length as a share of the box
const HEAD_ANGLE = (35 * Math.PI) / 180

/** Bound model for the arrow's `Custom` node (API_REFERENCE → Custom, `@State`). */
@State
export class ArrowModel {
  action = ''
}

type Pt = [number, number]

function paint() {
  return { color: GREEN, style: 'stroke' as const, strokeWidth: LINE, strokeCap: 'round' as const, strokeJoin: 'round' as const, antiAlias: true }
}

function line(canvas: Canvas, pts: Pt[]): void {
  if (pts.length < 2) return
  const b = new PathBuilder().moveTo(pts[0][0], pts[0][1])
  for (let i = 1; i < pts.length; i++) b.lineTo(pts[i][0], pts[i][1])
  canvas.drawPath(paint(), b.build())
}

/** Arrow head at `tip`, pointing along the direction from `from` to `tip`. */
function head(canvas: Canvas, from: Pt, tip: Pt, s: number): void {
  const a = Math.atan2(tip[1] - from[1], tip[0] - from[0])
  const len = s * HEAD
  const l: Pt = [tip[0] - len * Math.cos(a - HEAD_ANGLE), tip[1] - len * Math.sin(a - HEAD_ANGLE)]
  const r: Pt = [tip[0] - len * Math.cos(a + HEAD_ANGLE), tip[1] - len * Math.sin(a + HEAD_ANGLE)]
  line(canvas, [l, tip, r])
}

function arrow(canvas: Canvas, pts: Pt[], s: number): void {
  line(canvas, pts)
  head(canvas, pts[pts.length - 2], pts[pts.length - 1], s)
}

/** Draws `action` in the box at (x, y) with side `s`. */
export function drawManeuver(canvas: Canvas, x: number, y: number, s: number, action: string): void {
  if (!action) return
  const P = (fx: number, fy: number): Pt => [x + fx * s, y + fy * s]
  const mirror = action.endsWith('-left') ? -1 : 1
  const M = (fx: number, fy: number): Pt => P(0.5 + mirror * (fx - 0.5), fy)
  switch (action) {
    case 'straight':
      arrow(canvas, [P(0.5, 0.95), P(0.5, 0.08)], s)
      return
    case 'turn-left':
    case 'turn-right':
      arrow(canvas, [M(0.35, 0.95), M(0.35, 0.45), M(0.9, 0.45)], s)
      return
    case 'slight-left':
    case 'slight-right':
      arrow(canvas, [M(0.4, 0.95), M(0.4, 0.55), M(0.82, 0.12)], s)
      return
    case 'sharp-left':
    case 'sharp-right':
      arrow(canvas, [M(0.3, 0.95), M(0.3, 0.2), M(0.85, 0.8)], s)
      return
    case 'uturn-left':
    case 'uturn-right': {
      // Up, over the top, and back down.
      const b = new PathBuilder()
      const [ax, ay] = M(0.25, 0.95)
      const [bx, by] = M(0.25, 0.35)
      const [cx, cy] = M(0.5, 0.08)
      const [dx, dy] = M(0.75, 0.35)
      b.moveTo(ax, ay).lineTo(bx, by).quadTo(bx, cy, cx, cy).quadTo(dx, cy, dx, dy)
      canvas.drawPath(paint(), b.build())
      const tip = M(0.75, 0.75)
      line(canvas, [M(0.75, 0.35), tip])
      head(canvas, M(0.75, 0.35), tip, s)
      return
    }
    case 'keep-left':
    case 'keep-right':
      line(canvas, [M(0.25, 0.95), M(0.25, 0.08)]) // the road continuing
      arrow(canvas, [M(0.5, 0.95), M(0.5, 0.6), M(0.78, 0.12)], s)
      return
    case 'merge':
      line(canvas, [P(0.2, 0.95), P(0.5, 0.5)])
      arrow(canvas, [P(0.8, 0.95), P(0.5, 0.5), P(0.5, 0.08)], s)
      return
    case 'exit-left':
    case 'exit-right':
      line(canvas, [M(0.35, 0.95), M(0.35, 0.08)]) // the highway
      arrow(canvas, [M(0.35, 0.65), M(0.85, 0.2)], s)
      return
    case 'roundabout-left':
    case 'roundabout-straight':
    case 'roundabout-right':
    case 'roundabout-uturn': {
      const [rx, ry] = P(0.5, 0.42)
      const r = s * 0.2
      canvas.drawCircle(paint(), rx, ry, r)
      line(canvas, [P(0.5, 0.95), P(0.5, 0.62)]) // entry from below
      if (action === 'roundabout-straight') arrow(canvas, [P(0.5, 0.22), P(0.5, 0.02)], s)
      else if (action === 'roundabout-left') arrow(canvas, [P(0.3, 0.42), P(0.05, 0.42)], s)
      else if (action === 'roundabout-right') arrow(canvas, [P(0.7, 0.42), P(0.95, 0.42)], s)
      else arrow(canvas, [P(0.38, 0.6), P(0.3, 0.92)], s)
      return
    }
    case 'destination-ahead':
    case 'arrive-left':
    case 'arrive-right': {
      // Map pin: a circle with a point below; arrive-left/right puts it beside a road line.
      const side = action === 'arrive-left' ? -1 : action === 'arrive-right' ? 1 : 0
      const px = 0.5 + side * 0.18
      const [cx, cy] = P(px, 0.32)
      canvas.drawCircle(paint(), cx, cy, s * 0.16)
      line(canvas, [P(px - 0.12, 0.42), P(px, 0.72), P(px + 0.12, 0.42)])
      if (side !== 0) line(canvas, [P(0.5 - side * 0.22, 0.95), P(0.5 - side * 0.22, 0.05)])
      return
    }
    default:
      // unknown: neutral diamond.
      line(canvas, [P(0.5, 0.15), P(0.85, 0.5), P(0.5, 0.85), P(0.15, 0.5), P(0.5, 0.15)])
  }
}
