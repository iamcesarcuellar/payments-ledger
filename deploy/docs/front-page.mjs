// What the front page, README.md, and its Spanish, README.es.md, may say (ADR 272, ADR 282). Plain Node, no package, from the
// repository's root. Its standard input is what `docker compose config --format json` says of every service of compose.yaml
// (deploy/docs/front-page.sh). It fails when:
//   - a front page, or another document that is not a decision, names a make target that the Makefile has not;
//   - a front page names an address or a port of this machine that compose.yaml does not publish, or an address outside this
//     repository;
//   - a paragraph, an item or a row of a front page has a number and no link to where it comes from, or a heading has a number.
//     What was measured also goes between the marks that deploy/load/document.mjs compares with the data;
//   - a picture of any document has no text in its place, or comes from outside, but for the CI's own badge on a front page;
//   - a front page is longer than what is read in five minutes, or has a block of code without its end;
//   - a drawing of docs/drawings, or of its Spanish in docs/es/drawings, is in no document of its language, is heavy, runs or
//     loads something, has no text in its place or no dark theme.
import { existsSync, readFileSync } from 'node:fs'
import { FRONT_PAGES, documents, files, languageOf, read, report } from './documents.mjs'

const REPOSITORY = 'https://github.com/iamcesarcuellar/payments-ledger'
const BADGE = `${REPOSITORY}/actions/workflows/ci.yml/badge.svg`
// Five minutes, at two hundred and fifty words a minute.
const WORDS = 1250
const DRAWINGS = ['docs/drawings', 'docs/es/drawings']
const HEAVY = 20_000
// What a drawing may not have. One that names a part of itself, url(#shade), loads nothing.
const RUNS_OR_LOADS = /<(?:script|foreignObject|image|feImage|use|animate\w*|set)\b|[\s:]href\s*=|\son\w+\s*=|url\((?!["']?#)|@import/i

const all = (text, pattern) => [...text.matchAll(pattern)].map(([, found]) => found)

/** A text without its comments. */
function withoutComments(text) {
  let seen = ''
  let rest = text
  while (rest.includes('<!--')) {
    const start = rest.indexOf('<!--')
    const end = rest.indexOf('-->', start)
    seen += rest.slice(0, start)
    rest = end < 0 ? '' : rest.slice(end + '-->'.length)
  }
  return seen + rest
}

/** The lines of a text, each with whether it is inside a block of code. */
function linesOf(text) {
  let fenced = false
  return text.split('\n').map((line) => {
    const fence = line.trim().startsWith('```')
    const inside = fenced || fence
    if (fence) fenced = !fenced
    return { line, code: inside, fence }
  })
}

/** What a text says in code, between backticks or in a block. */
function codeOf(text) {
  const lines = linesOf(text)
  const blocks = lines.filter(({ code, fence }) => code && !fence).map(({ line }) => line)
  const prose = lines.filter(({ code }) => !code).map(({ line }) => line).join('\n')
  return [...blocks, ...all(prose, /`([^`]+)`/g)]
}

/** The paragraphs, items, rows and headings of a text, without its blocks of code and its comments. */
function blocksOf(text) {
  const prose = linesOf(text).map(({ line, code }) => (code ? '' : line)).join('\n')
  const blocks = []
  let open = false
  for (const line of withoutComments(prose).split('\n')) {
    const begins = /^(\s*[-*] |\s*\d+\. |\||#)/.test(line)
    if (line.trim() === '') open = false
    else if (open && !begins) blocks[blocks.length - 1] += `\n${line}`
    else {
      blocks.push(line)
      open = true
    }
  }
  return blocks
}

const withoutCode = (text) => text.replace(/`[^`]*`/g, '')

/** What is read of a block: without its code, the addresses of its links and the number of an item. */
const readOf = (block) =>
  withoutCode(block).replace(/\]\([^)]*\)/g, ']').replace(/<http[^>]*>/g, '').replace(/^\s*\d+\. /, '').replace(/^#+ /, '')

function targets(root) {
  const there = all(read(root, 'Makefile'), /^([a-z][a-z0-9-]*):/gm)
  return documents(root)
    .filter((document) => !document.startsWith('docs/adr/') && !document.startsWith('docs/es/adr/'))
    .flatMap((document) =>
      codeOf(read(root, document))
        .flatMap((code) => all(code, /(?:^|[\s;&|(])make ([a-z][a-z0-9-]*)/g))
        .filter((target) => !there.includes(target))
        .map((target) => `${document}: make ${target}, which the Makefile has not`),
    )
}

function addresses(text, { services }) {
  const published = Object.values(services).flatMap(({ ports = [] }) => ports.map((port) => String(port.published)))
  const local = all(text, /(?:127\.0\.0\.1|localhost):(\d+)/g)
  const said = all(text, /\bports? (\d+)/g)
  const outside = all(text, /(https?:\/\/[^\s)>`"']+)/g).filter((url) => !/^https?:\/\/(127\.0\.0\.1|localhost)[:/]/.test(url))
  return [
    ...[...local, ...said].filter((port) => !published.includes(port)).map((port) => `port ${port}, which compose.yaml does not publish`),
    ...outside.filter((url) => url !== REPOSITORY && !url.startsWith(`${REPOSITORY}/`) && url !== `${REPOSITORY}.git`).map((url) => `${url}, outside this repository`),
  ]
}

function numbers(text) {
  return blocksOf(text)
    .filter((block) => /\d/.test(readOf(block)))
    .filter((block) => block.startsWith('#') || !block.includes(']('))
    .map((block) => `a number, and no link to where it comes from: ${block.split('\n')[0].slice(0, 90)}`)
}

function pictures(document, text) {
  const prose = linesOf(text).filter(({ code }) => !code).map(({ line }) => line).join('\n')
  const shown = [...prose.matchAll(/!\[([^\]]*)\]\(([^)\s]+)[^)]*\)/g)]
  return [
    ...shown.filter(([, says]) => says.trim() === '').map(([, , address]) => `${address}, with no text in its place`),
    ...shown
      .filter(([, , address]) => /^https?:/.test(address) && !(FRONT_PAGES.includes(document) && address.startsWith(BADGE)))
      .map(([, , address]) => `${address}, from outside`),
    ...(/<img\b/i.test(withoutCode(prose)) ? ['a picture in HTML: in Markdown, its text is checked'] : []),
  ]
}

const wordsOf = (text) => blocksOf(text).map(readOf).join(' ').split(/\s+/).filter((word) => /[\p{L}\d]/u.test(word)).length

function drawings(root) {
  // A drawing is shown by a document of its own language: the Spanish by a Spanish document, the English by an English one.
  const said = (language) =>
    documents(root)
      .filter((document) => languageOf(document) === language)
      .map((document) => read(root, document))
      .join('\n')
  const shown = { en: said('en'), es: said('es') }
  return DRAWINGS.flatMap((folder) => files(root, folder, '.svg')).flatMap((file) => {
    const svg = read(root, file)
    const name = file.split('/').pop()
    const language = file.startsWith('docs/es/') ? 'es' : 'en'
    return [
      ...(shown[language].includes(`drawings/${name})`) ? [] : [`in no document in ${language === 'es' ? 'Spanish' : 'English'}`]),
      ...(Buffer.byteLength(svg) <= HEAVY ? [] : [`${Buffer.byteLength(svg)} bytes, over ${HEAVY}`]),
      ...(RUNS_OR_LOADS.test(svg) ? ['it runs, or loads, something'] : []),
      ...(/<title[ >]/.test(svg) && /<desc[ >]/.test(svg) && svg.includes('role="img"') ? [] : ['no text in its place (title, desc, role)']),
      ...(/prefers-color-scheme:\s*dark/.test(svg) ? [] : ['no dark theme']),
    ].map((finding) => `${file}: ${finding}`)
  })
}

/** The front page in each language that has it. */
const frontPages = (root) => FRONT_PAGES.filter((page) => existsSync(`${root}/${page}`))

/** Every finding about the front pages of a copy of the repository. */
export function findings(root, compose) {
  return [
    ...targets(root),
    ...frontPages(root).flatMap((page) => {
      const text = read(root, page)
      const words = wordsOf(text)
      return [
        ...[...addresses(text, compose), ...numbers(text)].map((finding) => `${page}: ${finding}`),
        ...(words <= WORDS ? [] : [`${page}: ${words} words, over ${WORDS}`]),
        // Left open, what follows would be taken for code, and not looked at.
        ...(linesOf(text).filter(({ fence }) => fence).length % 2 === 0 ? [] : [`${page}: a block of code has no end`]),
      ]
    }),
    ...documents(root).flatMap((document) => pictures(document, read(root, document)).map((finding) => `${document}: ${finding}`)),
    ...drawings(root),
  ]
}

if (import.meta.main) {
  const compose = JSON.parse(readFileSync(0, 'utf8'))
  const said = frontPages('.').map((page) => `${page} has ${wordsOf(read('.', page))} words`).join(', ')
  report(`${said}, and what they name is there`, findings('.', compose))
}
