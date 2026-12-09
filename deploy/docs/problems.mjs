// The problem types the code can answer, read from the Java sources as text (ADR 290): each identifier with the HTTP
// statuses and the titles the code gives it, and the files that build it. Plain Node, no package. A problem is built in
// one of four ways, all read here:
//   new ApiProblem(HttpStatus.X, <identifier>, "Title", ...)        the problems classes of every module;
//   problem(HttpStatus.X, <identifier>, "Title", ...)               the handler of the security filters' refusals;
//   ProblemTypes.of(<identifier>) beside forStatusAndDetail(HttpStatus.X, ...) and setTitle("Title")
//                                                                   the handlers of Spring's own failures;
//   ProblemTypes.BASE + "<identifier>" in a body written by hand    the worker's operations token filter.
// An identifier is a string, or a constant of the code that holds one (static final String NAME = "...").
import { files, read } from './documents.mjs'

const STATUS = {
  BAD_REQUEST: 400,
  UNAUTHORIZED: 401,
  FORBIDDEN: 403,
  NOT_FOUND: 404,
  METHOD_NOT_ALLOWED: 405,
  CONFLICT: 409,
  CONTENT_TOO_LARGE: 413,
  PAYLOAD_TOO_LARGE: 413,
  UNPROCESSABLE_CONTENT: 422,
  UNPROCESSABLE_ENTITY: 422,
  TOO_MANY_REQUESTS: 429,
  INTERNAL_SERVER_ERROR: 500,
  SERVICE_UNAVAILABLE: 503,
}

const SLUG = /^[a-z0-9]+(?:-[a-z0-9]+)+$/
const CONSTANT = /static\s+final\s+String\s+([A-Z][A-Z0-9_]*)\s*=\s*"([^"\\]*)"\s*;/g

const javaFiles = (root) => files(root, 'backend', '.java').filter((file) => file.includes('/src/main/java/'))
const className = (file) => file.slice(file.lastIndexOf('/') + 1, -'.java'.length)

/** The arguments of a call whose parenthesis opens at `open`, split at its top-level commas. */
function argumentsAt(text, open) {
  const parts = []
  let depth = 0
  let start = open + 1
  let quoted = false
  for (let at = open; at < text.length; at += 1) {
    const char = text[at]
    if (quoted) {
      if (char === '\\') at += 1
      else if (char === '"') quoted = false
      continue
    }
    if (char === '"') quoted = true
    else if (char === '(') depth += 1
    else if (char === ')') {
      depth -= 1
      if (depth === 0) {
        parts.push(text.slice(start, at).trim())
        return parts
      }
    } else if (char === ',' && depth === 1) {
      parts.push(text.slice(start, at).trim())
      start = at + 1
    }
  }
  throw new Error('a call whose parenthesis never closes')
}

/** The text of an expression made only of string literals joined by +, or null. */
function literal(expression) {
  const parts = expression.split(/\s*\+\s*(?=")/)
  if (!parts.every((part) => /^"(?:[^"\\]|\\.)*"$/s.test(part.trim()))) return null
  return parts.map((part) => JSON.parse(part.trim())).join('')
}

/**
 * Every problem type of the code: identifier → { statuses, titles, files }. Findings say what cannot be read: an
 * identifier that names no constant, or a status that is not one of the known ones.
 */
export function problemsInCode(root) {
  const sources = javaFiles(root).map((file) => ({ file, text: read(root, file) }))
  const qualified = new Map()
  const local = new Map()
  for (const { file, text } of sources) {
    const mine = new Map()
    for (const [, name, value] of text.matchAll(CONSTANT)) {
      mine.set(name, value)
      qualified.set(`${className(file)}.${name}`, value)
    }
    local.set(file, mine)
  }
  const found = new Map()
  const findings = []
  const resolve = (file, expression) => {
    const text = literal(expression)
    if (text !== null) return text
    if (/^[A-Z][A-Za-z0-9]*\.[A-Z][A-Z0-9_]*$/.test(expression)) return qualified.get(expression) ?? null
    if (/^[A-Z][A-Z0-9_]*$/.test(expression)) return local.get(file).get(expression) ?? null
    return null
  }
  const add = (file, slug, status, title) => {
    if (slug === null || !SLUG.test(slug)) return false
    const entry = found.get(slug) ?? { statuses: new Set(), titles: new Set(), files: new Set() }
    if (status !== null) entry.statuses.add(status)
    if (title !== null) entry.titles.add(title)
    entry.files.add(file)
    found.set(slug, entry)
    return true
  }
  const statusOf = (file, expression) => {
    const name = /^HttpStatus\.([A-Z_]+)$/.exec(expression)?.[1]
    if (name === undefined) return undefined
    if (!(name in STATUS)) findings.push(`${file}: the status ${expression} is not one this reading knows`)
    return STATUS[name] ?? null
  }
  for (const { file, text } of sources) {
    for (const call of text.matchAll(/\bnew ApiProblem\(|(?<![A-Za-z0-9_.])problem\(/g)) {
      const parts = argumentsAt(text, call.index + call[0].length - 1)
      if (parts.length < 3) continue
      const status = statusOf(file, parts[0])
      if (status === undefined) continue
      const slug = resolve(file, parts[1])
      if (!add(file, slug, status, literal(parts[2]))) findings.push(`${file}: a problem whose identifier ${parts[1]} cannot be read`)
    }
    for (const call of text.matchAll(/ProblemTypes\.of\(/g)) {
      const [argument] = argumentsAt(text, call.index + call[0].length - 1)
      if (argument === 'slug') continue
      const before = text.slice(Math.max(0, call.index - 400), call.index)
      const after = text.slice(call.index, call.index + 300)
      const statuses = [...before.matchAll(/forStatus(?:AndDetail)?\(\s*HttpStatus\.([A-Z_]+)/g)]
      const status = statuses.length === 0 ? null : (STATUS[statuses.at(-1)[1]] ?? null)
      const title = /setTitle\(\s*("(?:[^"\\]|\\.)*")\s*\)/.exec(after)?.[1]
      const slug = resolve(file, argument)
      if (!add(file, slug, status, title === undefined ? null : JSON.parse(title))) {
        findings.push(`${file}: a problem whose identifier ${argument} cannot be read`)
      }
    }
    for (const written of text.matchAll(/ProblemTypes\.BASE \+ "([a-z0-9-]+)\\?"/g)) {
      const rest = text.slice(written.index, written.index + 400)
      const title = /\\"title\\":\\"([^\\]+)\\"/.exec(rest)?.[1] ?? null
      const status = /\\"status\\":(\d{3})/.exec(rest)?.[1]
      add(file, written[1], status === undefined ? null : Number(status), title)
    }
  }
  return { problems: found, findings }
}

if (import.meta.main) {
  const { problems, findings } = problemsInCode('.')
  for (const [slug, { statuses, titles, files: where }] of [...problems].sort()) {
    console.log(`${slug}\t${[...statuses].join(',')}\t${[...titles].join(' | ')}\t${[...where].map((file) => file.replace(/.*\/ledger\//, '')).join(',')}`)
  }
  for (const finding of findings) console.error(finding)
}
