import { appContext } from "rapp";
import { SpikeScene } from "./SpikeScene";

export function main(argv: string[]) {
    return appContext.runScene(SpikeScene)
}
