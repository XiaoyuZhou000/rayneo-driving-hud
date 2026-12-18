import { appContext } from "rapp";
import { HudProbeScene } from "./probe/HudProbeScene";

/** Phase 0 feasibility probe (specs/001-phase0-feasibility). Replaces the SDK sample scene. */
export function main(argv: string[]) {
    return appContext.runScene(HudProbeScene, { on: 'glasses' })
}
