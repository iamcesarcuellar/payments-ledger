// What the repository keeps of the captures, docs/captures (ADR 277). Plain Node, no package, from the repository's root: make lint
// runs it. It fails when:
//   - a file is not in the manifest, or the manifest has one that is not there or does not say all that it should of one;
//   - a file is in no document, or a document shows one that is not in the manifest;
//   - a document does not have, for one that it shows, the words that the script's texts have: what is read in its place, and the
//     line under it;
//   - a file weighs too much, or all of them do;
//   - a file has anything but its picture, such as who made it, where or with what;
//   - a GIF is too long, or does not stay at its last picture before it begins again.
import { existsSync, readFileSync, readdirSync, statSync } from 'node:fs'
import { posix } from 'node:path'
import { documents, read, report } from '../docs/documents.mjs'

const KEPT = 'docs/captures'
const MANIFEST = `${KEPT}/manifest.json`
const TEXTS = 'web/captures/texts'
// In bytes.
const HEAVIEST = { webp: 200_000, gif: 1_000_000 }
const HEAVIEST_IN_ALL = 4_000_000
// In seconds.
const LONGEST = 15
const LAST_PICTURE = 3
// In letters: what fits in one line.
const LINE = 100

const weigh = (files) => [...files.values()].reduce((all, bytes) => all + bytes.length, 0)

/** What a file says in some of its bytes, a letter each. */
const letters = (bytes, from, count) => bytes.toString('latin1', from, from + count)

/** What is wrong in a WebP, which is a list of parts, each with its name and its length: it may have only a picture without loss. */
function webp(bytes) {
  if (letters(bytes, 0, 4) !== 'RIFF' || letters(bytes, 8, 4) !== 'WEBP') return ['it is not a WebP']
  const parts = []
  let at = 12
  while (at + 8 <= bytes.length) {
    const length = bytes.readUInt32LE(at + 4)
    parts.push(letters(bytes, at, 4).trim())
    at += 8 + length + (length % 2)
  }
  if (at !== bytes.length) parts.push('something at its end')
  const more = parts.filter((part) => part !== 'VP8L')
  return [
    ...(parts.includes('VP8L') ? [] : ['it has no picture without loss']),
    ...(more.length === 0 ? [] : [`it has more than its picture: ${more.join(', ')}`]),
  ]
}

/** What is wrong in a GIF: it may have only its pictures, how long each stays, and that it begins again. */
function gif(bytes) {
  if (letters(bytes, 0, 6) !== 'GIF89a') return ['it is not a GIF']
  const colours = (flags) => ((flags & 0x80) === 0 ? 0 : 3 * 2 ** ((flags & 0x07) + 1))
  // Where a chain of blocks, each with its length before it, ends: at one of no length.
  const after = (start) => {
    let at = start
    while (bytes[at] > 0) at += bytes[at] + 1
    return at + 1
  }
  const more = []
  const stays = []
  let again = false
  let at = 13 + colours(bytes[10])
  while (bytes[at] === 0x21 || bytes[at] === 0x2c) {
    const extension = bytes[at] === 0x21
    const kind = bytes[at + 1]
    if (extension && kind === 0xf9) stays.push(bytes.readUInt16LE(at + 4) / 100)
    else if (extension && kind === 0xff && letters(bytes, at + 3, 11) === 'NETSCAPE2.0') again = bytes.readUInt16LE(at + 16) === 0
    else if (extension) more.push(kind === 0xfe ? 'a comment' : letters(bytes, at + 3, 11))
    at = after(extension ? at + 2 : at + 11 + colours(bytes[at + 9]))
  }
  if (bytes[at] !== 0x3b || at !== bytes.length - 1) more.push('something at its end')
  const seconds = stays.reduce((all, one) => all + one, 0)
  return [
    ...(more.length === 0 ? [] : [`it has more than its pictures: ${more.join(', ')}`]),
    ...(seconds <= LONGEST ? [] : [`${seconds.toFixed(1)} seconds, over ${LONGEST}`]),
    ...(stays.at(-1) >= LAST_PICTURE ? [] : [`it does not stay ${LAST_PICTURE} seconds at its last picture`]),
    ...(again ? [] : ['it does not begin again']),
  ]
}

/** What is wrong in a file. */
function inside(file, bytes) {
  const ending = file.split('.').pop()
  if (HEAVIEST[ending] === undefined) return [`${file}: it is neither a WebP nor a GIF`]
  const wrong = ending === 'webp' ? webp(bytes) : gif(bytes)
  if (bytes.length > HEAVIEST[ending]) wrong.push(`${bytes.length} bytes, over ${HEAVIEST[ending]}`)
  return wrong.map((what) => `${file}: ${what}`)
}

/** The files that are kept, with their bytes. */
function kept(root) {
  const inFolder = readdirSync(`${root}/${KEPT}`, { recursive: true }).map((file) => `${KEPT}/${file}`)
  const files = inFolder.filter((file) => file !== MANIFEST && statSync(`${root}/${file}`).isFile())
  return new Map(files.map((file) => [file, readFileSync(`${root}/${file}`)]))
}

/** The captures of the documents: what is read in the place of each, and what comes after it. */
function shown(root) {
  return documents(root).flatMap((document) => {
    const text = read(root, document)
    return [...text.matchAll(/!\[([^\]]*)\]\(([^)\s]+)\)/g)]
      .map(({ 0: all, 1: alt, 2: address, index }) => ({
        document,
        file: posix.join(posix.dirname(document), address),
        alt,
        after: text.slice(index + all.length).trimStart(),
      }))
      .filter(({ file }) => file.startsWith(`${KEPT}/`))
  })
}

/** The words for the documents, by their scene, in a language. */
function wordsIn(root, language) {
  const file = `${TEXTS}/${language}.json`
  return existsSync(`${root}/${file}`) ? JSON.parse(read(root, file)).documents : {}
}

/** Whether the manifest says of a file all that it should. */
function isWhole({ file, scene, language, themes, window, commit }) {
  const said = [file, scene, language, window, commit].every((one) => typeof one === 'string') && Array.isArray(themes)
  return (
    said &&
    (file.startsWith(`${language}/${scene}.`) || themes.some((theme) => file.startsWith(`${language}/${scene}-${theme}.`))) &&
    /^[a-z]{2}$/.test(language) &&
    themes.length > 0 &&
    themes.every((theme) => ['light', 'dark'].includes(theme)) &&
    /^\d+x\d+$/.test(window) &&
    /^[0-9a-f]{40}$/.test(commit)
  )
}

/** What is wrong in the words that the documents have for a capture. */
function words(file, its, pictures) {
  if (!its?.alt || !its.caption) return [`${file}: the texts have no words for it`]
  return [
    ...(its.caption.length <= LINE ? [] : [`${file}: the line under it has more than ${LINE} letters`]),
    ...pictures.flatMap(({ document, alt, after }) => [
      ...(alt === its.alt ? [] : [`${file}: in ${document}, what is read in its place is not what the texts say`]),
      ...(after.startsWith(`*${its.caption}*`) ? [] : [`${file}: in ${document}, the line under it is not the one of the texts`]),
    ]),
  ]
}

/** Every finding about the captures of a copy of the repository. */
export function findings(root) {
  const files = kept(root)
  const there = [...files.keys()]
  const pictures = shown(root)
  const manifest = JSON.parse(read(root, MANIFEST)).map((entry) => ({ entry, file: `${KEPT}/${entry.file}` }))
  const listed = manifest.map(({ file }) => file)
  const languages = [...new Set(manifest.map(({ entry }) => entry.language))]
  return [
    ...there.filter((file) => !listed.includes(file)).map((file) => `${file}: not in the manifest`),
    ...listed.filter((file) => !there.includes(file)).map((file) => `${file}: in the manifest, and not there`),
    ...manifest.filter(({ entry }) => !isWhole(entry)).map(({ file }) => `${file}: the manifest does not say all that it should of it`),
    ...there.filter((file) => !pictures.some((one) => one.file === file)).map((file) => `${file}: in no document`),
    ...pictures.filter(({ file }) => !listed.includes(file)).map(({ file, document }) => `${file}: in ${document}, and not in the manifest`),
    ...manifest.flatMap(({ entry, file }) =>
      words(file, wordsIn(root, entry.language)[entry.scene], pictures.filter((one) => one.file === file)),
    ),
    ...languages.flatMap((language) =>
      Object.keys(wordsIn(root, language))
        .filter((scene) => !manifest.some(({ entry }) => entry.language === language && entry.scene === scene))
        .map((scene) => `${TEXTS}/${language}.json: words for ${scene}, which is not in the manifest`),
    ),
    ...[...files].flatMap(([file, bytes]) => inside(file, bytes)),
    ...(weigh(files) <= HEAVIEST_IN_ALL ? [] : [`${KEPT}: ${weigh(files)} bytes in all, over ${HEAVIEST_IN_ALL}`]),
  ]
}

if (import.meta.main) {
  const files = kept('.')
  report(`${files.size} captures, of ${weigh(files)} bytes in all`, findings('.'))
}
