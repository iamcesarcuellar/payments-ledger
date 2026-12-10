// The two languages kept together (ADR 282). Plain Node, no package, from the repository's root.
//   node deploy/docs/parity.mjs [root]                 fails when the English and the Spanish part;
//   node deploy/docs/parity.mjs --stamp <document>...  writes in each Spanish document the fingerprint of its English as it
//                                                      is now: what make fingerprint does once a change is carried across,
//                                                      and once a pair is new, after it writes the English's link to it;
//   node deploy/docs/parity.mjs --links                leads each link of every Spanish document to the Spanish of what it
//                                                      shows, where there is one, at the same heading: make reference runs it.
// It fails when:
//   - an English document has no Spanish pair and is not in deploy/docs/untranslated.txt, or a Spanish one has no English;
//   - a document does not link its pair right under its title, or a Spanish one does not carry its English's fingerprint, or
//     carries an old one: the English changed after it was translated;
//   - a pair has not the same headings, at the same levels and in the same order; the same blocks of code; the same diagrams;
//     the same marks of the commands that write them (the figures, the lists, the indexes and the diagrams); or, section by
//     section, the same code, the same links, the same pictures and the same numbers, each written as its language writes it;
//   - the texts of the panel or of the captures of one language have not the keys of the other's, the plural forms that each
//     language needs, or the same places for values.
import { createHash } from 'node:crypto'
import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { englishOf, files, isSpanish, report, spanishOf } from './documents.mjs'

const UNTRANSLATED = 'deploy/docs/untranslated.txt'
const ROOT_DOCUMENTS = ['README.md', 'SECURITY.md', 'CONTRIBUTING.md']
const TEXTS = ['web/src/i18n/locales', 'web/captures/texts']
const FINGERPRINT = /<!-- source: sha256 ([0-9a-f]{16}) -->/

const all = (text, pattern) => [...text.matchAll(pattern)]
const read = (root, file) => readFileSync(`${root}/${file}`, 'utf8')

// --- the documents --------------------------------------------------------------------------------------------------------

/** Every English document, and every Spanish one, of a copy of the repository. */
function documentsOf(root) {
  const english = [...ROOT_DOCUMENTS.filter((file) => existsSync(`${root}/${file}`)), ...files(root, 'docs', '.md').filter((file) => !isSpanish(file))]
  const spanish = [
    ...ROOT_DOCUMENTS.map((file) => spanishOf(file)).filter((file) => existsSync(`${root}/${file}`)),
    ...files(root, 'docs/es', '.md'),
  ]
  return { english, spanish }
}

/** The English documents whose Spanish is not written yet, each with its reason. */
function untranslated(root) {
  if (!existsSync(`${root}/${UNTRANSLATED}`)) return new Map()
  return new Map(
    read(root, UNTRANSLATED)
      .split('\n')
      .filter((line) => line.trim() !== '' && !line.startsWith('#'))
      .map((line) => {
        const at = line.indexOf(': ')
        return at < 0 ? [line.trim(), ''] : [line.slice(0, at).trim(), line.slice(at + 2).trim()]
      }),
  )
}

// --- what a command writes, which the fingerprint leaves out --------------------------------------------------------------

// The bodies that a command writes again in both languages from the same data, with no word written by hand: the figures and
// their tables (make figures), the coverage (make coverage), the diagrams that come from the code (make diagrams), the index
// of the decision records by number, and the rows of docs/commands.md, with the words of make help, which are never
// translated (make reference).
const GENERATED = [
  /(<!-- figure: [^>]*? -->)[^<]*(<!-- end -->)/g,
  /(<!-- figures: \S+ -->)[\s\S]*?(<!-- end figures -->)/g,
  /(<!-- coverage:start -->)[\s\S]*?(<!-- coverage:end -->)/g,
  /(<!-- diagram: [a-z-]+ -->)[\s\S]*?(<!-- \/diagram -->)/g,
  /(<!-- decisions: by number -->)[\s\S]*?(<!-- \/decisions -->)/g,
  /^\| `make [a-z0-9-]+` \|.*$()()/gm,
]

// What the lists of make reference keep of what a person wrote, by the heading of its column: the rest of a row comes from
// the code. The index of the decision records by topic keeps the topics and the records under each, not their titles,
// which are the records'.
const WRITTEN = ['What it governs', 'What it does', 'If it fails', 'What it allows', 'Meaning']
const cellsOf = (row) => row.trim().replace(/^\|/, '').replace(/\|$/, '').split(/(?<!\\)\|/).map((cell) => cell.trim())

function writtenOf(body) {
  const rows = body.split('\n').filter((line) => line.startsWith('|'))
  if (rows.length < 2) return body
  const kept = cellsOf(rows[0]).flatMap((name, at) => (WRITTEN.includes(name) ? [at] : []))
  return rows.slice(2).map((row) => [cellsOf(row)[0], ...kept.map((at) => cellsOf(row)[at])].join(' | ')).join('\n')
}

const withoutGenerated = (text) =>
  GENERATED.reduce((rest, pattern) => rest.replace(pattern, '$1$2'), text.replace(/\r\n/g, '\n'))
    .replace(/(<!-- list: [a-z-]+ -->\n)([\s\S]*?)(\n<!-- \/list -->)/g, (whole, open, body, close) => `${open}${writtenOf(body)}${close}`)
    .replace(/(<!-- decisions: by topic -->\n)([\s\S]*?)(\n<!-- \/decisions -->)/g, (whole, open, body, close) =>
      `${open}${body.split('\n').map((line) => (/^- \[\d+\]/.test(line) ? /^- \[\d+\]/.exec(line)[0] : line)).join('\n')}${close}`,
    )

/** The fingerprint of an English document: what a person wrote of it. */
export const fingerprint = (text) => createHash('sha256').update(withoutGenerated(text)).digest('hex').slice(0, 16)

// --- the shape of a Markdown document ---------------------------------------------------------------------------------------

/** A document's lines, each with whether it is inside a block of code, and its blocks. */
function shapeOf(text) {
  const lines = text.split('\n')
  const blocks = []
  let open = null
  const kinds = lines.map((line, index) => {
    const fence = /^(\s*)(`{3,}|~{3,})(.*)$/.exec(line)
    if (open === null && fence) {
      open = { indent: fence[1].length, fence: fence[2], info: fence[3].trim(), start: index, lines: [] }
      return 'fence'
    }
    if (open !== null && fence && fence[2].startsWith(open.fence[0]) && fence[2].length >= open.fence.length && fence[3].trim() === '') {
      blocks.push({ ...open, end: index })
      open = null
      return 'fence'
    }
    if (open !== null) {
      open.lines.push(line.slice(Math.min(open.indent, line.length - line.trimStart().length)))
      return 'code'
    }
    return 'prose'
  })
  return { lines, kinds, blocks, unclosed: open !== null }
}

/**
 * A text without its HTML tags, read once, character by character: what goes from a "<" to the next ">" is a tag, and a "<"
 * that no ">" closes stays as it is, text.
 */
function withoutTags(text) {
  let kept = ''
  let tag = null
  for (const character of text) {
    if (tag === null && character === '<') tag = character
    else if (tag !== null && character === '>') tag = null
    else if (tag !== null) tag += character
    else kept += character
  }
  return tag === null ? kept : kept + tag
}

/** The text of a heading as it is read: no links' addresses, no HTML tags, no emphasis, no code's backticks. */
const headingText = (raw) =>
  withoutTags(raw.replace(/!?\[([^\]]*)\]\([^)]*\)/g, '$1'))
    .replace(/[*_]{1,3}([^*_]+)[*_]{1,3}/g, '$1')
    .trim()

/** The anchor that GitHub gives a heading. */
export function slug(raw) {
  return headingText(raw)
    .toLowerCase()
    .replace(/`/g, '')
    .replace(/[^\p{L}\p{M}\p{N}\p{Pc} -]/gu, '')
    .replace(/ /g, '-')
}

/** The headings of a document, in order: level, raw text and anchor (GitHub numbers the anchors that repeat). */
function headingsOf(shape) {
  const seen = new Map()
  const found = []
  shape.lines.forEach((line, index) => {
    if (shape.kinds[index] !== 'prose') return
    const heading = /^(#{1,6}) +(.+?) *#*$/.exec(line)
    if (!heading) return
    const base = slug(heading[2])
    const times = seen.get(base) ?? 0
    seen.set(base, times + 1)
    found.push({ level: heading[1].length, text: heading[2], anchor: times === 0 ? base : `${base}-${times}`, line: index })
  })
  return found
}

/**
 * The marks of the commands that write a document, in order, as they must be in both languages. A mark is a comment, kept
 * in English in both: the numbers of a list of what is given are read as English writes them.
 */
function marksOf(text) {
  return all(text, /<!-- (figure|figures|list|diagram|decisions|names|given|coverage:start|coverage:end)\b:? ?([\s\S]*?) ?-->/g).map(
    ([, kind, rest]) => (kind === 'given' ? `given: ${numbersOf(rest, 'en').sort().join(' ')}` : `${kind} ${rest.replace(/\s+/g, ' ').trim()}`),
  )
}

// --- numbers, as each language writes them ----------------------------------------------------------------------------------

const MONTHS = {
  en: ['january', 'february', 'march', 'april', 'may', 'june', 'july', 'august', 'september', 'october', 'november', 'december'],
  es: ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre'],
}
const two = (value) => String(Number(value)).padStart(2, '0')

/** The dates of a text, each said the same way whatever the language, and the text without them. */
function dates(text, language) {
  const found = []
  const month = (name) => two(MONTHS[language].indexOf(name.toLowerCase()) + 1)
  const names = MONTHS[language].join('|')
  const day = (year, mm, dd) => `date ${year ?? '-'}-${mm}-${two(dd)}`
  let rest = text.replace(/\b(\d{4})-(\d{2})-(\d{2})\b/g, (_, year, mm, dd) => (found.push(day(year, mm, dd)), ' '))
  if (language === 'en') {
    // English writes its months with a capital, which keeps "may" the verb out.
    const capitals = MONTHS.en.map((name) => name[0].toUpperCase() + name.slice(1)).join('|')
    rest = rest
      .replace(new RegExp(`\\b(\\d{1,2})\\s+(${capitals})(?:\\s+(\\d{4}))?\\b`, 'g'), (_, dd, name, year) => (found.push(day(year, month(name), dd)), ' '))
      .replace(new RegExp(`\\b(${capitals})\\s+(\\d{1,2})(?:,\\s+(\\d{4}))?\\b`, 'g'), (_, name, dd, year) => (found.push(day(year, month(name), dd)), ' '))
      .replace(new RegExp(`\\b(${capitals})\\s+(\\d{4})\\b`, 'g'), (_, name, year) => (found.push(`month ${year}-${month(name)}`), ' '))
  } else {
    // A date may be broken across two lines, in either language.
    rest = rest
      .replace(new RegExp(`\\b(\\d{1,2})\\s+de\\s+(${names})(?:\\s+de\\s+(\\d{4}))?\\b`, 'g'), (_, dd, name, year) => (found.push(day(year, month(name), dd)), ' '))
      .replace(new RegExp(`\\b(${names})\\s+de\\s+(\\d{4})\\b`, 'g'), (_, name, year) => (found.push(`month ${year}-${month(name)}`), ' '))
  }
  rest = rest.replace(/\b(\d{1,2}):(\d{2})(?::(\d{2})(?:[.,](\d+))?)?\b/g, (_, hours, minutes, seconds, fraction) => {
    found.push(`time ${Number(hours)}:${minutes}${seconds === undefined ? '' : `:${seconds}`}${fraction === undefined ? '' : `.${fraction}`}`)
    return ' '
  })
  return { found, rest }
}

/**
 * The numbers of a text, each as a value: English writes 1,234.5 and Spanish 1.234,5; a name with digits, such as p99, k6,
 * SHA-256 or pacs.008, is not a number; a version, such as 4.4.0, is said as it is.
 */
export function numbersOf(text, language) {
  const { found, rest: undated } = dates(text, language)
  // English says an amount of dollars as $0.204 and an ordinal as 99th; Spanish says USD 0,204 and «percentil 99».
  const rest = language === 'en' ? undated.replace(/\$(?=\d)/g, ' ').replace(/\b(\d+)(?:st|nd|rd|th)\b/g, '$1') : undated
  const pattern =
    language === 'en'
      ? /(?<![\p{L}\p{N}_.,/#@$%-]|[\p{L}]-)(\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)+|\d+)(?![\p{L}\p{N}_])/gu
      : /(?<![\p{L}\p{N}_.,/#@$%-]|[\p{L}]-)(\d{1,3}(?:\.\d{3})+(?:,\d+)?|\d+,\d+|\d+(?:\.\d+)+|\d+)(?![\p{L}\p{N}_])/gu
  for (const [, number] of all(rest, pattern)) {
    if (language === 'en') found.push(/^\d{1,3}(?:,\d{3})+/.test(number) ? number.replace(/,/g, '') : number)
    else if (/^\d{1,3}(?:\.\d{3})+(?:,\d+)?$/.test(number)) found.push(number.replace(/\./g, '').replace(',', '.'))
    else found.push(number.replace(',', '.'))
  }
  return found.map((value) => (/^\d+(?:\.\d+)?$/.test(value) ? String(Number(value)) : value))
}

// --- a document, section by section -------------------------------------------------------------------------------------------

/** What a document holds: its headings, blocks, diagrams, marks, and by section its code, links, pictures and numbers. */
function parse(root, file) {
  const text = read(root, file)
  const language = isSpanish(file) ? 'es' : 'en'
  const shape = shapeOf(text)
  const headings = headingsOf(shape)
  const sections = [{ code: [], links: [], pictures: [], numbers: [] }]
  const starts = new Set(headings.map(({ line }) => line))
  let prose = []
  const close = () => {
    const section = sections.at(-1)
    const joined = prose
      .join('\n')
      .replace(/<!--[\s\S]*?-->/g, ' ')
    const code = all(joined, /(`+)([\s\S]*?[^`])\1(?!`)/g).map(([, , inner]) => inner.trim())
    const withoutCode = joined.replace(/(`+)([\s\S]*?[^`])\1(?!`)/g, ' ')
    for (const [whole, alt, target] of all(withoutCode, /(!?)\[(?:[^\][]|\[[^\]]*\])*\]\(([^)\s]+)(?:\s+"[^"]*")?\)/g)) {
      ;(alt === '!' ? section.pictures : section.links).push(target)
      void whole
    }
    for (const [, target] of all(withoutCode, /<(https?:\/\/[^>\s]+)>/g)) section.links.push(target)
    const read_ = withoutCode
      .replace(/!?\[((?:[^\][]|\[[^\]]*\])*)\]\([^)]*\)/g, ' $1 ')
      .replace(/<https?:\/\/[^>\s]+>/g, ' ')
      .replace(/https?:\/\/\S+/g, ' ')
      .replace(/<[^>]+>/g, ' ')
    section.code.push(...code)
    section.numbers.push(...numbersOf(read_, language))
    prose = []
  }
  shape.lines.forEach((line, index) => {
    if (starts.has(index)) {
      close()
      sections.push({ code: [], links: [], pictures: [], numbers: [] })
      prose.push(line.replace(/^#+ +/, ''))
      return
    }
    if (shape.kinds[index] === 'prose') prose.push(line)
  })
  close()
  const blocks = shape.blocks.filter(({ info }) => !/^mermaid\b/.test(info)).map(({ info, lines }) => `${info}\n${lines.join('\n')}`)
  const diagrams = shape.blocks.filter(({ info }) => /^mermaid\b/.test(info)).map(({ lines }) => lines.find((one) => one.trim() !== '')?.trim().split(/\s+/)[0] ?? '')
  return { file, text, language, shape, headings, sections, blocks, diagrams, marks: marksOf(text) }
}

// --- where a link leads, the same in both languages -------------------------------------------------------------------------

/** A path with its "." and ".." resolved. */
function normal(path) {
  const parts = []
  for (const part of path.split('/')) {
    if (part === '..') parts.pop()
    else if (part !== '' && part !== '.') parts.push(part)
  }
  return parts.join('/')
}

const folderOf = (file) => (file.includes('/') ? file.slice(0, file.lastIndexOf('/')) : '.')

/** The shortest path from one file of the repository to another, as a person writes it. */
function relative(from, to) {
  const folder = folderOf(from) === '.' ? [] : folderOf(from).split('/')
  const parts = to.split('/')
  let common = 0
  while (common < folder.length && common < parts.length - 1 && folder[common] === parts[common]) common += 1
  return [...folder.slice(common).map(() => '..'), ...parts.slice(common)].join('/')
}

const isSpanishFile = (file) => isSpanish(file) || file.startsWith('docs/captures/es/')

/** Where a link of a document leads, said as the English would say it: its file, and its heading by number. */
function destination(root, from, target, state) {
  if (/^[a-z][a-z0-9+.-]*:/i.test(target)) return { said: target }
  const [path, fragment] = target.split('#')
  const file = path === '' ? from.file : normal(`${folderOf(from.file)}/${decodeURI(path)}`)
  const problems = []
  let english = file
  if (isSpanish(from.file)) {
    // A Spanish document leads to the Spanish of what has one: a document, a drawing, a chart or a capture.
    const mirrored = spanishOf(file)
    if (isSpanish(file) || file.startsWith('docs/captures/es/')) english = englishOf(file) ?? file
    else if (mirrored !== null && existsSync(`${root}/${mirrored}`)) problems.push(`it leads to ${file}, in English, which has its Spanish (${mirrored}): make reference leads it there`)
  } else if (isSpanish(file) || file.startsWith('docs/captures/es/')) problems.push(`it leads to ${file}, in Spanish`)
  let heading = fragment === undefined ? '' : `#${fragment}`
  if (fragment !== undefined && file.endsWith('.md') && existsSync(`${root}/${file}`)) {
    const at = state.headingsOf(file).findIndex(({ anchor }) => anchor === decodeURIComponent(fragment))
    heading = at < 0 ? `#${fragment} (no such heading)` : `#heading-${at}`
  }
  return { said: `${english}${heading}`, problems }
}

// --- the links of a Spanish document, led to the Spanish of what they lead to (make reference) --------------------------------

const LINK = /(!?\[(?:[^\][]|\[[^\]]*\])*\]\()([^)\s]+)((?:\s+"[^"]*")?\))/g
const PAIR_LINE = /^\[English\]\([^)]*\) <!-- source: sha256 /

/**
 * A Spanish document with each of its links and pictures led to the Spanish of what it shows, where there is one: a
 * document, a drawing, a chart or a capture, at the same heading by number. A link may be written as its English is, from
 * the English's folder, as a translation starts; once led, it is read from its own. Code, in a block or a span, is left as
 * it is, and so is a link that leads nowhere: the checks say so.
 */
function led(root, file, headingsOf) {
  const english = englishOf(file)
  const there = (path) => path !== '' && existsSync(`${root}/${path}`)
  const anchors = (path) => (path.endsWith('.md') && there(path) ? headingsOf(path).map(({ anchor }) => anchor) : [])
  const lead = (target) => {
    if (/^[a-z][a-z0-9+.-]*:/i.test(target)) return target
    const at = target.indexOf('#')
    const [path, fragment] = at < 0 ? [target, undefined] : [target.slice(0, at), target.slice(at + 1)]
    const fromHere = path === '' ? file : normal(`${folderOf(file)}/${decodeURI(path)}`)
    const fromEnglish = path === '' ? english : normal(`${folderOf(english)}/${decodeURI(path)}`)
    // Read from its own folder, a link leads to Spanish, or to English that has none; else it was written from the English's.
    const asLed = there(fromHere) && (isSpanishFile(fromHere) || !there(spanishOf(fromHere) ?? ''))
    // A link that leads, from its own folder, to an English document that has its Spanish now is read from its own too.
    const written = path === '' ? file : asLed || (there(fromHere) && !there(fromEnglish)) ? fromHere : there(fromEnglish) ? fromEnglish : null
    if (written === null) return target
    const identity = isSpanishFile(written) ? (englishOf(written) ?? written) : written
    const mirrored = spanishOf(identity)
    const goal = mirrored !== null && there(mirrored) ? mirrored : identity
    let heading = ''
    if (fragment !== undefined) {
      const wanted = decodeURIComponent(fragment)
      const other = isSpanishFile(written) ? identity : (mirrored ?? identity)
      const index = [anchors(written), anchors(other)].map((list) => list.indexOf(wanted)).find((found) => found >= 0) ?? -1
      heading = `#${index >= 0 ? (anchors(goal)[index] ?? fragment) : fragment}`
    }
    return `${goal === file ? '' : relative(file, goal)}${heading}`
  }
  const shape = shapeOf(read(root, file))
  return shape.lines
    .map((line, index) => {
      if (shape.kinds[index] !== 'prose' || PAIR_LINE.test(line)) return line
      // A link whose text is code is led; what is written inside code, even if it looks like a link, is not.
      const spans = all(line, /(`+)[\s\S]*?[^`]\1(?!`)/g).map((span) => [span.index, span.index + span[0].length])
      const inCode = (at) => spans.some(([start, end]) => at >= start && at < end)
      return line.replace(LINK, (whole, open, target, close, at) => (inCode(at) ? whole : `${open}${lead(target)}${close}`))
    })
    .join('\n')
}

// --- the texts of the panel and of the captures --------------------------------------------------------------------------------

const PLURAL = /_(zero|one|two|few|many|other)$/

function flatten(value, prefix = '') {
  if (typeof value === 'string') return [[prefix, value]]
  return Object.entries(value).flatMap(([key, inner]) => flatten(inner, prefix === '' ? key : `${prefix}.${key}`))
}

/** The places for values of a text, in i18next's form, and the tags of its components. */
const placesOf = (text) => [...new Set([...all(text, /\{\{\s*([\w.-]+)[^}]*\}\}/g).map(([, name]) => name), ...all(text, /<\/?(\d+)>/g).map(([whole]) => whole)])].sort().join(' ')

function textsFindings(root) {
  const found = []
  for (const folder of TEXTS) {
    if (!existsSync(`${root}/${folder}`)) continue
    const languages = readdirSync(`${root}/${folder}`).filter((name) => name.endsWith('.json')).map((name) => name.slice(0, -5)).sort()
    if (!languages.includes('en')) continue
    const keys = Object.fromEntries(languages.map((language) => [language, new Map(flatten(JSON.parse(read(root, `${folder}/${language}.json`))))]))
    const bases = (language) => {
      const found_ = new Map()
      for (const key of keys[language].keys()) {
        const plural = PLURAL.exec(key)
        const base = plural ? key.slice(0, plural.index) : key
        if (!found_.has(base)) found_.set(base, new Set())
        if (plural) found_.get(base).add(plural[1])
      }
      return found_
    }
    const english = bases('en')
    for (const language of languages.filter((one) => one !== 'en')) {
      const where = `${folder}/${language}.json`
      const other = bases(language)
      const categories = new Intl.PluralRules(language).resolvedOptions().pluralCategories
      for (const base of english.keys()) if (!other.has(base)) found.push(`${where}: it has no ${base}, which en.json has`)
      for (const base of other.keys()) if (!english.has(base)) found.push(`${where}: it has ${base}, which en.json has not`)
      for (const [base, forms] of other) {
        const englishForms = english.get(base)
        if (englishForms === undefined) continue
        if (englishForms.size === 0 && forms.size > 0) found.push(`${where}: ${base} has plural forms, and in en.json it has none`)
        if (englishForms.size > 0) {
          const needed = categories.filter((category) => category !== 'zero' || englishForms.has('zero'))
          const wanted = new Set([...needed, ...(englishForms.has('zero') ? ['zero'] : [])])
          for (const category of wanted) if (!forms.has(category)) found.push(`${where}: ${base} has no form ${category}, which ${language} needs`)
          for (const category of forms) if (!wanted.has(category)) found.push(`${where}: ${base} has a form ${category}, which ${language} does not use`)
        }
        for (const form of forms.size === 0 ? [null] : forms) {
          const key = form === null ? base : `${base}_${form}`
          const englishKey = form === null ? base : `${base}_${englishForms.has(form) ? form : 'other'}`
          if (!keys.en.has(englishKey) || !keys[language].has(key)) continue
          const said = placesOf(keys[language].get(key))
          const englishSaid = placesOf(keys.en.get(englishKey))
          // A form for one may say "one" where the others say {{count}}: what it says beyond the count must be the same.
          const less = (places) => places.split(' ').filter((one) => one !== 'count').join(' ')
          if (said !== englishSaid && !(form === 'one' && less(said) === less(englishSaid))) {
            found.push(`${where}: ${key} has the places ${said || '(none)'}, and en.json's ${englishKey} has ${englishSaid || '(none)'}`)
          }
        }
      }
    }
  }
  return found
}

// --- all of it ------------------------------------------------------------------------------------------------------------------

const same = (one, other) => JSON.stringify([...one].sort()) === JSON.stringify([...other].sort())

/** What one has and the other has not, each said once: "+x" in the Spanish only, "-x" in the English only. */
function difference(english, spanish) {
  const count = (list) => list.reduce((map, item) => map.set(item, (map.get(item) ?? 0) + 1), new Map())
  const [one, other] = [count(english), count(spanish)]
  const said = []
  for (const [item, times] of one) if ((other.get(item) ?? 0) < times) said.push(`-${item}`)
  for (const [item, times] of other) if ((one.get(item) ?? 0) < times) said.push(`+${item}`)
  return said.slice(0, 6).join(', ') + (said.length > 6 ? ', …' : '')
}

export function findings(root) {
  const found = []
  const { english, spanish } = documentsOf(root)
  const pending = untranslated(root)
  const cache = new Map()
  const parsed = (file) => {
    if (!cache.has(file)) cache.set(file, parse(root, file))
    return cache.get(file)
  }
  const state = { english: new Set(english), pending, headingsOf: (file) => parsed(file).headings }
  for (const [entry, reason] of pending) {
    // An entry is a document, or a folder (its name ends in /): every document under it that has no Spanish yet.
    const under = entry.endsWith('/') ? english.filter((file) => file.startsWith(entry)) : english.filter((file) => file === entry)
    if (under.length === 0) found.push(`${UNTRANSLATED}: ${entry} is not an English document, nor a folder of them`)
    else if (under.every((file) => existsSync(`${root}/${spanishOf(file)}`))) found.push(`${UNTRANSLATED}: ${entry} has its Spanish now: take it off the list`)
    if (reason === '') found.push(`${UNTRANSLATED}: ${entry} has no reason`)
  }
  const waits = (file) => [...pending.keys()].some((entry) => entry === file || (entry.endsWith('/') && file.startsWith(entry)))
  for (const file of spanish) {
    const original = englishOf(file)
    if (original === null || !existsSync(`${root}/${original}`)) found.push(`${file}: a Spanish document with no English, ${original}`)
  }
  for (const file of english) {
    const pair = spanishOf(file)
    const there = existsSync(`${root}/${pair}`)
    const en = parsed(file)
    const firstLine = (doc) => {
      const at = doc.shape.lines.findIndex((line, index) => index > 0 && line.trim() !== '' && doc.shape.kinds[index] === 'prose')
      return { at, line: at < 0 ? '' : doc.shape.lines[at] }
    }
    if (!there) {
      if (!waits(file)) found.push(`${file}: it has no Spanish, ${pair}, and is not in ${UNTRANSLATED}`)
      continue
    }
    const es = parsed(pair)
    // Each links its pair right under its title; the Spanish carries the fingerprint of the English it says.
    if (!/^# /.test(en.shape.lines[0] ?? '')) found.push(`${file}: its first line is not its title`)
    if (!/^# /.test(es.shape.lines[0] ?? '')) found.push(`${pair}: its first line is not its title`)
    const toSpanish = `[Español](${relative(file, pair)})`
    if (firstLine(en).line !== toSpanish) found.push(`${file}: the line under its title is not ${toSpanish}`)
    const toEnglish = `[English](${relative(pair, file)})`
    const { line } = firstLine(es)
    const stamp = FINGERPRINT.exec(line)
    if (!line.startsWith(`${toEnglish} <!-- source: sha256 `) || stamp === null) {
      found.push(`${pair}: the line under its title is not ${toEnglish} <!-- source: sha256 <fingerprint> -->`)
    } else if (stamp[1] !== fingerprint(en.text)) {
      found.push(`${pair}: ${file} changed after it was translated: carry the change across, then make fingerprint DOCUMENTS=${pair}`)
    }
    // The same headings, levels and order; the same blocks of code, diagrams and marks.
    if (en.headings.length !== es.headings.length) found.push(`${pair}: ${es.headings.length} headings, and ${file} has ${en.headings.length}`)
    en.headings.forEach((heading, at) => {
      const other = es.headings[at]
      if (other === undefined) return
      if (other.level !== heading.level) found.push(`${pair}: heading ${at + 1} ("${other.text}") is of level ${other.level}, and in English of ${heading.level}`)
    })
    if (en.blocks.length !== es.blocks.length) found.push(`${pair}: ${es.blocks.length} blocks of code, and ${file} has ${en.blocks.length}`)
    else en.blocks.forEach((block, at) => block !== es.blocks[at] && found.push(`${pair}: block of code ${at + 1} is not the English's`))
    if (!same(en.diagrams, es.diagrams) || en.diagrams.join() !== es.diagrams.join()) found.push(`${pair}: its diagrams (${es.diagrams.join(', ') || 'none'}) are not the English's (${en.diagrams.join(', ') || 'none'})`)
    if (en.marks.join('\n') !== es.marks.join('\n')) found.push(`${pair}: the marks of the commands that write it are not the English's (${difference(en.marks, es.marks)})`)
    if (es.shape.unclosed) found.push(`${pair}: a block of code has no end`)
    // Section by section: the same code, links, pictures and numbers.
    const sections = Math.min(en.sections.length, es.sections.length)
    for (let at = 0; at < sections; at += 1) {
      const where = at === 0 ? 'before its first heading' : `under "${es.headings[at - 1].text}"`
      const [one, other] = [en.sections[at], es.sections[at]]
      // The line under the title is the pair's, said apart.
      const links = (doc, section, index) =>
        section.links
          .filter((target, place) => !(index === 1 && place === 0 && /^(?:\.\.\/)*(?:es\/)?[\w./-]+\.md$/.test(target) && firstLine(doc).line.includes(`(${target})`)))
          .map((target) => destination(root, doc, target, state))
      const [enLinks, esLinks] = [links(en, one, at), links(es, other, at)]
      const whereInEnglish = at === 0 ? 'before its first heading' : `under "${en.headings[at - 1].text}"`
      for (const { problems = [] } of enLinks) for (const problem of problems) found.push(`${file}: ${whereInEnglish}, ${problem}`)
      for (const { problems = [] } of esLinks) for (const problem of problems) found.push(`${pair}: ${where}, ${problem}`)
      if (!same(one.code, other.code)) found.push(`${pair}: ${where}, the code is not the English's (${difference(one.code, other.code)})`)
      if (!same(enLinks.map(({ said }) => said), esLinks.map(({ said }) => said))) found.push(`${pair}: ${where}, the links are not the English's (${difference(enLinks.map(({ said }) => said), esLinks.map(({ said }) => said))})`)
      const pictures = (doc, section) => section.pictures.map((target) => destination(root, doc, target, state))
      const [enPictures, esPictures] = [pictures(en, one), pictures(es, other)]
      for (const { problems = [] } of esPictures) for (const problem of problems) found.push(`${pair}: ${where}, ${problem}`)
      if (!same(enPictures.map(({ said }) => said), esPictures.map(({ said }) => said))) found.push(`${pair}: ${where}, the pictures are not the English's (${difference(enPictures.map(({ said }) => said), esPictures.map(({ said }) => said))})`)
      if (!same(one.numbers, other.numbers)) found.push(`${pair}: ${where}, the numbers are not the English's (${difference(one.numbers, other.numbers)})`)
    }
  }
  return [...found, ...textsFindings(root)]
}

if (import.meta.main) {
  const [first, ...rest] = process.argv.slice(2)
  if (first === '--stamp') {
    for (const file of rest) {
      const original = englishOf(file)
      if (original === null || !existsSync(original) || !existsSync(file)) {
        console.error(`${file}: not a Spanish document with its English`)
        process.exitCode = 1
        continue
      }
      // A new pair: the English gets its link to the Spanish right under its title, before its fingerprint is taken.
      const toSpanish = `[Español](${relative(original, file)})`
      const english = readFileSync(original, 'utf8')
      const lines = english.split('\n')
      if (/^# /.test(lines[0] ?? '') && !lines.slice(1, 4).includes(toSpanish)) {
        writeFileSync(original, [lines[0], '', toSpanish, ...lines.slice(1)].join('\n'))
        console.log(`${original}: it links its Spanish, ${file}`)
      }
      const text = readFileSync(file, 'utf8')
      const stamped = text.replace(FINGERPRINT, `<!-- source: sha256 ${fingerprint(readFileSync(original, 'utf8'))} -->`)
      if (stamped === text && !FINGERPRINT.test(text)) {
        console.error(`${file}: it has no <!-- source: sha256 ... --> under its title`)
        process.exitCode = 1
      } else if (stamped !== text) {
        writeFileSync(file, stamped)
        console.log(`${file}: the fingerprint of ${original} is written`)
      }
    }
  } else if (first === '--links') {
    const cache = new Map()
    const headings = (file) => {
      if (!cache.has(file)) cache.set(file, headingsOf(shapeOf(read('.', file))))
      return cache.get(file)
    }
    for (const file of documentsOf('.').spanish) {
      const now = led('.', file, headings)
      if (now !== read('.', file)) {
        writeFileSync(file, now)
        console.log(`${file}: its links lead to the Spanish of what they show`)
      }
    }
  } else {
    const root = first ?? '.'
    const { english, spanish } = documentsOf(root)
    report(`${spanish.length} Spanish documents say what their English ones say (${english.length - spanish.length} English ones wait in ${UNTRANSLATED}), and the texts of each language have the other's keys`, findings(root))
  }
}
