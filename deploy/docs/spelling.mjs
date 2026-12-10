// The English of the repository, each word written one way (ADR 300): in American spelling, and with one name for each
// thing, as deploy/docs/spelling.txt lists them. Plain Node, no package, from the repository's root. The files are the
// repository's own, those git tracks, named on the input and separated by NUL characters (git ls-files -z).
//   node deploy/docs/spelling.mjs --check          writes nothing, and fails on each form of the list that a file carries
//                                                  and on each kept text that is no longer in its file
//   node deploy/docs/spelling.mjs --into <folder>  writes each file that carries a form, with the form the list gives it,
//                                                  at the same path under the folder: the repository, mounted to be written
// The list says where a form is prose, and so changes.
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { report } from './documents.mjs'

const LIST = 'deploy/docs/spelling.txt'

const escape = (text) => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
const capital = (text) => text[0].toUpperCase() + text.slice(1)

/** A path of the list as an expression: ** for any folders, * for any name or part of one. */
function pathPattern(glob) {
  let source = ''
  for (let at = 0; at < glob.length; at++) {
    if (glob.startsWith('**/', at)) {
      source += '(?:.*/)?'
      at += 2
    } else if (glob.startsWith('**', at)) {
      source += '.*'
      at += 1
    } else source += glob[at] === '*' ? '[^/]*' : escape(glob[at])
  }
  return new RegExp(`^${source}$`)
}

/** The list: each form and the one it becomes, the files outside it, and the texts kept in their files. */
function readList() {
  const forms = new Map()
  const outside = []
  const kept = []
  for (const [at, line] of readFileSync(LIST, 'utf8').split('\n').entries()) {
    if (line.trim() === '' || line.startsWith('#')) continue
    const where = `${LIST}:${String(at + 1)}`
    const form = /^(\S.*?) → (\S.*)$/.exec(line)
    const out = /^outside (\S+)$/.exec(line)
    const keep = /^kept (\S+?): (.+)$/.exec(line)
    if (form) {
      if (form[1].split(' ').length !== form[2].split(' ').length) throw new Error(`${where}: a phrase becomes one of another length`)
      forms.set(form[1], form[2])
    } else if (out) outside.push(pathPattern(out[1]))
    else if (keep) kept.push({ file: keep[1], text: keep[2], where })
    else throw new Error(`${where}: neither a form, a file outside nor a kept text`)
  }
  return { forms, outside, kept }
}

// Between the words of a phrase: spaces, or the end of a line and the start of the next, with the mark of a comment that
// goes on there (* of a block, //, # or --).
const SEPARATOR = String.raw`(?:[ \t]+|[ \t]*\n[ \t]*(?:\*(?!/)|//|#|--)?[ \t]*)`

// Joined to a name of code: before a form, a letter, a digit, an underscore, a hyphen, a slash, a dot or one of @ # $ = , : \ {;
// after it, a letter, a digit, an underscore, a hyphen, a slash, a brace, the parenthesis of a call, or a dot a letter or a
// digit follows.
const BEFORE = String.raw`(?<![\p{L}\p{N}_\-/.@#$=,:\\{])`
const AFTER = String.raw`(?![\p{L}\p{N}_\-/(}]|\.[\p{L}\p{N}])`

/**
 * The expressions of the forms, the longest first: in prose, each in lower case and with a capital, its words apart as a
 * separator allows; in a link's fragment, in lower case with its words joined by hyphens, as a heading's anchor writes them.
 */
function matchers(forms) {
  const written = new Map()
  for (const [british, american] of forms) {
    written.set(british, american)
    written.set(capital(british), capital(american))
  }
  const longestFirst = (a, b) => b.length - a.length
  const prose = [...written.keys()].sort(longestFirst).map((form) => form.split(' ').map(escape).join(SEPARATOR))
  const anchored = new Map([...forms].map(([british, american]) => [british.replaceAll(' ', '-'), american.replaceAll(' ', '-')]))
  const fragment = [...anchored.keys()].sort(longestFirst).map(escape)
  return {
    prose: new RegExp(`${BEFORE}(?:${prose.join('|')})${AFTER}`, 'gu'),
    written,
    fragment: new RegExp(`(?<=^|-)(?:${fragment.join('|')})(?=-|$)`, 'gu'),
    anchored,
  }
}

/** A form as the text writes it, its words apart as they are, written with the words of the form it becomes. */
function rewritten(found, written) {
  const parts = found.split(new RegExp(`(${SEPARATOR})`))
  const words = parts.filter((_, at) => at % 2 === 0)
  const separators = parts.filter((_, at) => at % 2 === 1)
  const into = written.get(words.join(' ')).split(' ')
  return into.map((word, at) => word + (separators[at] ?? '')).join('')
}

/** A form found, as one line of a finding says it. */
const said = (text) => text.split(new RegExp(SEPARATOR)).join(' ')

/** A text with its spans written as spaces, each character of them as one, so that every other keeps its place. */
function blanked(text, spans) {
  let result = ''
  let at = 0
  for (const [from, to] of [...spans].sort((a, b) => a[0] - b[0])) {
    if (to <= at) continue
    const start = Math.max(from, at)
    result += text.slice(at, start) + ' '.repeat(to - start)
    at = to
  }
  return result + text.slice(at)
}

/** The spans of a text, as [start, end], that hold nothing of prose. */
function codeOf(file, text) {
  const spans = []
  const add = (expression, of = text) => {
    for (const found of of.matchAll(expression)) spans.push([found.index, found.index + found[0].length])
  }
  add(/<?https?:\/\/[^\s<>"'`)\]]+>?/g)
  if (file.endsWith('.java')) add(/\{@(?:code|link|linkplain|value) [^}]*\}/g)
  if (!file.endsWith('.md')) return spans
  // Fenced code first, then code in a line on the text without it, so that a fence's marks pair with no other.
  add(/^[ \t]*(```|~~~)[^\n]*\n[\s\S]*?^[ \t]*\1[ \t]*$/gm)
  add(/`[^`]+`/g, blanked(text, spans))
  add(/^[ \t]*\[[^\]\n]+\]:[ \t]+\S+/gm)
  return spans
}

/**
 * The links' destinations of a Markdown document, as [start, end, where its fragment starts or -1]: only a fragment of the
 * repository's own documents, as an address elsewhere is that place's own.
 */
function destinationsOf(file, text) {
  if (!file.endsWith('.md')) return []
  return [...text.matchAll(/\]\(([^)\s]+)/g)].map((found) => {
    const start = found.index + 2
    const hash = found[1].indexOf('#')
    const elsewhere = /^[a-z][a-z0-9+.-]*:/i.test(found[1])
    return [start, start + found[1].length, hash < 0 || elsewhere ? -1 : start + hash + 1]
  })
}

/** Each change a file's text asks for, as { start, end, from, to }, and each kept text it no longer holds. */
function changesOf(file, text, list, match) {
  const kept = list.kept.filter((entry) => entry.file === file || entry.file === '*')
  const keptSpans = []
  const missing = []
  for (const entry of kept) {
    let from = text.indexOf(entry.text)
    if (from < 0 && entry.file !== '*') missing.push(`${entry.where}: "${entry.text}" is kept in ${file}, which no longer holds it`)
    while (from >= 0) {
      keptSpans.push([from, from + entry.text.length])
      from = text.indexOf(entry.text, from + 1)
    }
  }
  const destinations = destinationsOf(file, text)
  const notProse = [...codeOf(file, text), ...keptSpans, ...destinations.map(([start, end]) => [start, end])]
  const overlaps = (spans, start, end) => spans.some(([from, to]) => start < to && end > from)
  const changes = []
  for (const found of text.matchAll(match.prose)) {
    const [start, end] = [found.index, found.index + found[0].length]
    if (!overlaps(notProse, start, end)) changes.push({ start, end, from: found[0], to: rewritten(found[0], match.written) })
  }
  for (const [, end, fragmentStart] of destinations) {
    if (fragmentStart < 0) continue
    for (const found of text.slice(fragmentStart, end).matchAll(match.fragment)) {
      const start = fragmentStart + found.index
      if (!overlaps(keptSpans, start, start + found[0].length))
        changes.push({ start, end: start + found[0].length, from: found[0], to: match.anchored.get(found[0]) })
    }
  }
  return { changes: changes.sort((a, b) => a.start - b.start), missing }
}

const lineAt = (text, at) => text.slice(0, at).split('\n').length

const list = readList()
const match = matchers(list.forms)
const into = process.argv[2] === '--into' ? process.argv[3] : null
if (into === null && process.argv[2] !== '--check') throw new Error('Run it with --check, or with --into <folder>')

const files = readFileSync(0, 'utf8')
  .split('\0')
  .filter((file) => file !== '' && !list.outside.some((pattern) => pattern.test(file)) && existsSync(file))
const findings = []
const missing = new Set(list.kept.filter((entry) => entry.file === '*'))
const seen = new Set()
let read = 0
let changed = 0
for (const file of files) {
  const bytes = readFileSync(file)
  if (bytes.includes(0)) continue
  seen.add(file)
  read += 1
  const text = bytes.toString('utf8')
  const { changes, missing: gone } = changesOf(file, text, list, match)
  findings.push(...gone)
  for (const entry of missing) if (text.includes(entry.text)) missing.delete(entry)
  if (changes.length === 0) continue
  if (into === null) {
    for (const { start, from, to } of changes) findings.push(`${file}:${String(lineAt(text, start))}: "${said(from)}" is written "${said(to)}"`)
    continue
  }
  let result = text
  for (const { start, end, to } of [...changes].reverse()) result = result.slice(0, start) + to + result.slice(end)
  writeFileSync(`${into}/${file}`, result)
  changed += changes.length
  console.log(`   ${file}: ${String(changes.length)}`)
}
for (const entry of missing) findings.push(`${entry.where}: "${entry.text}" is kept, and no file holds it`)
for (const entry of list.kept)
  if (entry.file !== '*' && !seen.has(entry.file)) findings.push(`${entry.where}: "${entry.text}" is kept in ${entry.file}, a file the list does not read`)

if (into === null) report(`the English writes each form of ${LIST} one way, in ${String(read)} files`, findings)
else {
  report(`${String(changed)} forms written as ${LIST} gives them, in ${String(read)} files read`, findings)
}
