// What the documents say of the measures (ADR 258): each of their figures, tables and charts is written here, from what is kept
// of the runs in docs/performance/data. Plain Node, no package, from the repository's root:
//   node deploy/load/document.mjs keep <set> <folder>...
//                                                       keeps in docs/performance/data/<set>, in the place of what was there,
//                                                       what runs left in these folders of target;
//   node deploy/load/document.mjs                       writes the documents' figures and tables, and draws the charts;
//   node deploy/load/document.mjs --check               writes nothing, and fails when a document or a chart is not what the
//                                                       data give, or when a document says a figure of its own.
// In a document, <!-- figure: load/sustained money.p99 -->14<!-- end --> is one figure, by its file and its path in it, and
// <!-- figures: steps --> ... <!-- end figures --> is a table. Any other number in these documents must be in one of their
// <!-- given: ... --> lists: what a run was told to do, or a setting, never what it measured. The coverage, between its own
// marks, is make coverage's to write.
import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { columns, lines, rows, timeline } from './charts.mjs'

const DATA = 'docs/performance/data'
const CHARTS = 'docs/performance/charts'
// The documents of the measures, and the front page: every number in them comes from the data, or is given.
const DOCUMENTS = ['docs/performance/README.md', 'docs/performance/jvm.md', 'docs/operations/chaos.md', 'docs/operations/restore.md', 'README.md']

// --- what is kept of the runs -------------------------------------------------------------------------------------------

const read = (file) => JSON.parse(readFileSync(file, 'utf8'))

const loaded = {}
/** What is kept of one run: load/sustained is docs/performance/data/load/sustained.json. */
function kept(name) {
  loaded[name] ??= read(`${DATA}/${name}.json`)
  return loaded[name]
}

/** The names of what is kept of a set, without the sheet of its machine. */
function namesOf(set) {
  if (!existsSync(`${DATA}/${set}`)) return []
  const files = readdirSync(`${DATA}/${set}`).filter((file) => file.endsWith('.json') && file !== 'machine.json')
  return files.map((file) => file.slice(0, -'.json'.length)).sort()
}

/** JSON, indented, with each list of numbers in one line. */
function written(value) {
  const numbers = /\[\s+((?:(?:[\d.e+-]+|null),?\s+)+)\]/g
  return `${JSON.stringify(value, null, 1).replace(numbers, (_, list) => `[${list.replace(/\s+/g, '')}]`)}\n`
}

/** Keeps what runs left: each folder is a run's, with a folder for each of its scenarios, or that of one scenario alone. */
function keep(set, folders) {
  const target = `${DATA}/${set}`
  rmSync(target, { recursive: true, force: true })
  mkdirSync(target, { recursive: true })
  const save = (name, value) => writeFileSync(`${target}/${name}.json`, written(value))
  if (set === 'benchmarks') {
    const measured = read(`${folders[0]}/results.json`)
    const machine = read(`${folders[0]}/machine.json`)
    save('machine', machine)
    save('results', {
      taken: machine.taken,
      commit: machine.commit,
      jvm: `${measured[0].vmName} ${measured[0].vmVersion}`,
      options: measured[0].jvmArgs,
      forks: measured[0].forks,
      warmUp: `${measured[0].warmupIterations} of ${measured[0].warmupTime}`,
      measurements: `${measured[0].measurementIterations} of ${measured[0].measurementTime}`,
      results: measured.map(({ benchmark, threads, primaryMetric, secondaryMetrics }) => ({
        name: benchmark.split('.').slice(-2).join('.'),
        threads,
        microseconds: Number(primaryMetric.score.toFixed(3)),
        error: Number(primaryMetric.scoreError.toFixed(3)),
        bytes: Math.round(secondaryMetrics['gc.alloc.rate.norm'].score),
      })),
    })
    return
  }
  const scenarios = folders
    .flatMap((folder) => [folder, ...readdirSync(folder).sort().map((name) => `${folder}/${name}`)])
    .filter((folder) => existsSync(`${folder}/figures.json`))
  for (const folder of scenarios) save(folder.split('/').pop(), read(`${folder}/figures.json`))
  // The machine as it was when the first of them began.
  const sheets = scenarios.map((folder) => `${folder}/machine.json`).filter((file) => existsSync(file))
  const [first] = sheets.map(read).sort((one, other) => one.taken.localeCompare(other.taken))
  if (first !== undefined) save('machine', first)
}

// --- how a figure is written --------------------------------------------------------------------------------------------

const number = (value) => value.toLocaleString('en-US', { maximumFractionDigits: 3 })
const percent = (share) => `${number(Number((share * 100).toFixed(1)))} %`
const ms = (value) => (value === null || value === undefined ? '' : `${number(value)} ms`)
const mib = (value) => `${number(value)} MiB`
const capital = (text) => text[0].toUpperCase() + text.slice(1)

// What a figure's marker may ask for after its path.
const FORMATS = {
  number: (value) => (typeof value === 'number' ? number(value) : String(value)),
  percent,
  // The day of an instant, where the machine is: Colombia's, five hours before UTC all year.
  day: (instant) => new Date(new Date(instant).getTime() - 5 * 3_600_000).toISOString().slice(0, 10),
  // The commit that was measured, when all that was measured is in it.
  commit: (commit) => (/^[0-9a-f]{40}$/.test(commit) ? `\`${commit.slice(0, 7)}\`` : undefined),
  // The largest of several, such as one for each instance.
  most: (values) => number(Math.max(...Object.values(values))),
  // The processors that several containers took together, on average.
  processors: (containers) => number(Number(containers.reduce((all, { processors }) => all + processors.mean, 0).toFixed(1))),
}

/** A value by its path: names after points, and [name] for the one of a list that has that name. */
function at(value, path) {
  for (const step of path.match(/[^.[\]]+|\[[^\]]+\]/g)) {
    value = step.startsWith('[') ? value?.find((one) => one.name === step.slice(1, -1)) : value?.[step]
  }
  return value
}

// --- what the tables and the charts read --------------------------------------------------------------------------------

const last = (list) => list[list.length - 1]
const sum = (counts) => Object.values(counts ?? {}).reduce((all, value) => all + value, 0)
const rateOf = ({ settings }) => Number(/LOAD_RATE=(\d+)/.exec(settings)[1])
const stepsOf = (set) =>
  namesOf(set)
    .filter((name) => name.startsWith('steps-'))
    .map((name) => kept(`${set}/${name}`))
    .sort((one, other) => rateOf(one) - rateOf(other))
const brokenOf = ({ objectives }) => objectives.filter(({ held }) => !held)
/** The highest step that kept every objective. */
const keptStep = () => last(stepsOf('load').filter((figures) => brokenOf(figures).length === 0))
const container = ({ containers }, name) => containers.find((one) => one.name === name)
/** What part of the time the database's log was on its way to the disk, in whole hundredths. */
const walShare = ({ database }) => Math.round((database.walSyncsPerSecond * database.walSyncMs) / 10)

function objectives(figures) {
  const broken = brokenOf(figures)
  if (broken.length === 0) return 'all five'
  return `all but ${broken.map(({ name, measured, target }) => `\`${name}\`: ${percent(measured)} of ${percent(target)}`).join(', ')}`
}

const SERVICES = {
  'stack-api': 'API, first instance',
  'stack-api-2': 'API, second instance',
  'stack-worker': 'Worker of the movements',
  'stack-worker-webhooks': 'Worker of the webhooks',
  'stack-worker-reconciliation': 'Worker of the reconciliation',
  'stack-simulator': 'Simulator',
  'stack-database': 'PostgreSQL',
  'stack-kafka': 'Kafka',
  'stack-observability': 'Observability',
}

const ACCOUNTS = {
  spread: ['spread wallets', "Between the hundred customers' wallets of an organization"],
  system: ['one hot system account', "Into and out of the organization's payout bank account, every one"],
  wallet: ['one hot wallet', "Into and out of one customer's wallet, every one"],
}

const BENCHMARKS = {
  'TokenBenchmark.digestOfAToken': "the digest of a request's token",
  'FingerprintBenchmark.fingerprintOfATransfer': "the fingerprint of a transfer's body",
  'IdentifierBenchmark.newIdentifier': 'a new identifier',
  'IdentifierBenchmark.newIdentifierByEightThreads': 'the same, by eight threads at once',
  'EventBenchmark.writeAnEvent': 'the event of a movement, written',
  'EventBenchmark.readAnEvent': 'the event of a movement, read',
  'ChargeBenchmark.chargesOfAPayment': "a payment's charges",
  'ChargeBenchmark.chargesThatDoNotFit': 'the same, when it does not cover them',
  'RailBenchmark.checkASignature': 'the signature of a message of the rail',
  'RailBenchmark.readATransfer': 'a message of the rail, read (pacs.008)',
  'SealBenchmark.digestOfAnEntry': 'the digest an entry is sealed with',
}
function benchmarks() {
  const { results } = kept('benchmarks/results')
  for (const { name } of results) if (!(name in BENCHMARKS)) throw new Error(`The benchmark ${name} has no name in the documents`)
  return Object.entries(BENCHMARKS).map(([name, says]) => ({ ...results.find((one) => one.name === name), says }))
}

const EXPERIMENTS = ['leader', 'brokers', 'relay', 'consumer', 'database', 'drain']
const BITES = { 'bite-replicas': 'a write needs one copy, not two', 'bite-acks': 'the relay asks for one confirmation, not all' }

const PARTS = {
  spring: "Spring's own",
  telemetry: "the telemetry's: the traces, the metrics, and the proxies that observe each query",
  product: "the product's own",
  tomcat: "Tomcat's, the web server",
  driver: "PostgreSQL's driver's",
  hibernate: "Hibernate's",
  json: 'what reads and writes JSON',
  kafka: "Kafka's producer's",
  security: "Spring Security's",
  rest: 'any other',
}

// --- the tables ---------------------------------------------------------------------------------------------------------

function table(head, body) {
  const line = (cells) => `| ${cells.join(' | ')} |`
  return [line(head), line(head.map(() => '---')), ...body.map(line)].join('\n')
}

const TABLES = {
  machine() {
    const { processor, memory, disk, system, docker, otherContainers } = kept('load/machine')
    return table(
      ['What', 'Which'],
      [
        ['Processor', `${processor.model}, ${processor.logical} logical processors`],
        ['Memory', `${mib(memory.totalMiB)}, ${mib(memory.availableMiB)} of them available as the load began`],
        ['Disk', `${number(disk.sizeGiB)} GiB, ${disk.filesystem}, ${number(disk.freeGiB)} free`],
        ['System', `${system.name}, Linux ${system.kernel}${system.virtual === '' ? '' : ` (${system.virtual})`}`],
        ['Docker', `Engine ${docker.version}, which may take every processor and all the memory`],
        [
          'Beside the product',
          otherContainers.running === 0
            ? 'no other container'
            : `${otherContainers.running} containers of other work, which held ${mib(otherContainers.memoryMiB)} and took ${otherContainers.processors} processors`,
        ],
      ],
    )
  },

  scenarios() {
    const says = { sustained: 'Sustained', spike: 'Spike' }
    return table(
      ['Scenario', 'Requests', 'Failed', 'A transfer: p50', 'p95', 'p99', 'The slowest', 'Objectives kept'],
      Object.entries(says).map(([name, title]) => {
        const figures = kept(`load/${name}`)
        const { p50, p95, p99, max } = figures.operations.transfer
        return [title, number(figures.requests.count), number(figures.requests.failed), ms(p50), ms(p95), ms(p99), ms(max), objectives(figures)]
      }),
    )
  },

  steps() {
    return table(
      ['Requests a second', 'Requests', 'Failed', 'A transfer: p50', 'p95', 'p99', 'Commits a second', 'The log on its way to the disk', 'Objectives kept'],
      stepsOf('load').map((figures) => {
        const { p50, p95, p99 } = figures.operations.transfer
        return [
          number(rateOf(figures)),
          number(figures.requests.count),
          number(figures.requests.failed),
          ms(p50),
          ms(p95),
          ms(p99),
          number(figures.database.commitsPerSecond),
          `${walShare(figures)} % of the time`,
          objectives(figures),
        ]
      }),
    )
  },

  accounts() {
    const { scenarios } = kept('load/accounts')
    return table(
      ['The transfers', 'How many', 'p50', 'p95', 'p99', 'The slowest'],
      Object.entries(ACCOUNTS).map(([name, [, says]]) => {
        const { count, p50, p95, p99, max } = scenarios[name]
        return [says, number(count), ms(p50), ms(p95), ms(p99), ms(max)]
      }),
    )
  },

  fixes() {
    const after = stepsOf('load')
    const both = (pick) => (pair) => pair.map(pick).join(' → ')
    const columnsOf = {
      'Requests a second': ([before]) => number(rateOf(before)),
      'Events waiting for a consumer, at most': both(({ backlogMax }) => number(Math.max(backlogMax['movements-projection'], backlogMax['reconciliation-movements']))),
      "The API's own memory, at most": both((figures) => mib(Math.max(...['stack-api', 'stack-api-2'].map((name) => container(figures, name).memoryMiB.own)))),
      "A transfer's p99": both(({ operations }) => ms(operations.transfer.p99)),
      'Commits a second': both(({ database }) => number(database.commitsPerSecond)),
      'Objectives kept': both(objectives),
    }
    const pairs = stepsOf('before')
      .map((before) => [before, after.find((figures) => rateOf(figures) === rateOf(before))])
      .filter(([, figures]) => figures !== undefined)
    return table(Object.keys(columnsOf), pairs.map((pair) => Object.values(columnsOf).map((column) => column(pair))))
  },

  parts() {
    const { parts } = kept('profile/profile')
    return table(
      ['Whose code it was running', 'Of the samples'],
      Object.entries(PARTS)
        .map(([name, says]) => [capital(says), parts[name]])
        .sort(([, one], [, other]) => other - one)
        .map(([says, share]) => [says, percent(share)]),
    )
  },

  consumer() {
    const { consumer } = kept('profile/profile')
    const says = {
      statement: "it waits for the database's answer to a statement",
      running: 'it runs',
      commit: 'it waits for the database to commit, which is for the log to reach the disk',
      kafka: 'it waits for Kafka to note how far it has read',
      events: 'it waits for an event',
    }
    return table(
      ['What the thread does', 'Of its time'],
      Object.entries(says)
        .sort(([one], [other]) => consumer[other] - consumer[one])
        .map(([name, what]) => [capital(what), percent(consumer[name])]),
    )
  },

  waits() {
    const { activity } = last(stepsOf('load')).database
    const says = {
      'LWLock:WALWrite': 'its turn to write the log, or that another write it',
      'IO:WalSync': 'the disk, to keep the log',
      'Client:ClientRead': 'its client, in the middle of a transaction',
      running: 'nothing: it runs',
      'Lock:transactionid': 'another transaction, over the same row',
      'Lock:tuple': 'its turn at a row',
    }
    const shares = {}
    for (const { name, share } of activity) {
      const event = name.slice(name.indexOf(' ') + 1)
      if (event in says) shares[event] = (shares[event] ?? 0) + share
    }
    return table(
      ['What a busy session waits for', 'Of the time of the busy ones'],
      Object.entries(shares)
        .sort(([, one], [, other]) => other - one)
        .map(([event, share]) => [`${capital(says[event])}${event === 'running' ? '' : ` (\`${event}\`)`}`, percent(share)]),
    )
  },

  containers() {
    const [steady, step] = [kept('load/sustained'), keptStep()]
    return table(
      ['Container', `Processors at ${rateOf(steady)} a second`, `at ${rateOf(step)}`, 'Memory of its own', 'Its limit'],
      Object.entries(SERVICES).map(([name, says]) => {
        const [one, other] = [container(steady, name), container(step, name)]
        return [says, number(one.processors.mean), number(other.processors.mean), mib(Math.max(one.memoryMiB.own, other.memoryMiB.own)), mib(other.memoryMiB.limit)]
      }),
    )
  },

  jvms() {
    const step = keptStep()
    return table(
      ['Service', 'Limit', 'Memory of its own', 'Heap', 'Beside the heap', 'Pauses in the minute', 'p99', 'The longest', 'Of the time'],
      Object.keys(step.collector).sort((one, other) => Object.keys(SERVICES).indexOf(one) - Object.keys(SERVICES).indexOf(other)).map((name) => {
        const { own, limit } = container(step, name).memoryMiB
        const { heapMiB, besideMiB } = step.signals.jvm[name]
        const { pauses, full, p99Ms, maxMs, shareOfTime } = step.collector[name]
        return [SERVICES[name], mib(limit), mib(own), mib(heapMiB), mib(besideMiB), `${pauses}${full > 0 ? `, ${full} of them full` : ''}`, ms(p99Ms), ms(maxMs), percent(shareOfTime)]
      }),
    )
  },

  native() {
    const { besideTheHeapMiB } = kept('profile/profile')
    return table(
      ['For what', 'How much'],
      Object.entries(besideTheHeapMiB)
        .sort(([, one], [, other]) => other - one)
        .filter(([, size]) => size >= 5)
        .map(([name, size]) => [name, mib(size)]),
    )
  },

  benchmarks() {
    return table(
      ['What', 'Microseconds', 'Error', 'What it allocates', 'Its benchmark'],
      benchmarks().map(({ says, microseconds, error, bytes, name }) => [
        capital(says),
        number(microseconds),
        error === 0 ? 'under 0.001' : `± ${number(error)}`,
        `${number(bytes)} bytes`,
        `\`${name.split('.')[1]}\``,
      ]),
    )
  },

  experiments() {
    return table(
      ['Experiment', 'Operations answered', 'Attempts that failed', 'Longest time with none answered', 'The event that waited most', 'Caught up', 'Sent twice to Kafka', 'Found applied already', 'What broke'],
      EXPERIMENTS.map((name) => {
        const { clients, events, repeated, broken } = kept(`chaos/${name}`)
        return [
          `[${name}](#${name})`,
          number(clients.operations.answered),
          clients.failedAttempts === 0 ? 'none' : `${number(clients.failedAttempts)}, the last ${number(clients.untilTheLastFailure)} s after the fault`,
          `${number(clients.gap.seconds)} s`,
          `${number(events.worstAppliedSeconds)} s`,
          events.caughtUpAfter === null ? 'never behind' : `${number(events.caughtUpAfter)} s after the fault`,
          number(repeated.extraRecords),
          number(sum(repeated.foundAppliedAlready)),
          broken.length === 0 ? 'nothing' : broken.join('; '),
        ]
      }),
    )
  },

  bites() {
    return table(
      ['What is lowered', 'The experiment', 'What it found'],
      Object.entries(BITES).map(([name, says]) => [
        capital(says),
        `\`${name === 'bite-acks' ? 'leader' : 'brokers'}\``,
        capital(kept(`chaos/${name}`).broken.join('; ').replace(/ \(see [^)]*\)/g, '')),
      ]),
    )
  },

  nodes() {
    const used = {}
    for (const experiment of namesOf('chaos')) {
      for (const { name, processors, memoryMiB } of kept(`chaos/${experiment}`).nodes) {
        const most = (used[name] ??= { processors: 0, own: 0, limit: memoryMiB.limit })
        most.processors = Math.max(most.processors, processors)
        most.own = Math.max(most.own, memoryMiB.own)
      }
    }
    return table(
      ['Node', 'Memory of its own, at most', 'Its limit', 'Processors, the most in an experiment'],
      Object.entries(used)
        .sort(([one], [other]) => one.localeCompare(other))
        .map(([name, { processors, own, limit }]) => [`\`${name}\``, mib(own), mib(limit), number(processors)]),
    )
  },

  restore() {
    const figures = kept('restore/restore')
    const moments = { before: 'Before', restored: 'Restored', resent: 'Sent again', recovered: 'After the procedure', rebuilt: 'After a rebuild' }
    const of = (moment) => figures[moment]
    return table(
      ['What', ...Object.values(moments)],
      [
        ...Object.keys(of('before').counts).map((name) => [capital(name), ...Object.keys(moments).map((moment) => number(of(moment).counts[name]))]),
        ['Invariants that fail', ...Object.keys(moments).map((moment) => of(moment).failing)],
      ],
    )
  },
}

// --- the charts -----------------------------------------------------------------------------------------------------------

const CHART = {
  steps() {
    const steps = stepsOf('load')
    return lines({
      title: 'How long a transfer took, step by step',
      about: 'Milliseconds, on a logarithmic scale: the median, and what 95 and 99 of each 100 took at most',
      x: { domain: [0, rateOf(last(steps))], ticks: [0, ...steps.map(rateOf)], name: 'requests a second' },
      y: { domain: [1, 1000], log: true, name: 'ms' },
      series: ['p99', 'p95', 'p50'].map((name) => ({ name, points: steps.map((figures) => [rateOf(figures), figures.operations.transfer[name]]) })),
      limit: { y: 500, name: "the objective: 99 % within half a second" },
    })
  },

  wal() {
    const steps = stepsOf('load')
    return columns({
      title: "The time the database's log was on its way to the disk",
      about: 'One trip at a time: how many there were in a second, by how long each took',
      names: steps.map((figures) => `${rateOf(figures)} a second`),
      series: [{ name: 'time', values: steps.map(walShare) }],
      y: { domain: [0, 100], name: '% of the time' },
    })
  },

  backlog() {
    const steps = stepsOf('load')
    const waited = (figures) => [rateOf(figures), Math.max(1, figures.backlogMax['movements-projection'])]
    return lines({
      title: 'The events that waited for the consumer that writes the movements',
      about: 'The most that were seen waiting at each step, on a logarithmic scale',
      x: { domain: [0, rateOf(last(steps))], ticks: [0, ...steps.map(rateOf)], name: 'requests a second' },
      y: { domain: [1, 1000], log: true, name: 'events' },
      series: [
        { name: 'now', points: steps.map(waited) },
        { name: 'before the changes', points: stepsOf('before').map(waited) },
      ],
      limit: { y: 100, name: 'the objective: fewer than a hundred' },
    })
  },

  spike() {
    const { series, window, settings } = kept('load/spike')
    return timeline({
      title: 'The spike, second by second',
      about: `From ${rateOf({ settings })} requests a second to ${rateOf({ settings }) * Number(/LOAD_PEAK=(\d+)/.exec(settings)[1])}, and back`,
      seconds: window.seconds,
      plots: [
        { name: 'operations that move money, answered each second', series: [{ name: 'answered', points: series.money.map((row) => [row[0], row[1]]) }] },
        { name: 'their p99: ms', series: [{ name: 'p99', points: series.money.map((row) => [row[0], row[4]]), color: 2 }] },
      ],
    })
  },

  accounts() {
    const { scenarios } = kept('load/accounts')
    return columns({
      title: 'The same transfers, over spread accounts and over hot ones',
      about: 'Milliseconds, on a logarithmic scale',
      names: Object.values(ACCOUNTS).map(([name]) => name),
      series: ['p50', 'p95', 'p99'].map((name) => ({ name, values: Object.keys(ACCOUNTS).map((kind) => scenarios[kind][name]) })),
      y: { domain: [1, 1000], log: true, name: 'ms' },
    })
  },

  memory() {
    const step = keptStep()
    return rows({
      title: `What each container took of its memory, at ${rateOf(step)} requests a second`,
      about: 'Of its own: without the files it read, which the kernel keeps while there is room',
      items: Object.entries(SERVICES).map(([name, says]) => {
        const { own, limit } = container(step, name).memoryMiB
        return { name: says, value: Math.round((own / limit) * 100), says: `${number(own)} of ${mib(limit)}` }
      }),
      domain: [0, 100],
      unit: '% of its limit',
    })
  },

  benchmarks() {
    return rows({
      title: 'One call of each step of the core',
      about: 'Microseconds, on a logarithmic scale',
      items: benchmarks()
        .sort((one, other) => other.microseconds - one.microseconds)
        .map(({ says, microseconds, error }) => ({ name: says, value: microseconds, error, says: `${number(microseconds)} µs` })),
      domain: [0.01, 100],
      log: true,
      unit: 'µs',
    })
  },
}

for (const name of EXPERIMENTS) {
  CHART[`chaos-${name}`] = () => {
    const { series, began, fault, released, rate } = kept(`chaos/${name}`)
    const column = (index) => series.money.map((row) => [row[0], row[index]])
    return timeline({
      title: `The experiment ${name}, second by second`,
      about: `${rate} requests a second`,
      seconds: series.money.length,
      plots: [
        { name: 'operations that move money', series: [{ name: 'answered', points: column(1) }, { name: 'failed, and tried again', points: column(2) }] },
        { name: "the longest wait of that second's events, until they were applied: s", series: [{ name: 'wait', points: column(3), color: 3 }], height: 80 },
      ],
      marks: [
        { x: (fault - began) / 1000, name: 'the fault' },
        ...(released === undefined ? [] : [{ x: (released - began) / 1000, name: 'its end' }]),
      ],
    })
  }
}

// --- the documents --------------------------------------------------------------------------------------------------------

const FIGURE = /<!-- figure: (\S+) (\S+?)(?: (\S+))? -->[^<]*<!-- end -->/g
const TABLE = /<!-- figures: (\S+) -->[\s\S]*?<!-- end figures -->/g

/** A document with what the data say in each of its places. */
function filled(source, wrong) {
  if (/<!-- (?:figures?:|end)/.test(source.replace(FIGURE, '').replace(TABLE, ''))) wrong('one of its places for a figure is not whole')
  // Markdown takes a line, or an item of a list, that begins with a comment for a block of its own, and the sentence breaks there.
  for (const [line] of source.matchAll(/^[ >]*(?:(?:[*+-]|\d+[.)]) +)*<!-- figure: .*$/gm)) wrong(`a line begins with the place of a figure: ${line.trim()}`)
  return source
    .replace(FIGURE, (whole, file, path, format) => {
      const value = existsSync(`${DATA}/${file}.json`) ? at(kept(file), path) : undefined
      const says = value === undefined || value === null ? undefined : FORMATS[format ?? 'number']?.(value)
      if (says === undefined) {
        wrong(`there is no figure ${file} ${path}${format === undefined ? '' : ` ${format}`}`)
        return whole
      }
      return `<!-- figure: ${file} ${path}${format === undefined ? '' : ` ${format}`} -->${says}<!-- end -->`
    })
    .replace(TABLE, (whole, name) => {
      if (TABLES[name] === undefined) {
        wrong(`there is no table ${name}`)
        return whole
      }
      return `<!-- figures: ${name} -->\n\n${TABLES[name]()}\n\n<!-- end figures -->`
    })
}

/** The numbers a document says on its own: neither from the data nor given. What is code, or a link's address, is not read. */
function ownNumbers(source) {
  const given = new Set([...source.matchAll(/<!-- given: ([\s\S]*?) -->/g)].flatMap(([, list]) => list.split(';').map((one) => one.trim().replace(/\s+/g, ' '))))
  const prose = source
    .replace(/^ {0,3}```[\s\S]*?^ {0,3}```/gm, '')
    .replace(/^<!-- coverage:start -->$[\s\S]*?^<!-- coverage:end -->$/gm, ' ')
    .replace(FIGURE, '')
    .replace(TABLE, '')
    // A space in its place: what is on its two sides must not join into another comment, or another number.
    .replace(/<!--[\s\S]*?-->/g, ' ')
    .replace(/`[^`]*`/g, '')
    .replace(/\]\([^)]*\)/g, ']')
    .replace(/\bADRs? \d+(?:(?:, | and | to )\d+)*/g, '')
    .replace(/^\d+\. /gm, '')
    .replace(/\s+/g, ' ')
  // A number, with the word after it when it has one: "35 %". "Two" is a word, and "p99" or "SHA-256" a name.
  return [...prose.matchAll(/(?<![\w.,]|[A-Z]-)\d(?:[\d.,]*\d)?/g)]
    .map(({ 0: found, index }) => [found, /^ ?(%|[A-Za-zµ]+)/.exec(prose.slice(index + found.length))?.[1]])
    .map(([found, word]) => (word === undefined ? found : `${found} ${word}`))
    .filter((own) => !given.has(own))
}

const [command, ...rest] = process.argv.slice(2)
if (command === 'keep' && rest.length >= 2) {
  keep(rest[0], rest.slice(1))
  console.log(`${DATA}/${rest[0]}: ${namesOf(rest[0]).join(', ')}`)
} else if (command === undefined || command === '--check') {
  const check = command === '--check'
  const problems = []
  for (const file of DOCUMENTS) {
    const source = readFileSync(file, 'utf8')
    const result = filled(source, (problem) => problems.push(`${file}: ${problem}`))
    for (const own of ownNumbers(result)) problems.push(`${file} says "${own}", which is neither from the data nor given`)
    if (result === source) continue
    if (check) problems.push(`${file} does not say what the data give (make figures)`)
    else writeFileSync(file, result)
  }
  mkdirSync(CHARTS, { recursive: true })
  for (const [name, draw] of Object.entries(CHART)) {
    const file = `${CHARTS}/${name}.svg`
    const drawn = draw()
    if (existsSync(file) && readFileSync(file, 'utf8') === drawn) continue
    if (check) problems.push(`${file} is not what the data give (make figures)`)
    else writeFileSync(file, drawn)
  }
  for (const file of readdirSync(CHARTS)) if (!(file.replace('.svg', '') in CHART)) problems.push(`${CHARTS}/${file} is a chart that nothing draws`)
  for (const problem of problems) console.error(problem)
  if (problems.length > 0) process.exit(1)
  console.log(`${DOCUMENTS.length} documents and ${Object.keys(CHART).length} charts say what the data give`)
} else {
  console.error('usage: node deploy/load/document.mjs [--check | keep <set> <folder>...]')
  process.exit(2)
}
