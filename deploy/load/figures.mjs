// What a run of the load measured (make load, ADR 258): it reads the raw data the run left in its folder, and the signals
// the stack's Prometheus still holds of it, writes figures.json beside them, and says the main ones. It ends with 3 when
// the run broke one of the product's objectives, or could not offer the load it was asked for; with 1 when something it
// reads is missing. Plain Node, no packages: node figures.mjs <folder of the run>
import { createHash } from 'node:crypto'
import { createReadStream, existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { createInterface } from 'node:readline'
import { createGunzip } from 'node:zlib'

const folder = process.argv[2]
if (folder === undefined) {
  console.error('usage: node figures.mjs <folder of the run>')
  process.exit(1)
}
const PROMETHEUS = process.env.PROMETHEUS ?? 'http://observability:9090'
const run = JSON.parse(readFileSync(`${folder}/run.json`, 'utf8'))
const machine = JSON.parse(readFileSync(`${folder}/machine.json`, 'utf8'))
const k6 = JSON.parse(readFileSync(`${folder}/k6.json`, 'utf8'))

const round = (value, digits = 2) => (Number.isFinite(value) ? Number(value.toFixed(digits)) : null)

/** The lines of a file, compressed or not, each split at its commas. */
async function* rows(name) {
  const file = createReadStream(`${folder}/${name}`)
  const lines = createInterface({ input: name.endsWith('.gz') ? file.pipe(createGunzip()) : file, crlfDelay: Infinity })
  for await (const line of lines) if (line !== '') yield line.split(',')
}

/** The value below which that share of the sorted values falls, as k6 computes it: between the two nearest. */
function percentile(sorted, share) {
  if (sorted.length === 0) return null
  const place = (sorted.length - 1) * share
  const below = Math.floor(place)
  const above = Math.min(below + 1, sorted.length - 1)
  return sorted[below] + (sorted[above] - sorted[below]) * (place - below)
}

function latency(values, seconds) {
  const sorted = Float64Array.from(values).sort()
  return {
    count: sorted.length,
    perSecond: round(sorted.length / seconds, 1),
    p50: round(percentile(sorted, 0.5), 1),
    p95: round(percentile(sorted, 0.95), 1),
    p99: round(percentile(sorted, 0.99), 1),
    max: round(sorted.at(-1) ?? NaN, 1),
  }
}

// 1. What the clients saw: each request, as k6 noted it.
let header
const requests = []
const outcomes = {}
const dropped = {}
for await (const row of rows('raw.csv.gz')) {
  if (header === undefined) {
    header = Object.fromEntries(row.map((name, index) => [name, index]))
    continue
  }
  const metric = row[header.metric_name]
  if (metric === 'http_req_duration') {
    const kind = /(?:^|&)kind=([a-z]+)/.exec(row[header.extra_tags] ?? '')?.[1]
    if (kind === undefined) continue // the run's preparation
    const at = Number(row[header.timestamp])
    const took = Number(row[header.metric_value])
    requests.push({ at, took, kind, name: row[header.name], scenario: row[header.scenario], status: Number(row[header.status] || 0) })
  } else if (metric === 'dropped_iterations') {
    dropped[row[header.scenario]] = (dropped[row[header.scenario]] ?? 0) + Number(row[header.metric_value])
  } else if (metric.startsWith('operations_')) {
    const operation = /(?:^|&)operation=([a-z]+)/.exec(row[header.extra_tags] ?? '')?.[1] ?? 'other'
    const outcome = metric.slice('operations_'.length)
    outcomes[operation] ??= { answered: 0, refused: 0, unanswered: 0 }
    outcomes[operation][outcome] += Number(row[header.metric_value])
  }
}
if (requests.length === 0) throw new Error(`${folder}/raw.csv.gz has no request of the load`)
let from = Infinity
let to = 0
for (const request of requests) {
  from = Math.min(from, request.at - request.took)
  to = Math.max(to, request.at)
}
const seconds = (to - from) / 1000
const good = (request) => request.status >= 200 && request.status < 300
const groups = (key, chosen = requests) => {
  const found = {}
  for (const request of chosen) (found[request[key]] ??= []).push(request)
  return found
}
// The objectives judge the operations that move money (kind money), not the contended wallet of the accounts' scenario.
const money = requests.filter((request) => request.kind === 'money')
const moving = requests.filter((request) => request.kind === 'money' || request.kind === 'contended')
const judged = money.filter((request) => request.status < 400 || request.status >= 500)
const served = judged.filter((request) => request.status !== 0 && request.status < 500)
const moved = money.filter(good)
const prompt = moved.filter((request) => request.took <= run.moneySeconds * 1000)

/** For each second of the load: the requests answered well, the ones that were not, and the slowest of each hundred. */
function series() {
  const points = Array.from({ length: Math.ceil(seconds) }, () => ({ good: [], failed: 0 }))
  for (const request of moving) {
    const point = points[Math.min(points.length - 1, Math.floor((request.at - from) / 1000))]
    if (good(request)) point.good.push(request.took)
    else point.failed++
  }
  return points.map(({ good: answered, failed }, second) => {
    const sorted = Float64Array.from(answered).sort()
    return [second, answered.length, failed, round(percentile(sorted, 0.5), 1), round(percentile(sorted, 0.99), 1)]
  })
}

// 2. What each container used, second by second.
const containers = {}
for await (const row of rows('containers.csv')) {
  if (row[0] === 'at') continue
  const [at, name, cpu, throttled, waiting, memory, anonymous, , processes, read, written] = row.map((field, index) =>
    index === 1 ? field : Number(field),
  )
  const seen = (containers[name] ??= { samples: [], memory: 0, anonymous: 0, processes: 0 })
  seen.samples.push({ at, cpu, throttled, waiting, read, written })
  // The load's own time, and what follows until its events are applied.
  seen.memory = Math.max(seen.memory, memory)
  seen.anonymous = Math.max(seen.anonymous, anonymous)
  seen.processes = Math.max(seen.processes, processes)
}
const limits = Object.fromEntries(machine.containers.map((container) => [container.name, container.memoryMiB]))
const usage = Object.entries(containers).map(([name, seen]) => {
  const during = seen.samples.filter((sample) => sample.at >= from && sample.at <= to)
  const rates = during.slice(1).map((sample, index) => {
    const before = during[index]
    return Math.max(0, sample.cpu - before.cpu) / ((sample.at - before.at) * 1000)
  })
  const [first, last] = [during[0], during.at(-1)]
  const span = first === undefined || last.at === first.at ? NaN : (last.at - first.at) * 1000
  return {
    name: name.replace(/^payments-ledger-/, '').replace(/-1$/, ''),
    processors: { mean: round((last?.cpu - first?.cpu) / span), max: round(Math.max(...rates, 0)) },
    waitingForProcessor: round((last?.waiting - first?.waiting) / span, 4),
    memoryMiB: { max: round(seen.memory / 1048576, 0), own: round(seen.anonymous / 1048576, 0), limit: limits[name] ?? null },
    processes: seen.processes,
    disk: { readMiB: round((last?.read - first?.read) / 1048576, 1), writtenMiB: round((last?.written - first?.written) / 1048576, 1) },
  }
})

// 3. What the database did, second by second.
const sampled = new Map()
const counters = {}
for await (const [at, kind, name, value] of rows('database.csv')) {
  const instant = Number(at)
  if (!(instant >= from && instant <= run.caughtUp)) continue
  if (!sampled.has(instant)) sampled.set(instant, { session: {}, wait: {}, backlog: {} })
  if (kind === 'counter') {
    if (instant <= to) (counters[name] ??= []).push([instant, Number(value)])
  } else if (kind in sampled.get(instant)) {
    sampled.get(instant)[kind][name] = Number(value)
  }
}
const during = [...sampled].filter(([at]) => at <= to).map(([, sample]) => sample)
const sum = (object) => Object.values(object).reduce((total, value) => total + value, 0)
const grew = (name) => (counters[name] === undefined ? NaN : counters[name].at(-1)[1] - counters[name][0][1])
const counted = counters.commits === undefined ? NaN : (counters.commits.at(-1)[0] - counters.commits[0][0]) / 1000
const waits = {}
for (const sample of during) for (const [name, value] of Object.entries(sample.wait)) waits[name] = (waits[name] ?? 0) + value
const waiting = sum(waits)
const byRole = {}
for (const sample of during) {
  const now = {}
  for (const [name, value] of Object.entries(sample.session)) {
    const [role, ...state] = name.split(' ')
    now[role] ??= { all: 0, busy: 0 }
    now[role].all += value
    if (!state.join(' ').startsWith('idle') || state.join(' ').startsWith('idle in')) now[role].busy += value
  }
  for (const [role, { all, busy }] of Object.entries(now)) {
    byRole[role] ??= { all: [], busy: [] }
    byRole[role].all.push(all)
    byRole[role].busy.push(busy)
  }
}
const mean = (values) => values.reduce((total, value) => total + value, 0) / values.length
const backlog = {}
for (const [, sample] of sampled) {
  for (const [name, value] of Object.entries(sample.backlog)) backlog[name] = Math.max(backlog[name] ?? 0, value)
}
// The sessions that wait, at an instant, for the WAL to reach the disk: the one that takes it there, and those whose turn
// comes after.
const waitingForTheWal = ({ wait }) =>
  Object.entries(wait).reduce((all, [name, value]) => (/:(WALWrite|WalSync)$/.test(name) ? all + value : all), 0)
const database = {
  connections: Object.fromEntries(
    Object.entries(byRole).map(([role, { all, busy }]) => [
      role,
      { max: Math.max(...all), busyMean: round(mean(busy), 1), busyMax: Math.max(...busy) },
    ]),
  ),
  commitsPerSecond: round(grew('commits') / counted, 0),
  rollbacks: grew('rollbacks'),
  deadlocks: grew('deadlocks'),
  walMiBPerSecond: round(grew('walBytes') / 1048576 / counted, 2),
  walSyncsPerSecond: round(grew('walSyncs') / counted, 0),
  walSyncMs: round(grew('walSyncMs') / grew('walSyncs'), 2),
  waitingForTheWalMax: Math.max(0, ...during.map(waitingForTheWal)),
  pagesFromMemory: round(grew('blocksHit') / (grew('blocksHit') + grew('blocksRead')), 4),
  // What the active sessions were seen at, as a share of all the times one was seen.
  activity: Object.entries(waits)
    .sort(([, one], [, other]) => other - one)
    .slice(0, 12)
    .map(([name, seen]) => ({ name, share: round(seen / waiting, 3), sessions: round(seen / during.length, 2) })),
}

// 4. The garbage collector's pauses, from each JVM's own log.
const collector = {}
const logs = `${folder}/../../jvm`
for (const service of existsSync(logs) ? readdirSync(logs) : []) {
  const log = `${logs}/${service}/gc.log`
  if (!existsSync(log)) continue
  const pauses = []
  let full = 0
  for (const line of readFileSync(log, 'utf8').split('\n')) {
    const found = /^\[([^\]]+)\].*Pause (Young|Full).* ([0-9.]+)ms$/.exec(line)
    if (found === null) continue
    const at = Date.parse(found[1].replace(/([+-]\d\d)(\d\d)$/, '$1:$2'))
    if (at < from || at > run.caughtUp) continue
    pauses.push(Number(found[3]))
    if (found[2] === 'Full') full++
  }
  const sorted = Float64Array.from(pauses).sort()
  collector[service] = {
    pauses: pauses.length,
    full,
    p99Ms: round(percentile(sorted, 0.99), 1),
    maxMs: round(sorted.at(-1) ?? NaN, 1),
    shareOfTime: round(pauses.reduce((total, pause) => total + pause, 0) / (run.caughtUp - from), 5),
  }
}

// 5. What the product's own signals say, from just before the load to when its events were applied. The last of them
// leave the services fifteen seconds later at most.
async function ask(query, time) {
  const answer = await fetch(`${PROMETHEUS}/api/v1/query?${new URLSearchParams({ query, time: String(time) })}`)
  if (!answer.ok) throw new Error(`Prometheus answered ${answer.status} to ${query}: ${await answer.text()}`)
  return (await answer.json()).data.result
}
const key = (labels) => JSON.stringify(Object.entries(labels).sort())
/** How much each series of a counter grew over the run; a series that did not exist before it grew from nothing. */
async function growth(query) {
  const before = new Map((await ask(query, start)).map(({ metric, value }) => [key(metric), Number(value[1])]))
  return (await ask(query, finish)).map(({ metric, value }) => ({ metric, value: Number(value[1]) - (before.get(key(metric)) ?? 0) }))
}
const total = (series) => series.reduce((all, { value }) => all + value, 0)
const start = from / 1000 - 1
const finish = run.caughtUp / 1000 + 20
const within = `${Math.ceil(finish - start)}s`

const objectives = [
  { name: 'money-availability', measured: served.length / judged.length },
  { name: 'money-latency', measured: prompt.length / moved.length },
]
// Each container's name by its JVM's instance, which is the start of its container's identifier.
const instances = Object.fromEntries(
  readFileSync(`${folder}/groups.txt`, 'utf8')
    .trim()
    .split('\n')
    .map((line) => [/([0-9a-f]{12})[0-9a-f]{52}/.exec(line)?.[1], line.split(' ')[0].replace(/^payments-ledger-/, '').replace(/-1$/, '')]),
)
let signals = null
if (run.telemetry === 'on') {
  const left = finish * 1000 - Date.now()
  if (left > 0) await new Promise((resolve) => setTimeout(resolve, left))
  const delays = await growth('ledger_events_delivery_delay_seconds_bucket')
  const bounds = {}
  for (const { metric, value } of delays) bounds[metric.le] = (bounds[metric.le] ?? 0) + value
  const applied = bounds['+Inf'] ?? 0
  const consumed = {}
  for (const { metric, value } of await growth('ledger_events_consumed_total')) {
    consumed[metric.consumer] ??= {}
    consumed[metric.consumer][metric.outcome] = (consumed[metric.consumer][metric.outcome] ?? 0) + Math.round(value)
  }
  const share = async (query) => Number((await ask(`avg_over_time((${query})[${within}:5s])`, finish))[0]?.value[1])
  const worst = async (query) =>
    Object.fromEntries(
      (await ask(query, finish)).map(({ metric, value }) => [metric.service_instance_id ?? metric.consumer ?? metric.part ?? 'all', round(Number(value[1]), 4)]),
    )
  const backlogBad = await share('max(ledger_health_state{part=~"outbox|consumer"}) >= bool 1')
  const workBad = await share(
    'clamp_max((max(ledger_health_state{part="job"}) >= bool 2) + ((sum(ledger_invariants_failing) > bool 0) or vector(0)), 1)',
  )
  objectives.push(
    { name: 'event-delivery', measured: (bounds[String(run.deliverySeconds)] ?? bounds[`${run.deliverySeconds}.0`]) / applied },
    { name: 'event-backlog', measured: 1 - backlogBad },
    { name: 'background-work', measured: 1 - workBad },
  )
  signals = {
    events: {
      applied: Math.round(applied),
      within: Object.fromEntries(Object.entries(bounds).map(([le, value]) => [le, Math.round(value)])),
      consumed,
      published: Math.round(total(await growth('ledger_events_outbox_published_total'))),
      republished: Math.round(total(await growth('ledger_events_outbox_republished_total'))),
    },
    pool: {
      pendingMax: await worst(`max by (service_instance_id) (max_over_time(hikaricp_connections_pending{service_name="ledger-api"}[${within}]))`),
      acquireMaxSeconds: await worst(
        `max by (service_instance_id) (max_over_time(hikaricp_connections_acquire_max_seconds{service_name="ledger-api"}[${within}]))`,
      ),
      timeouts: Math.round(total(await growth('hikaricp_connections_timeout_total'))),
    },
    // What each JVM held at most: its heap, and what it keeps beside it (classes, compiled code), by its container.
    jvm: (
      await ask(
        `max by (service_instance_id, jvm_memory_type) (max_over_time(sum by (service_instance_id, jvm_memory_type) (jvm_memory_committed_bytes)[${within}:15s]))`,
        finish,
      )
    ).reduce((all, { metric, value }) => {
      const held = (all[instances[metric.service_instance_id] ?? metric.service_instance_id] ??= {})
      held[metric.jvm_memory_type === 'heap' ? 'heapMiB' : 'besideMiB'] = round(Number(value[1]) / 1048576, 0)
      return all
    }, {}),
    healthWorst: await worst(`max by (part) (max_over_time(ledger_health_state[${within}]))`),
  }
}
for (const objective of objectives) {
  objective.target = run.objectives[objective.name]
  objective.held = objective.measured >= objective.target
  objective.measured = round(objective.measured, 5)
}

// 6. Whether the load that was asked for was offered: k6 leaves out an iteration when every virtual user it may have is
// busy. Where the objectives judge, a run that left out more than one in a thousand measured less than it says.
const asked = k6.metrics.iterations?.values.count ?? 0
const leftOut = Object.entries(dropped)
  .filter(([name]) => money.some((request) => request.scenario === name))
  .reduce((all, [, count]) => all + count, 0)
const broken = Object.entries(k6.metrics).flatMap(([name, { thresholds }]) =>
  Object.entries(thresholds ?? {}).filter(([, { ok }]) => !ok).map(([threshold]) => `${name} ${threshold}`),
)
if (leftOut > (asked + leftOut) / 1000) broken.push(`${leftOut} requests that k6 could not offer`)

const figures = {
  ...run,
  commit: machine.commit,
  window: { from: new Date(from).toISOString(), to: new Date(to).toISOString(), seconds: round(seconds, 1) },
  requests: {
    count: requests.length,
    perSecond: round(requests.length / seconds, 1),
    failed: requests.filter((request) => !good(request)).length,
    leftOut: Object.values(dropped).reduce((all, count) => all + count, 0),
  },
  money: latency(moved.map(({ took }) => took), seconds),
  operations: Object.fromEntries(
    Object.entries(groups('name')).map(([name, all]) => [name, { kind: all[0].kind, ...latency(all.filter(good).map(({ took }) => took), seconds), failed: all.filter((request) => !good(request)).length }]),
  ),
  scenarios: Object.fromEntries(
    Object.entries(groups('scenario', moving)).map(([name, all]) => {
      const span = (Math.max(...all.map(({ at }) => at)) - Math.min(...all.map(({ at, took }) => at - took))) / 1000
      return [name, { ...latency(all.filter(good).map(({ took }) => took), span), failed: all.filter((request) => !good(request)).length, leftOut: dropped[name] ?? 0 }]
    }),
  ),
  outcomes,
  objectives,
  thresholdsBroken: broken,
  caughtUpSeconds: round((run.caughtUp - to) / 1000, 1),
  backlogMax: backlog,
  containers: usage,
  collector,
  database,
  signals,
  checks: readFileSync(`${folder}/checks.txt`, 'utf8').trim().split('\n').map((line) => line.split('|')).map(([name, found]) => ({ name, found: Number(found) })),
  series: {
    columns: ['second', 'answered', 'failed', 'p50', 'p99'],
    money: series(),
    databaseColumns: ['second', 'waitingForTheWal', 'outbox'],
    database: [...sampled]
      .filter(([at]) => at <= to)
      .map(([at, sample]) => [Math.floor((at - from) / 1000), waitingForTheWal(sample), sample.backlog.outbox ?? 0]),
  },
  raw: Object.fromEntries(
    ['raw.csv.gz', 'containers.csv', 'database.csv'].map((name) => [name, createHash('sha256').update(readFileSync(`${folder}/${name}`)).digest('hex')]),
  ),
}
writeFileSync(`${folder}/figures.json`, `${JSON.stringify(figures, null, 1)}\n`)

const percent = (value) => (value === null ? 'not measured' : `${round(value * 100, 3)} %`)
console.log(`  ${figures.requests.count} requests in ${figures.window.seconds} s (${figures.requests.perSecond} a second), ${figures.requests.failed} failed, ${figures.requests.leftOut} not offered`)
for (const [name, operation] of Object.entries(figures.operations)) {
  console.log(`    ${name.padEnd(10)} ${String(operation.count).padStart(7)}  p50 ${operation.p50} ms, p95 ${operation.p95} ms, p99 ${operation.p99} ms, max ${operation.max} ms, ${operation.failed} failed`)
}
for (const { name, measured, target, held } of objectives) console.log(`  ${held ? 'kept  ' : 'BROKEN'} ${name.padEnd(19)} ${percent(measured)} (objective ${percent(target)})`)
if (broken.length > 0) console.log(`  k6's thresholds that broke: ${broken.join('; ')}`)
console.log(`  events applied ${figures.caughtUpSeconds} s after the load; the most that waited: ${Object.entries(backlog).map(([name, value]) => `${name} ${value}`).join(', ')}`)
console.log(`  database: ${database.commitsPerSecond} commits a second, ${database.walSyncsPerSecond} WAL syncs of ${database.walSyncMs} ms; ${database.activity.slice(0, 5).map(({ name, share }) => `${name} ${percent(share)}`).join(', ')}`)
for (const { name, processors, memoryMiB } of usage) {
  const jvm = signals?.jvm[name]
  console.log(`    ${name.padEnd(28)} ${String(processors.mean).padStart(5)} processors (${processors.max} at most), ${memoryMiB.own} MiB of its own (${memoryMiB.max} with the files it read) of ${memoryMiB.limit ?? '-'}${jvm ? `, its JVM ${jvm.heapMiB ?? '-'} MiB of heap and ${jvm.besideMiB ?? '-'} beside it` : ''}${collector[name] ? `, ${collector[name].pauses} pauses of ${collector[name].maxMs ?? 0} ms at most` : ''}`)
}
process.exit(objectives.every(({ held }) => held) && broken.length === 0 ? 0 : 3)
