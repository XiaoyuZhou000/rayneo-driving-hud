import { appContext } from "rapp";
import { SpeedHudScene } from "./hud/SpeedHudScene";

/** Phase 1 GPS speedometer HUD (specs/002-gps-speedometer). Replaces the Phase 0 probe scene. */
export function main(argv: string[]) {
    return appContext.runScene(SpeedHudScene, { on: 'glasses' })
}
