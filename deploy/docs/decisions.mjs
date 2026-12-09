// The register of the decision records (ADR 279). Plain Node, no package, from the repository's root.
//   node deploy/docs/decisions.mjs           writes the index's tables from the records: by number, and by topic (where each
//                                            record's topic is the only thing written by hand), with each record's title,
//                                            link and status;
//   node deploy/docs/decisions.mjs --check   writes nothing, and fails when the register is not in order.
// In order means: the records are numbered from 1 with no gap and no number twice; each heading carries its file's number;
// each status line has one form (accepted, or superseded by; then supersedes, amends and amended by, each record linked to
// its file); each of those has its counterpart in the other record, and no state contradicts another; the index by number
// lists every record once, in order, with its title and its status; the index by topic lists every record once; and the
// page of the decisions to read first names twenty records, each once, each with its line.
import { readdirSync, writeFileSync } from 'node:fs'
import { read, report } from './documents.mjs'

const FOLDER = 'docs/adr'
const INDEX = `${FOLDER}/README.md`
const FIRST = `${FOLDER}/read-first.md`
const FIRST_COUNT = 20
const RECORD = /^(\d{4})-[a-z0-9]+(?:-[a-z0-9]+)*\.md$/
const LINK = /\[ADR (\d+)\]\(([^)]+)\)/g
const CLAUSES = ['supersedes', 'amends', 'amended by']
const all = (text, pattern) => [...text.matchAll(pattern)]

/** A list as the records write it: "A", "A and B", "A, B and C". */
const listed = (items) => (items.length < 2 ? items.join('') : `${items.slice(0, -1).join(', ')} and ${items.at(-1)}`)

/** A record's status line, joined when it runs onto the next lines, up to the date. */
function statusLine(text) {
  const lines = text.split('\n')
  const start = lines.findIndex((line) => line.startsWith('- Status: '))
  if (start < 0) return null
  const end = lines.findIndex((line, at) => at > start && (line.startsWith('- ') || line.trim() === ''))
  return lines
    .slice(start, end < 0 ? undefined : end)
    .map((line) => line.trim())
    .join(' ')
    .slice('- Status: '.length)
}

/** The records of a list of links: each number with the file it links, and whether nothing else is written there. */
function linksOf(text) {
  const found = all(text, LINK)
  const links = found.map(([, number, file]) => ({ number: Number(number), file }))
  const written = found.map(([whole]) => whole)
  const listed = written.length < 2 ? written.join('') : `${written.slice(0, -1).join(', ')} and ${written.at(-1)}`
  return { links, clean: links.length > 0 && text.trim() === listed }
}

/** What a status line says, or what is wrong with it. */
function parseStatus(line) {
  const [first, ...rest] = line.split('; ')
  const status = { state: null, supersededBy: [], supersedes: [], amends: [], amendedBy: [], problems: [] }
  if (first === 'accepted') status.state = 'accepted'
  else if (first.startsWith('superseded by ')) {
    status.state = 'superseded'
    const { links, clean } = linksOf(first.slice('superseded by '.length))
    if (!clean) status.problems.push(`"${first}" is not a list of linked records`)
    status.supersededBy = links
  } else status.problems.push(`it begins "${first}", not "accepted" or "superseded by"`)
  let last = -1
  for (const clause of rest) {
    const kind = CLAUSES.find((one) => clause.startsWith(`${one} `))
    if (kind === undefined) {
      status.problems.push(`"${clause}" is not "supersedes", "amends" or "amended by"`)
      continue
    }
    if (CLAUSES.indexOf(kind) <= last) status.problems.push(`"${kind}" comes out of its order (supersedes, amends, amended by)`)
    last = CLAUSES.indexOf(kind)
    const { links, clean } = linksOf(clause.slice(kind.length + 1))
    if (!clean) status.problems.push(`"${clause}" is not a list of linked records`)
    status[{ supersedes: 'supersedes', amends: 'amends', 'amended by': 'amendedBy' }[kind]] = links
  }
  return status
}

/** Every record of the folder, with what it says of itself. */
export function records(root) {
  return readdirSync(`${root}/${FOLDER}`)
    .filter((file) => /^\d{4}-/.test(file))
    .sort()
    .map((file) => {
      const text = read(root, `${FOLDER}/${file}`)
      const heading = /^# (\d+)\. (.+)$/.exec(text.split('\n')[0])
      const line = statusLine(text)
      return {
        file,
        number: Number(file.slice(0, 4)),
        named: RECORD.test(file),
        heading: heading ? { number: Number(heading[1]), title: heading[2].trim() } : null,
        line,
        status: line === null ? null : parseStatus(line),
      }
    })
}

/** A record's status as the index says it: its state first, then the records it names, by number. */
function indexStatus({ status }) {
  const numbers = (links) => listed(links.map(({ number }) => String(number)))
  const parts = [status.state === 'superseded' ? `Superseded by ${numbers(status.supersededBy)}` : 'Accepted']
  if (status.supersedes.length) parts.push(`supersedes ${numbers(status.supersedes)}`)
  if (status.amends.length) parts.push(`amends ${numbers(status.amends)}`)
  if (status.amendedBy.length) parts.push(`amended by ${numbers(status.amendedBy)}`)
  return parts.join('; ')
}

const indexRow = (record) => `| [${record.number}](${record.file}) | ${record.heading.title} | ${indexStatus(record)} |`
const topicRow = (record) => `- [${record.number}](${record.file}) ${record.heading.title}`

/** The index's table of the records by number, between its marks. */
const NUMBERS = /(<!-- decisions: by number -->\n)([\s\S]*?)(\n<!-- \/decisions -->)/
/** The index's records by topic: a heading for each topic, and a line for each record. */
const TOPICS = /(<!-- decisions: by topic -->\n)([\s\S]*?)(\n<!-- \/decisions -->)/

function numbersTable(list) {
  return ['| No. | Decision | Status |', '| --- | --- | --- |', ...list.map(indexRow)].join('\n')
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

export function findings(root) {
  const found = []
  const list = records(root)
  const byNumber = new Map()
  for (const record of list) {
    const where = `${FOLDER}/${record.file}`
    if (!record.named) found.push(`${where}: a record's file is its number in four digits and words in lower case, with dashes`)
    if (byNumber.has(record.number)) found.push(`${where}: the number ${record.number} is taken twice`)
    byNumber.set(record.number, record)
    if (record.heading === null) found.push(`${where}: its first line is not "# <number>. <title>"`)
    else if (record.heading.number !== record.number) found.push(`${where}: its heading says ${record.heading.number}`)
    if (record.status === null) found.push(`${where}: it has no line "- Status: "`)
    else for (const problem of record.status.problems) found.push(`${where}: its status: ${problem}`)
  }
  const last = Math.max(0, ...list.map((record) => record.number))
  for (let number = 1; number <= last; number += 1) {
    if (!byNumber.has(number)) found.push(`${FOLDER}: no record has the number ${number}`)
  }
  // Each link names a record and its file; each relation has its counterpart; no state contradicts another.
  const counterpart = { supersededBy: 'supersedes', supersedes: 'supersededBy', amends: 'amendedBy', amendedBy: 'amends' }
  const words = { supersededBy: 'is superseded by', supersedes: 'supersedes', amends: 'amends', amendedBy: 'is amended by' }
  for (const record of list.filter(({ status }) => status !== null)) {
    const where = `${FOLDER}/${record.file}`
    for (const relation of Object.keys(counterpart)) {
      for (const { number, file } of record.status[relation]) {
        const other = byNumber.get(number)
        if (other === undefined) {
          found.push(`${where}: it says it ${words[relation]} ADR ${number}, which does not exist`)
          continue
        }
        if (file !== other.file) found.push(`${where}: its link to ADR ${number} goes to ${file}, not ${other.file}`)
        if (number === record.number) found.push(`${where}: it names itself`)
        if (other.status !== null && !other.status[counterpart[relation]].some((link) => link.number === record.number)) {
          found.push(`${where}: it ${words[relation]} ADR ${number}, and ADR ${number} does not say that it ${words[counterpart[relation]]} ADR ${record.number}`)
        }
      }
    }
    for (const relation of ['amends', 'supersedes']) {
      for (const { number } of record.status[relation]) {
        if (record.status.amendedBy.some((link) => link.number === number) || record.status.supersededBy.some((link) => link.number === number)) {
          found.push(`${where}: it ${words[relation]} ADR ${number}, which changes it too`)
        }
      }
    }
  }
  // The index.
  const index = read(root, INDEX)
  const complete = list.every(({ heading, status }) => heading !== null && status !== null)
  const numbers = NUMBERS.exec(index)
  if (numbers === null) found.push(`${INDEX}: it has no marks of the records by number`)
  else if (complete && numbers[2] !== numbersTable(list)) {
    const rows = numbers[2].split('\n').slice(2)
    const missing = list.filter((record) => !rows.includes(indexRow(record))).map(({ number }) => number)
    found.push(`${INDEX}: the records by number are not what the records say (${missing.length ? `ADR ${missing.slice(0, 10).join(', ')}` : 'their order'}; make reference writes them)`)
  }
  const topics = topicsWritten(index)
  if (topics === null) found.push(`${INDEX}: it has no marks of the records by topic`)
  else {
    const counted = new Map()
    for (const { heading, numbers: those } of topics) {
      if (those.length === 0) found.push(`${INDEX}: the topic "${heading.slice(4)}" has no record`)
      for (const number of those) counted.set(number, (counted.get(number) ?? 0) + 1)
    }
    for (const record of list) {
      const times = counted.get(record.number) ?? 0
      if (times !== 1) found.push(`${INDEX}: ADR ${record.number} is under ${times} topics, not one`)
    }
    for (const number of counted.keys()) if (!byNumber.has(number)) found.push(`${INDEX}: ADR ${number}, under a topic, does not exist`)
    if (complete && TOPICS.exec(index)[2] !== topicsBody(topics, byNumber)) found.push(`${INDEX}: a record by topic does not carry its title and its link (make reference writes them)`)
  }
  // The decisions to read first.
  let first = ''
  try {
    first = read(root, FIRST)
  } catch {
    found.push(`${FIRST}: it does not exist`)
  }
  if (first !== '') {
    const items = first.split('\n').filter((line) => /^\d+\. /.test(line))
    const named = items.map((line) => /^\d+\. \[[^\]]+\]\(([^)]+)\)/.exec(line)?.[1])
    if (items.length !== FIRST_COUNT) found.push(`${FIRST}: it names ${items.length} records, not ${FIRST_COUNT}`)
    items.forEach((line, at) => {
      const file = named[at]
      const record = list.find((one) => one.file === file)
      if (record === undefined) found.push(`${FIRST}: "${line.slice(0, 60)}" does not link a record`)
      else if (named.indexOf(file) !== at) found.push(`${FIRST}: ADR ${record.number} is named twice`)
      else if (record.heading !== null && !line.includes(`[${record.number}. ${record.heading.title}](`)) {
        found.push(`${FIRST}: ADR ${record.number} is not named by its heading, "${record.number}. ${record.heading.title}"`)
      }
      if (!/\)[^)]*: \S.{20,}/.test(line)) found.push(`${FIRST}: "${line.slice(0, 60)}" says nothing of what was at stake`)
    })
  }
  return found
}

/** The index with its tables written from the records; the topics keep the records written under them. */
export function written(root) {
  const list = records(root)
  const byNumber = new Map(list.map((record) => [record.number, record]))
  const index = read(root, INDEX)
  if (list.some(({ heading, status }) => heading === null || status === null)) return index
  const topics = topicsWritten(index)
  return index
    .replace(NUMBERS, (whole, open, body, close) => `${open}${numbersTable(list)}${close}`)
    .replace(TOPICS, (whole, open, body, close) => `${open}${topicsBody(topics ?? [], byNumber)}${close}`)
}

if (import.meta.main) {
  if (process.argv.includes('--check')) {
    report('the decision records are numbered, linked both ways and in their indexes', findings('.'))
  } else {
    const now = written('.')
    if (now !== read('.', INDEX)) {
      writeFileSync(INDEX, now)
      console.log(`${INDEX}: the records' indexes are written`)
    }
    report('the decision records are numbered, linked both ways and in their indexes', findings('.'))
  }
}
