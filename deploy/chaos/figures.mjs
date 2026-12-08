// What an experiment of the chaos found (docs/operations/chaos.md, ADR 266): it reads what the experiment left in its
// folder, writes figures.json beside it, and says the main figures. It ends with 3 when one of the checks it makes here
// broke, with 1 when something it reads is missing. Plain Node, no packages: node figures.mjs <folder of the experiment>
import { createReadStream, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { createInterface } from 'node:readline'
import { createGunzip } from 'node:zlib'
import { clockOf } from '../load/clock.mjs'

const folder = process.argv[2]
if (folder === undefined) {
  console.error('usage: node figures.mjs <folder of the experiment>')
  process.exit(1)
}
const run = JSON.parse(readFileSync(`${folder}/run.json`, 'utf8'))
const machine = JSON.parse(readFileSync(`${folder}/machine.json`, 'utf8'))
// Every instant is the machine's clock's without its jumps, but for the notes'.
const clock = clockOf(`${folder}/nodes.csv`)
for (const name of ['began', 'fault', 'oneBroker', 'released', 'ended', 'caughtUp']) {
  if (typeof run[name] === 'number') run[name] = clock.steady(run[name])
}
const seconds = (milliseconds) => Number((milliseconds / 1000).toFixed(1))

async function* rows(name) {
  const file = createReadStream(`${folder}/${name}`)
  const lines = createInterface({ input: name.endsWith('.gz') ? file.pipe(createGunzip()) : file, crlfDelay: Infinity })
  for await (const line of lines) if (line !== '') yield line.split(',')
}

// 1. What the load's clients saw: each attempt of each operation, in the order it ended, and what became of each operation
// after its attempts. The ones sent to the API have a key each; a payment through the rail has none.
let header
const attempts = []
const operations = { answered: 0, refused: 0, unanswered: 0 }
let answeredByKey = 0
for await (const row of rows('raw.csv.gz')) {
  if (header === undefined) {
    header = Object.fromEntries(row.map((name, index) => [name, index]))
    continue
  }
  const metric = row[header.metric_name]
  if (metric === 'http_req_duration') {
    const kind = /(?:^|&)kind=([a-z]+)/.exec(row[header.extra_tags] ?? '')?.[1]
    if (kind === undefined) continue
    attempts.push({ at: clock.steady(Number(row[header.timestamp])), kind, status: Number(row[header.status] || 0) })
  } else if (metric.startsWith('operations_')) {
    const count = Number(row[header.metric_value])
    const operation = /(?:^|&)operation=([a-z]+)/.exec(row[header.extra_tags] ?? '')?.[1]
    operations[metric.slice('operations_'.length)] += count
    if (metric === 'operations_answered' && operation !== 'payment') answeredByKey += count
  }
}
attempts.sort((one, other) => one.at - other.at)
const good = (attempt) => attempt.status >= 200 && attempt.status < 300
const lost = (attempt) => attempt.status === 0 || attempt.status >= 500
const since = run.fault ?? run.began
// The operations that move money, the payments through the rail among them, from just before the fault: how many attempts
// failed, until when, and the longest time between one that was answered and the next, or the load's end.
const money = attempts.filter(({ kind }) => kind === 'money' || kind === 'rail')
const failed = money.filter((attempt) => lost(attempt) && attempt.at >= since - 1000)
const answeredAt = money.filter((attempt) => good(attempt) && attempt.at >= since - 1000).map(({ at }) => at)
if (money.length > 0) answeredAt.push(money.at(-1).at)
let gap = { seconds: 0 }
for (let index = 1; index < answeredAt.length; index++) {
  const length = answeredAt[index] - answeredAt[index - 1]
  if (length > gap.seconds * 1000) gap = { seconds: seconds(length), from: seconds(answeredAt[index - 1] - since) }
}
const statuses = {}
for (const { status } of failed) statuses[status === 0 ? 'no answer' : status] = (statuses[status === 0 ? 'no answer' : status] ?? 0) + 1
// For each second of the load, from its start: the operations that move money that were answered well, the attempts that
// failed, and, below, the longest wait of the events of that second to be applied.
const points = Array.from({ length: Math.ceil((run.ended - run.began) / 1000) }, () => ({ answered: 0, failed: 0, wait: 0 }))
const pointOf = (at) => points[Math.floor((at - run.began) / 1000)]
for (const attempt of money) {
  const point = pointOf(attempt.at)
  if (point === undefined) continue
  if (good(attempt)) point.answered++
  else if (lost(attempt)) point.failed++
}
const clients = {
  requests: attempts.length,
  operations,
  failedAttempts: failed.length,
  // Those of them that were payments, sent to the simulated rail: it answers them, not the product.
  failedAtTheRail: failed.filter(({ kind }) => kind === 'rail').length,
  byStatus: statuses,
  // From the fault to the end of the last attempt that failed: after that, every one was answered.
  untilTheLastFailure: failed.length === 0 ? null : seconds(failed.at(-1).at - since),
  gap,
}

// 2. How long the events took: each from when its fact was recorded to when it was in Kafka, and to when each consumer
// that takes it had applied it.
let published = 0
let worstPublished = 0
let worstApplied = 0
let lastLate = null
let confirmedAlone = 0
const waited = {}
const late = new Set()
const seen = new Set()
// An event has a line for each consumer that applied it.
for await (const [id, , occurred, sent, consumer, processed] of rows('events.csv')) {
  const at = clock.steady(Number(occurred))
  if (sent !== '' && !seen.has(id)) {
    const confirmed = clock.steady(Number(sent))
    published++
    worstPublished = Math.max(worstPublished, confirmed - at)
    // With one broker left, a write that asks for two copies cannot be confirmed (the experiment brokers). Of an event that
    // happened before, Kafka's confirmation may be older than the moment the relay noted it.
    if (run.oneBroker !== undefined && at >= run.oneBroker + 1000 && confirmed <= run.released) confirmedAlone++
  }
  seen.add(id)
  if (consumer !== '') {
    const applied = clock.steady(Number(processed))
    const delay = applied - at
    const point = pointOf(at)
    if (point !== undefined) point.wait = Math.max(point.wait, delay)
    // What was applied before the fault did not wait because of it.
    if (applied < since) continue
    worstApplied = Math.max(worstApplied, delay)
    waited[consumer] = Math.max(waited[consumer] ?? 0, delay)
    if (delay > 2000) {
      late.add(id)
      lastLate = Math.max(lastLate ?? 0, applied)
    }
  }
}
const events = {
  published,
  worstPublishedSeconds: seconds(worstPublished),
  worstAppliedSeconds: seconds(worstApplied),
  worstByConsumer: Object.fromEntries(Object.entries(waited).map(([name, value]) => [name, seconds(value)])),
  // Events that a consumer applied more than two seconds after they happened, and when the last of them was.
  late: late.size,
  caughtUpAfter: lastLate === null ? null : seconds(lastLate - since),
}

// 3. The deliveries repeated: the records Kafka holds of this run's events beyond one for each, and the events the consumers
// found already in their inbox. The consumers' count is their own, as Prometheus last heard it before each of their
// processes ended: a process killed may have counted more.
function grew(file) {
  if (!existsSync(`${folder}/${file}`)) return {}
  const found = {}
  for (const { metric, values } of JSON.parse(readFileSync(`${folder}/${file}`, 'utf8')).data?.result ?? []) {
    let sum = 0
    const [[firstAt, first]] = values
    if (firstAt * 1000 > run.began + 20_000) sum += Number(first)
    for (let index = 1; index < values.length; index++) {
      const step = Number(values[index][1]) - Number(values[index - 1][1])
      sum += step >= 0 ? step : Number(values[index][1])
    }
    found[metric.consumer] = Math.round((found[metric.consumer] ?? 0) + sum)
  }
  return found
}
const kafka = JSON.parse(readFileSync(`${folder}/kafka.json`, 'utf8'))
let extraRecords = 0
for await (const [id, copies] of rows('repeated.csv')) if (seen.has(id)) extraRecords += Number(copies) - 1
const repeated = {
  recordsInKafka: kafka.records,
  eventsInKafka: kafka.distinct,
  extraRecords,
  publishedButNotInKafka: kafka.lost,
  foundAppliedAlready: grew('duplicates.json'),
}

// 4. What each node of the cluster used while the load ran.
const nodes = {}
if (existsSync(`${folder}/nodes.csv`)) {
  for await (const [at, name, cpu, , , memory, own] of rows('nodes.csv')) {
    if (at === 'at') continue
    const instant = clock.steady(Number(at))
    if (instant < run.began || instant > run.ended) continue
    const seen = (nodes[name] ??= { first: [instant, Number(cpu)], last: [instant, Number(cpu)], memory: 0, own: 0 })
    seen.last = [instant, Number(cpu)]
    seen.memory = Math.max(seen.memory, Number(memory))
    seen.own = Math.max(seen.own, Number(own))
  }
}
const limits = Object.fromEntries(machine.containers.map(({ name, memoryMiB }) => [name, memoryMiB]))
const used = Object.entries(nodes).map(([name, { first, last, memory, own }]) => ({
  name: name.replace(/^payments-ledger-/, ''),
  processors: last[0] === first[0] ? null : Number(((last[1] - first[1]) / ((last[0] - first[0]) * 1000)).toFixed(2)),
  memoryMiB: { max: Math.round(memory / 1048576), own: Math.round(own / 1048576), limit: limits[name] ?? null },
}))

// 5. What broke: what the experiment's own checks of the product found (deploy/load/checks.sql, make invariants), and the
// checks this script makes itself: that the load ran, that every client had its answer, and that what it was answered is so.
const broken = []
if (!money.some((attempt) => good(attempt) && attempt.at < since)) broken.push('no operation was answered before the fault')
if (!money.some((attempt) => good(attempt) && attempt.at > (run.released ?? since))) broken.push('no operation was answered after the fault')
if (operations.unanswered > 0) broken.push(`${operations.unanswered} operations were never answered`)
if (operations.refused > 0) broken.push(`${operations.refused} operations were refused`)
if (answeredByKey > run.kept) broken.push(`${answeredByKey - run.kept} operations that were answered are not in the ledger`)
if (kafka.lost > 0) broken.push(`${kafka.lost} events Kafka had confirmed are not in it`)
if (confirmedAlone > 0) broken.push(`${confirmedAlone} events were confirmed with only one broker up`)

const figures = {
  ...run,
  commit: machine.commit,
  clock: clock.says,
  clients,
  events,
  repeated,
  nodes: used,
  broken: [...(run.checks === '' ? [] : [run.checks]), ...broken],
  series: {
    columns: ['second', 'answered', 'failed', 'longestWait'],
    money: points.map(({ answered, failed: lostOnes, wait }, second) => [second, answered, lostOnes, seconds(wait)]),
  },
}
writeFileSync(`${folder}/figures.json`, `${JSON.stringify(figures, null, 1)}\n`)

const { answered, refused, unanswered } = operations
console.log(
  `  the load: ${attempts.length} requests; ${answered} operations answered, ${refused} refused, ${unanswered} never answered; of the ${answeredByKey} the API answered, the ledger has ${Math.min(answeredByKey, run.kept)}`,
)
console.log(
  failed.length === 0
    ? '  no operation that moves money failed'
    : `  ${failed.length} attempts of operations that move money failed (${Object.entries(statuses).map(([status, count]) => `${count} ${status}`).join(', ')}), the last ${clients.untilTheLastFailure} s after the fault`,
)
console.log(`  the longest time without one answered: ${gap.seconds} s${gap.seconds > 0 ? `, from ${gap.from} s after the fault` : ''}`)
console.log(
  `  the events: the one that waited most, ${events.worstAppliedSeconds} s to be applied; ${
    lastLate === null ? 'none over 2 s' : `${late.size} over 2 s, the last of them applied ${events.caughtUpAfter} s after the fault`
  }`,
)
console.log(
  `  deliveries repeated: Kafka holds ${kafka.distinct} events (${kafka.lost} confirmed and not there), and ${extraRecords} records of this run's again; the consumers found ${Object.values(repeated.foundAppliedAlready).reduce((all, value) => all + value, 0)} applied already`,
)
if (used.length > 0) {
  console.log(
    `  the nodes: ${used.map(({ name, processors, memoryMiB }) => `${name} ${processors} processors and ${memoryMiB.own} MiB of its own (${memoryMiB.max} with files) of ${memoryMiB.limit ?? '-'}`).join('; ')}`,
  )
}
for (const what of broken) console.log(`  BROKEN ${what}`)
process.exit(broken.length === 0 ? 0 : 3)
