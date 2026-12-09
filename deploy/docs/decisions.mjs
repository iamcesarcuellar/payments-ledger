// The register of the decision records (ADR 279), in each language (ADR 282). Plain Node, no package, from the repository's root.
//   node deploy/docs/decisions.mjs           writes the indexes' tables from the records, in English and in Spanish: by number,
//                                            and by topic (where each record's topic is the only thing written by hand), with
//                                            each record's title, link and status;
//   node deploy/docs/decisions.mjs --check   writes nothing, and fails when the register is not in order.
// In order means, in each language: the records are numbered from 1 with no gap and no number twice; each heading carries its
// file's number; each status line has one form (accepted, or superseded by; then supersedes, amends and amended by, each
// record linked to its file); each of those has its counterpart in the other record, and no state contradicts another; the
// index by number lists every record once, in order, with its title and its status; the index by topic lists every record
// once; and the page of the decisions to read first names twenty records, each once, each with its line. And between the two
// languages: each Spanish record says the status of its English one, and the Spanish pages list the same records under the
// same topics, and the same twenty to read first in the same order.
import { existsSync, readdirSync, writeFileSync } from 'node:fs'
import { read, report } from './documents.mjs'

/** What each language writes of a record's status, and of its indexes. */
const LANGUAGES = {
  en: {
    folder: 'docs/adr',
    status: '- Status: ',
    accepted: 'accepted',
    supersededBy: 'superseded by',
    clauses: { supersedes: 'supersedes', amends: 'amends', amendedBy: 'amended by' },
    and: 'and',
    header: ['No.', 'Decision', 'Status'],
    shown: { accepted: 'Accepted', supersededBy: 'Superseded by' },
  },
  es: {
    folder: 'docs/es/adr',
    status: '- Estado: ',
    accepted: 'aceptada',
    supersededBy: 'reemplazada por',
    clauses: { supersedes: 'reemplaza', amends: 'modifica', amendedBy: 'modificada por' },
    and: 'y',
    header: ['N.º', 'Decisión', 'Estado'],
    shown: { accepted: 'Aceptada', supersededBy: 'Reemplazada por' },
  },
}
const RELATIONS = ['supersedes', 'amends', 'amendedBy']
const FIRST_COUNT = 20
const RECORD = /^(\d{4})-[a-z0-9]+(?:-[a-z0-9]+)*\.md$/
const LINK = /\[ADR (\d+)\]\(([^)]+)\)/g
const all = (text, pattern) => [...text.matchAll(pattern)]

const indexOf = (words) => `${words.folder}/README.md`
const firstOf = (words) => `${words.folder}/read-first.md`

/** A list as the records write it: "A", "A and B", "A, B and C" ("A, B y C" in Spanish). */
const listed = (items, words) => (items.length < 2 ? items.join('') : `${items.slice(0, -1).join(', ')} ${words.and} ${items.at(-1)}`)

/** A record's status line, joined when it runs onto the next lines, up to the date. */
function statusLine(text, words) {
  const lines = text.split('\n')
  const start = lines.findIndex((line) => line.startsWith(words.status))
  if (start < 0) return null
  const end = lines.findIndex((line, at) => at > start && (line.startsWith('- ') || line.trim() === ''))
  return lines
    .slice(start, end < 0 ? undefined : end)
    .map((line) => line.trim())
    .join(' ')
    .slice(words.status.length)
}

/** The records of a list of links: each number with the file it links, and whether nothing else is written there. */
function linksOf(text, words) {
  const found = all(text, LINK)
  const links = found.map(([, number, file]) => ({ number: Number(number), file }))
  return { links, clean: links.length > 0 && text.trim() === listed(found.map(([whole]) => whole), words) }
}

/** What a status line says, or what is wrong with it. */
function parseStatus(line, words) {
  const [first, ...rest] = line.split('; ')
  const status = { state: null, supersededBy: [], supersedes: [], amends: [], amendedBy: [], problems: [] }
  const said = RELATIONS.map((relation) => words.clauses[relation])
  if (first === words.accepted) status.state = 'accepted'
  else if (first.startsWith(`${words.supersededBy} `)) {
    status.state = 'superseded'
    const { links, clean } = linksOf(first.slice(words.supersededBy.length + 1), words)
    if (!clean) status.problems.push(`"${first}" is not a list of linked records`)
    status.supersededBy = links
  } else status.problems.push(`it begins "${first}", not "${words.accepted}" or "${words.supersededBy}"`)
  let last = -1
  for (const clause of rest) {
    const at = said.findIndex((one) => clause.startsWith(`${one} `))
    if (at < 0) {
      status.problems.push(`"${clause}" is not ${said.map((one) => `"${one}"`).join(', ')}`)
      continue
    }
    if (at <= last) status.problems.push(`"${said[at]}" comes out of its order (${said.join(', ')})`)
    last = at
    const { links, clean } = linksOf(clause.slice(said[at].length + 1), words)
    if (!clean) status.problems.push(`"${clause}" is not a list of linked records`)
    status[RELATIONS[at]] = links
  }
  return status
}

/** Every record of a language's folder, with what it says of itself. */
export function records(root, words = LANGUAGES.en) {
  return readdirSync(`${root}/${words.folder}`)
    .filter((file) => /^\d{4}-/.test(file))
    .sort()
    .map((file) => {
      const text = read(root, `${words.folder}/${file}`)
      const heading = /^# (\d+)\. (.+)$/.exec(text.split('\n')[0])
      const line = statusLine(text, words)
      return {
        file,
        number: Number(file.slice(0, 4)),
        named: RECORD.test(file),
        heading: heading ? { number: Number(heading[1]), title: heading[2].trim() } : null,
        line,
        status: line === null ? null : parseStatus(line, words),
      }
    })
}

/** A record's status as the index says it: its state first, then the records it names, by number. */
function indexStatus({ status }, words) {
  const numbers = (links) => listed(links.map(({ number }) => String(number)), words)
  const parts = [status.state === 'superseded' ? `${words.shown.supersededBy} ${numbers(status.supersededBy)}` : words.shown.accepted]
  for (const relation of RELATIONS) if (status[relation].length) parts.push(`${words.clauses[relation]} ${numbers(status[relation])}`)
  return parts.join('; ')
}

const indexRow = (record, words) => `| [${record.number}](${record.file}) | ${record.heading.title} | ${indexStatus(record, words)} |`
const topicRow = (record) => `- [${record.number}](${record.file}) ${record.heading.title}`

/** The index's table of the records by number, between its marks. */
const NUMBERS = /(<!-- decisions: by number -->\n)([\s\S]*?)(\n<!-- \/decisions -->)/
/** The index's records by topic: a heading for each topic, and a line for each record. */
const TOPICS = /(<!-- decisions: by topic -->\n)([\s\S]*?)(\n<!-- \/decisions -->)/

function numbersTable(list, words) {
  return [`| ${words.header.join(' | ')} |`, '| --- | --- | --- |', ...list.map((record) => indexRow(record, words))].join('\n')
}

/** The records by topic as written: each topic with the numbers of its records, in the order written. */
function topicsWritten(text) {
  const body = TOPICS.exec(text)?.[2]
  if (body === undefined) return null
  const topics = []
  for (const line of body.split('\n')) {
    if (line.startsWith('### ')) topics.push({ heading: line, numbers: [] })
    const found = /^- \[(\d+)\]/.exec(line)
    if (found && topics.length) topics.at(-1).numbers.push(Number(found[1]))
  }
  return topics
}

function topicsBody(topics, byNumber) {
  return topics
    .map(({ heading, numbers }) => [heading, '', ...numbers.map((number) => (byNumber.has(number) ? topicRow(byNumber.get(number)) : `- [${number}]`))].join('\n'))
    .join('\n\n')
}

/** The files the page of the decisions to read first names, in its order, or null when there is no such page. */
function firstNamed(root, words) {
  if (!existsSync(`${root}/${firstOf(words)}`)) return null
  return read(root, firstOf(words))
    .split('\n')
    .filter((line) => /^\d+\. /.test(line))
    .map((line) => /^\d+\. \[[^\]]+\]\(([^)]+)\)/.exec(line)?.[1] ?? line)
}

/** What is wrong with each record of a language, on its own: its file's name, its heading and the form of its status. */
function recordFindings(root, words) {
  const found = []
  const numbers = new Set()
  for (const record of records(root, words)) {
    const where = `${words.folder}/${record.file}`
    if (!record.named) found.push(`${where}: a record's file is its number in four digits and words in lower case, with dashes`)
    if (numbers.has(record.number)) found.push(`${where}: the number ${record.number} is taken twice`)
    numbers.add(record.number)
    if (record.heading === null) found.push(`${where}: its first line is not "# <number>. <title>"`)
    else if (record.heading.number !== record.number) found.push(`${where}: its heading says ${record.heading.number}`)
    if (record.status === null) found.push(`${where}: it has no line "${words.status}"`)
    else for (const problem of record.status.problems) found.push(`${where}: its status: ${problem}`)
  }
  return found
}

/** The findings of one language's records and pages. */
function languageFindings(root, words) {
  const found = recordFindings(root, words)
  const folder = words.folder
  const index = indexOf(words)
  const firstPage = firstOf(words)
  const list = records(root, words)
  const byNumber = new Map(list.map((record) => [record.number, record]))
  const last = Math.max(0, ...list.map((record) => record.number))
  for (let number = 1; number <= last; number += 1) {
    if (!byNumber.has(number)) found.push(`${folder}: no record has the number ${number}`)
  }
  // Each link names a record and its file; each relation has its counterpart; no state contradicts another.
  const counterpart = { supersededBy: 'supersedes', supersedes: 'supersededBy', amends: 'amendedBy', amendedBy: 'amends' }
  const said = { supersededBy: 'is superseded by', supersedes: 'supersedes', amends: 'amends', amendedBy: 'is amended by' }
  for (const record of list.filter(({ status }) => status !== null)) {
    const where = `${folder}/${record.file}`
    for (const relation of Object.keys(counterpart)) {
      for (const { number, file } of record.status[relation]) {
        const other = byNumber.get(number)
        if (other === undefined) {
          found.push(`${where}: it says it ${said[relation]} ADR ${number}, which does not exist`)
          continue
        }
        if (file !== other.file) found.push(`${where}: its link to ADR ${number} goes to ${file}, not ${other.file}`)
        if (number === record.number) found.push(`${where}: it names itself`)
        if (other.status !== null && !other.status[counterpart[relation]].some((link) => link.number === record.number)) {
          found.push(`${where}: it ${said[relation]} ADR ${number}, and ADR ${number} does not say that it ${said[counterpart[relation]]} ADR ${record.number}`)
        }
      }
    }
    for (const relation of ['amends', 'supersedes']) {
      for (const { number } of record.status[relation]) {
        if (record.status.amendedBy.some((link) => link.number === number) || record.status.supersededBy.some((link) => link.number === number)) {
          found.push(`${where}: it ${said[relation]} ADR ${number}, which changes it too`)
        }
      }
    }
  }
  // The index.
  if (!existsSync(`${root}/${index}`)) return [...found, `${index}: it does not exist`]
  const text = read(root, index)
  const complete = list.every(({ heading, status }) => heading !== null && status !== null)
  const numbers = NUMBERS.exec(text)
  if (numbers === null) found.push(`${index}: it has no marks of the records by number`)
  else if (complete && numbers[2] !== numbersTable(list, words)) {
    const rows = numbers[2].split('\n').slice(2)
    const missing = list.filter((record) => !rows.includes(indexRow(record, words))).map(({ number }) => number)
    found.push(`${index}: the records by number are not what the records say (${missing.length ? `ADR ${missing.slice(0, 10).join(', ')}` : 'their order'}; make reference writes them)`)
  }
  const topics = topicsWritten(text)
  if (topics === null) found.push(`${index}: it has no marks of the records by topic`)
  else {
    const counted = new Map()
    for (const { heading, numbers: those } of topics) {
      if (those.length === 0) found.push(`${index}: the topic "${heading.slice(4)}" has no record`)
      for (const number of those) counted.set(number, (counted.get(number) ?? 0) + 1)
    }
    for (const record of list) {
      const times = counted.get(record.number) ?? 0
      if (times !== 1) found.push(`${index}: ADR ${record.number} is under ${times} topics, not one`)
    }
    for (const number of counted.keys()) if (!byNumber.has(number)) found.push(`${index}: ADR ${number}, under a topic, does not exist`)
    if (complete && TOPICS.exec(text)[2] !== topicsBody(topics, byNumber)) found.push(`${index}: a record by topic does not carry its title and its link (make reference writes them)`)
  }
  // The decisions to read first.
  if (!existsSync(`${root}/${firstPage}`)) return [...found, `${firstPage}: it does not exist`]
  const items = read(root, firstPage)
    .split('\n')
    .filter((line) => /^\d+\. /.test(line))
  const named = firstNamed(root, words)
  if (items.length !== FIRST_COUNT) found.push(`${firstPage}: it names ${items.length} records, not ${FIRST_COUNT}`)
  items.forEach((line, at) => {
    const file = named[at]
    const record = list.find((one) => one.file === file)
    if (record === undefined) found.push(`${firstPage}: "${line.slice(0, 60)}" does not link a record`)
    else if (named.indexOf(file) !== at) found.push(`${firstPage}: ADR ${record.number} is named twice`)
    else if (record.heading !== null && !line.includes(`[${record.number}. ${record.heading.title}](`)) {
      found.push(`${firstPage}: ADR ${record.number} is not named by its heading, "${record.number}. ${record.heading.title}"`)
    }
    if (!/\)[^)]*: \S.{20,}/.test(line)) found.push(`${firstPage}: "${line.slice(0, 60)}" says nothing of what was at stake`)
  })
  return found
}

/** What the Spanish says that its English does not: another status, or other records under a topic or to read first. */
function pairFindings(root) {
  const [en, es] = [LANGUAGES.en, LANGUAGES.es]
  const found = []
  const english = new Map(records(root, en).map((record) => [record.file, record]))
  const numbers = (links) => links.map(({ number }) => number).join(',')
  for (const record of records(root, es)) {
    const original = english.get(record.file)
    if (original === undefined || original.status === null || record.status === null) continue
    const same =
      original.status.state === record.status.state &&
      ['supersededBy', ...RELATIONS].every((relation) => numbers(original.status[relation]) === numbers(record.status[relation]))
    if (!same) found.push(`${es.folder}/${record.file}: its status is not that of ${en.folder}/${record.file}`)
  }
  if (existsSync(`${root}/${indexOf(es)}`)) {
    const shape = (text) => (topicsWritten(text) ?? []).map(({ numbers: those }) => those.join(',')).join(' / ')
    if (shape(read(root, indexOf(es))) !== shape(read(root, indexOf(en)))) found.push(`${indexOf(es)}: its topics do not hold the records that the English topics hold, in their order`)
  }
  const first = firstNamed(root, es)
  if (first !== null && first.join(' ') !== (firstNamed(root, en) ?? []).join(' ')) found.push(`${firstOf(es)}: it does not name the English page's records, in their order`)
  return found
}

/** The languages whose records are there. */
const present = (root) => Object.values(LANGUAGES).filter((words) => existsSync(`${root}/${words.folder}`))

export function findings(root) {
  const languages = present(root)
  // A translation's register is checked whole once its index is written: until then, each of its records on its own.
  const whole = (words) => words === LANGUAGES.en || existsSync(`${root}/${indexOf(words)}`)
  return [
    ...languages.flatMap((words) => (whole(words) ? languageFindings(root, words) : recordFindings(root, words))),
    ...(languages.includes(LANGUAGES.es) ? pairFindings(root) : []),
  ]
}

/** A language's index with its tables written from the records; the topics keep the records written under them. */
export function written(root, words = LANGUAGES.en) {
  const list = records(root, words)
  const byNumber = new Map(list.map((record) => [record.number, record]))
  const index = read(root, indexOf(words))
  if (list.some(({ heading, status }) => heading === null || status === null)) return index
  const topics = topicsWritten(index)
  return index
    .replace(NUMBERS, (whole, open, body, close) => `${open}${numbersTable(list, words)}${close}`)
    .replace(TOPICS, (whole, open, body, close) => `${open}${topicsBody(topics ?? [], byNumber)}${close}`)
}

if (import.meta.main) {
  if (!process.argv.includes('--check')) {
    for (const words of present('.')) {
      if (!existsSync(indexOf(words))) continue
      const now = written('.', words)
      if (now !== read('.', indexOf(words))) {
        writeFileSync(indexOf(words), now)
        console.log(`${indexOf(words)}: the records' indexes are written`)
      }
    }
  }
  report('the decision records are numbered, linked both ways and in their indexes, in each language', findings('.'))
}
