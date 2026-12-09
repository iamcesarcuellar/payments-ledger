// What the checks of the documents share (diagrams.mjs, front-page.mjs): which documents there are, and what one holds. Plain
// Node, no package.
import { existsSync, readdirSync, readFileSync } from 'node:fs'

export const FRONT_PAGE = 'README.md'

// --- the two languages (ADR 282) ------------------------------------------------------------------------------------------
// English is the original: every document has its Spanish pair, under the same name in docs/es, or beside it with .es.md at
// the root. The pictures that have words follow: docs/drawings in docs/es/drawings, the charts in docs/es/performance/charts,
// and the captures of the panel in docs/captures/<language>.

/** The documents at the root that have a Spanish pair beside them. */
const ROOT_PAIRED = ['README.md', 'SECURITY.md', 'CONTRIBUTING.md']

export const isSpanish = (file) => file.startsWith('docs/es/') || /^[A-Z]+\.es\.md$/.test(file)

/** The Spanish pair of an English document, or of a picture of the documents. */
export function spanishOf(file) {
  if (ROOT_PAIRED.includes(file)) return file.replace(/\.md$/, '.es.md')
  if (file.startsWith('docs/captures/en/')) return `docs/captures/es/${file.slice('docs/captures/en/'.length)}`
  if (file.startsWith('docs/') && !isSpanish(file)) return `docs/es/${file.slice('docs/'.length)}`
  return null
}

/** The English original of a Spanish document, or of a picture. */
export function englishOf(file) {
  if (/^[A-Z]+\.es\.md$/.test(file)) return file.replace(/\.es\.md$/, '.md')
  if (file.startsWith('docs/captures/es/')) return `docs/captures/en/${file.slice('docs/captures/es/'.length)}`
  if (file.startsWith('docs/es/')) return `docs/${file.slice('docs/es/'.length)}`
  return null
}

/** The language a document is written in. */
export const languageOf = (file) => (isSpanish(file) ? 'es' : 'en')

/** The front page in each language. */
export const FRONT_PAGES = [FRONT_PAGE, 'README.es.md']

// Passed over wherever they are: folders that git ignores, with no document of the repository's own.
const OUTSIDE = ['bin', 'target', 'node_modules', 'dist', 'coverage', 'test-results']

/** Every file under a folder whose name ends like that, by its path from the root. */
export function files(root, folder, ending) {
  if (!existsSync(`${root}/${folder}`)) return []
  return readdirSync(`${root}/${folder}`, { withFileTypes: true })
    .filter(({ name }) => !name.startsWith('.') && !OUTSIDE.includes(name))
    .flatMap((entry) => {
      const path = folder === '.' ? entry.name : `${folder}/${entry.name}`
      if (entry.isDirectory()) return files(root, path, ending)
      return entry.name.endsWith(ending) ? [path] : []
    })
    .sort()
}

/** The documents that are read on GitHub: the front page in each language that has it, and those of docs. */
export const documents = (root) => [...FRONT_PAGES.filter((file) => existsSync(`${root}/${file}`)), ...files(root, 'docs', '.md')]

export const read = (root, file) => readFileSync(`${root}/${file}`, 'utf8')

/** The comment that ends right above a line, blank lines apart: its text, or nothing. */
function commentAbove(lines, index) {
  let last = index - 1
  while (last >= 0 && lines[last].trim() === '') last -= 1
  if (last < 0 || !lines[last].trimEnd().endsWith('-->')) return ''
  let first = last
  while (first > 0 && !lines[first].startsWith('<!--')) first -= 1
  return lines.slice(first, last + 1).join('\n').trim().slice('<!--'.length, -'-->'.length).trim()
}

// How a diagram begins and ends, in each of the ways that GitHub draws.
const BEGINS = /^(?:`{3,}|~{3,}) *mermaid\b/
const ENDS = /^(?:`{3,}|~{3,})$/

/** The diagrams of a document: the line each begins at, its text, and the comment right above it. */
export function diagrams(text) {
  const lines = text.split('\n')
  const found = []
  lines.forEach((line, index) => {
    if (!BEGINS.test(line.trim())) return
    const end = lines.findIndex((other, at) => at > index && ENDS.test(other.trim()))
    found.push({ line: index + 1, text: lines.slice(index + 1, end).join('\n'), above: commentAbove(lines, index) })
  })
  return found
}

/** A check's findings, one a line; it ends in error when there is one. */
export function report(what, findings) {
  for (const finding of findings) console.error(`   ${finding}`)
  if (findings.length > 0) process.exitCode = 1
  else console.log(`   ${what}`)
}
