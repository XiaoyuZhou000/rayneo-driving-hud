#!/usr/bin/env node
// Release build of the HUD rapp under its own package name (research R10, spec FR-019).
//
// The RayNeo AI app refuses an update whose signature differs from the installed package, so the
// release-signed build uses `dev.googlemaphud.rayneoio.release` (display name
// "GoogleMapHUD-release") while dev builds keep `dev.googlemaphud.rayneoio`.
//
// This script swaps the package and display name, runs `rapp build --mode release`, and always
// restores manifest.json and res/strings/*.json afterwards, even when the build fails.
// The signing passphrase is entered by the owner in the rapp signer's own prompt; this script
// never reads, stores or prints it.
//
//   node tools/build-release.mjs
import { spawnSync } from 'node:child_process'
import { readFileSync, writeFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'

const DEV_PACKAGE = 'dev.googlemaphud.rayneoio'
const RELEASE_PACKAGE = `${DEV_PACKAGE}.release`
const RELEASE_NAME = 'GoogleMapHUD-release'

const root = process.cwd()
const manifestPath = join(root, 'manifest.json')
const stringsDir = join(root, 'res', 'strings')
const stringFiles = readdirSync(stringsDir).filter((f) => f.endsWith('.json')).map((f) => join(stringsDir, f))

const originals = new Map([manifestPath, ...stringFiles].map((p) => [p, readFileSync(p, 'utf8')]))

function restore() {
  for (const [path, text] of originals) writeFileSync(path, text)
}

let status = 1
try {
  const manifest = JSON.parse(originals.get(manifestPath))
  if (manifest.package !== DEV_PACKAGE) {
    throw new Error(`manifest.json package is ${manifest.package}, expected ${DEV_PACKAGE}; refusing to build`)
  }
  manifest.package = RELEASE_PACKAGE
  writeFileSync(manifestPath, JSON.stringify(manifest, null, 2) + '\n')
  for (const p of stringFiles) {
    const strings = JSON.parse(originals.get(p))
    strings.app_name = RELEASE_NAME
    writeFileSync(p, JSON.stringify(strings, null, 2) + '\n')
  }
  console.log(`Building ${RELEASE_PACKAGE} ("${RELEASE_NAME}") in release mode...`)
  const result = spawnSync('npx', ['--no-install', 'rapp', 'build', '--mode', 'release'], {
    stdio: 'inherit',
    shell: process.platform === 'win32',
  })
  status = result.status ?? 1
  if (status === 0) console.log('Release build done: import build/signed/*.rpk in the RayNeo AI app (DevTool → 导入 RPK).')
  else console.error(`rapp build exited with ${status}`)
} catch (error) {
  console.error(error instanceof Error ? error.message : String(error))
} finally {
  restore()
  console.log('manifest.json and res/strings restored.')
}
process.exit(status)
