#!/usr/bin/env node
// Maneuver icon table helper (Phase 2 quickstart V8; research R3; data-model.md ManeuverId).
//
// In test mode the companion saves every Maps maneuver icon that is not in the table as
// testlogs/icons/<sha256>.png (a plain arrow: no text, no location). `companion-adb.mjs pull`
// copies them to probe-data/icons-new/ (git-ignored). This tool lists them and adds labels.
//
//   node tools/icons.mjs list              icons pulled but not yet in the table
//   node tools/icons.mjs add <hash> <id>   add one icon (hash or a unique prefix of ≥ 8 characters)
//   node tools/icons.mjs ids               the allowed ids
//
// Label an icon only after looking at its picture (and, if possible, the maneuver on the phone at
// that moment). A wrong label shows a wrong arrow on the HUD; an unlabelled icon shows the neutral
// marker (spec FR-010a), so leave it out when unsure.

import { readFileSync, writeFileSync, readdirSync, existsSync } from 'node:fs'

const TABLE = 'android/app/src/main/assets/maneuver-icons.json'
const NEW_DIR = 'probe-data/icons-new'
// Must match ManeuverTable.IDS in the companion (minus `unknown`).
const IDS = [
  'straight', 'turn-left', 'turn-right', 'slight-left', 'slight-right', 'sharp-left', 'sharp-right',
  'uturn-left', 'uturn-right', 'keep-left', 'keep-right', 'merge', 'exit-left', 'exit-right',
  'roundabout-left', 'roundabout-straight', 'roundabout-right', 'roundabout-uturn',
  'destination-ahead', 'arrive-left', 'arrive-right',
]

const readTable = () => JSON.parse(readFileSync(TABLE, 'utf8'))
const pulled = () => (existsSync(NEW_DIR) ? readdirSync(NEW_DIR) : [])
  .filter((f) => /^[0-9a-f]{64}\.png$/.test(f)).map((f) => f.slice(0, 64))

function list() {
  const known = readTable().icons
  const fresh = pulled().filter((h) => !(h in known))
  if (!fresh.length) return `no new icons in ${NEW_DIR}/ (${Object.keys(known).length} in the table)`
  return [`${fresh.length} icon(s) not in the table — open each picture, then add it:`,
    ...fresh.map((h) => `  ${NEW_DIR}/${h}.png   →  node tools/icons.mjs add ${h.slice(0, 12)} <id>`)].join('\n')
}

function add(prefix, id) {
  if (!IDS.includes(id)) return `unknown id "${id}"; use one of: ${IDS.join(', ')}`
  if (!prefix || prefix.length < 8) return 'give the hash or a prefix of at least 8 characters'
  const candidates = [...new Set([...pulled(), ...Object.keys(readTable().icons)])].filter((h) => h.startsWith(prefix))
  if (candidates.length !== 1) return candidates.length ? `prefix matches ${candidates.length} icons; give more characters` : `no pulled icon starts with ${prefix}`
  const hash = candidates[0]
  const table = readTable()
  const before = table.icons[hash]
  if (before === id) return `${hash.slice(0, 12)} is already in the table as ${id}`
  table.icons = Object.fromEntries(Object.entries({ ...table.icons, [hash]: id }).sort(([a], [b]) => a.localeCompare(b)))
  writeFileSync(TABLE, JSON.stringify(table, null, 2) + '\n')
  return before ? `changed ${hash.slice(0, 12)}: ${before} → ${id}` : `added ${hash.slice(0, 12)} → ${id} (${Object.keys(table.icons).length} in the table); rebuild and install the companion`
}

const [cmd, ...rest] = process.argv.slice(2)
console.log(cmd === 'list' ? list() : cmd === 'add' ? add(rest[0], rest[1]) : cmd === 'ids' ? IDS.join('\n')
  : 'usage: node tools/icons.mjs list | add <hash> <id> | ids')
