// Keeps in docs/captures what make captures made (ADR 276, 277): keep.mjs <commit> <language> [<scene>]. Plain Node, no package, from
// the repository's root. A file that came out the same as the one that is kept stays as it was, commit included: git keeps every
// version of a picture, whole, for ever. One that is no longer made goes away.
import { copyFileSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'

const [commit, language, scene] = process.argv.slice(2)
const MADE = `target/captures/${language}`
const KEPT = 'docs/captures'
const MANIFEST = `${KEPT}/manifest.json`

const json = (path) => JSON.parse(readFileSync(path, 'utf8'))
const same = (one, other) => existsSync(other) && readFileSync(one).equals(readFileSync(other))

// Each scene that makes something that is kept notes what it made, in a file of its own.
const made = readdirSync(MADE)
  .filter((name) => (scene ? name === `${scene}.json` : name.endsWith('.json')))
  .flatMap((name) => json(`${MADE}/${name}`))
const before = existsSync(MANIFEST) ? json(MANIFEST) : []

const remade = (entry) => entry.language === language && (!scene || entry.scene === scene)
const after = [
  ...before.filter((entry) => !remade(entry)),
  ...made.map((note) => {
    const file = `${language}/${note.file}`
    const kept = before.find((entry) => entry.file === file)
    const { commit: from, ...was } = kept ?? {}
    const is = { ...note, file }
    if (same(`${MADE}/${note.file}`, `${KEPT}/${file}`) && JSON.stringify(was) === JSON.stringify(is)) {
      console.log(`   ${file}: the same`)
      return kept
    }
    console.log(`   ${file}: kept`)
    mkdirSync(`${KEPT}/${language}`, { recursive: true })
    copyFileSync(`${MADE}/${note.file}`, `${KEPT}/${file}`)
    return { ...is, commit }
  }),
].sort((one, other) => one.file.localeCompare(other.file, 'en'))

for (const { file } of before.filter((entry) => !after.some((other) => other.file === entry.file))) {
  console.log(`   ${file}: no longer made`)
  rmSync(`${KEPT}/${file}`, { force: true })
}
mkdirSync(KEPT, { recursive: true })
writeFileSync(MANIFEST, `${JSON.stringify(after, null, 2)}\n`)
