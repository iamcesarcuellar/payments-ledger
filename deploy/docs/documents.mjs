// What the checks of the documents share (diagrams.mjs, front-page.mjs): which documents there are, and what one holds. Plain
// Node, no package.
import { existsSync, readdirSync, readFileSync } from 'node:fs'

export const FRONT_PAGE = 'README.md'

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

/** The documents that are read on GitHub: the front page, and those of docs. */
export const documents = (root) => [FRONT_PAGE, ...files(root, 'docs', '.md')]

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
