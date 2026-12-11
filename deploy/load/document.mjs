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
// Each document in Spanish, and its charts, are written from the same data, said and written as they are in Colombia (ADR
// 282). Their numbers are those of the English ones, which make lint's parity check compares: the given lists are read in
// English only.
import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { columns, lines, rows, speak, timeline } from './charts.mjs'

const DATA = 'docs/performance/data'
const CHARTS = 'docs/performance/charts'
// The documents of the measures, the front page and the notes of each version: every number in them comes from the data,
// or is given.
const DOCUMENTS = [
  ...['docs/performance/README.md', 'docs/performance/jvm.md', 'docs/operations/chaos.md', 'docs/operations/restore.md', 'README.md'],
  ...readdirSync('docs/releases').filter((name) => name.endsWith('.md')).sort().map((name) => `docs/releases/${name}`),
]

/** Where the Spanish of an English document is. */
const spanishOf = (file) => (file === 'README.md' ? 'README.es.md' : file.replace(/^docs\//, 'docs/es/'))
const LANGUAGES = {
  en: { locale: 'en-US', documents: DOCUMENTS, charts: CHARTS },
  es: { locale: 'es-CO', documents: DOCUMENTS.map(spanishOf), charts: spanishOf(CHARTS) },
}
let speaking = 'en'
/** The words of the language being written. */
const t = (english, spanish) => (speaking === 'es' ? spanish : english)
const MONTHS_ES = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre']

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

const number = (value) => value.toLocaleString(LANGUAGES[speaking].locale, { maximumFractionDigits: 3 })
const percent = (share) => `${number(Number((share * 100).toFixed(1)))} %`
const ms = (value) => (value === null || value === undefined ? '' : `${number(value)} ms`)
const mib = (value) => `${number(value)} MiB`
const capital = (text) => text[0].toUpperCase() + text.slice(1)

/** The day of an instant, where the machine is: Colombia's, five hours before UTC all year. */
function day(instant) {
  const iso = new Date(new Date(instant).getTime() - 5 * 3_600_000).toISOString().slice(0, 10)
  const [year, month, date] = iso.split('-').map(Number)
  return t(iso, `${date} de ${MONTHS_ES[month - 1]} de ${year}`)
}

// What a figure's marker may ask for after its path.
const FORMATS = {
  number: (value) => (typeof value === 'number' ? number(value) : String(value)),
  percent,
  day,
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
  if (broken.length === 0) return t('all five', 'los cinco')
  const each = broken.map(({ name, measured, target }) => `\`${name}\`: ${percent(measured)} ${t('of', 'de')} ${percent(target)}`)
  return `${t('all but', 'todos menos')} ${each.join(', ')}`
}

/** What a name says in the language being written: [English, Spanish]. */
const said = ([english, spanish]) => t(english, spanish)

const SERVICES = {
  'stack-api': ['API, first instance', 'API, primera instancia'],
  'stack-api-2': ['API, second instance', 'API, segunda instancia'],
  'stack-worker': ['Worker of the movements', 'Worker de los movimientos'],
  'stack-worker-webhooks': ['Worker of the webhooks', 'Worker de los webhooks'],
  'stack-worker-reconciliation': ['Worker of the reconciliation', 'Worker de la conciliación'],
  'stack-simulator': ['Simulator', 'Simulador'],
  'stack-database': ['PostgreSQL', 'PostgreSQL'],
  'stack-kafka': ['Kafka', 'Kafka'],
  'stack-observability': ['Observability', 'Observabilidad'],
}

const ACCOUNTS = {
  spread: [
    ['spread wallets', 'billeteras repartidas'],
    ["Between the hundred customers' wallets of an organization", 'Entre las cien billeteras de clientes de una organización'],
  ],
  // A name of the chart may take two lines: \n is where the second begins.
  system: [
    ['one hot system account', 'una cuenta del sistema\nde alta concurrencia'],
    ["Into and out of the organization's payout bank account, every one", 'Hacia y desde la cuenta bancaria de dispersiones de la organización, todas'],
  ],
  wallet: [
    ['one hot wallet', 'una billetera\nde alta concurrencia'],
    ["Into and out of one customer's wallet, every one", 'Hacia y desde la billetera de un cliente, todas'],
  ],
}

const BENCHMARKS = {
  'TokenBenchmark.digestOfAToken': ["the digest of a request's token", 'la huella del token de una solicitud'],
  'FingerprintBenchmark.fingerprintOfATransfer': ["the fingerprint of a transfer's body", 'la huella del cuerpo de una transferencia'],
  'IdentifierBenchmark.newIdentifier': ['a new identifier', 'un identificador nuevo'],
  'IdentifierBenchmark.newIdentifierByEightThreads': ['the same, by eight threads at once', 'lo mismo, con ocho hilos a la vez'],
  'EventBenchmark.writeAnEvent': ['the event of a movement, written', 'el evento de un movimiento, escrito'],
  'EventBenchmark.readAnEvent': ['the event of a movement, read', 'el evento de un movimiento, leído'],
  'ChargeBenchmark.chargesOfAPayment': ["a payment's charges", 'los cargos de un pago'],
  'ChargeBenchmark.chargesThatDoNotFit': ['the same, when it does not cover them', 'lo mismo, cuando no alcanza a cubrirlos'],
  'RailBenchmark.checkASignature': ['the signature of a message of the rail', 'la firma de un mensaje del riel'],
  'RailBenchmark.readATransfer': ['a message of the rail, read (pacs.008)', 'un mensaje del riel, leído (pacs.008)'],
  'SealBenchmark.digestOfAnEntry': ['the digest an entry is sealed with', 'la huella con que se sella un asiento'],
}
function benchmarks() {
  const { results } = kept('benchmarks/results')
  for (const { name } of results) if (!(name in BENCHMARKS)) throw new Error(`The benchmark ${name} has no name in the documents`)
  return Object.entries(BENCHMARKS).map(([name, says]) => ({ ...results.find((one) => one.name === name), says: said(says) }))
}

const EXPERIMENTS = ['leader', 'brokers', 'relay', 'consumer', 'database', 'drain']
const BITES = {
  'bite-replicas': ['a write needs one copy, not two', 'una escritura necesita una copia, no dos'],
  'bite-acks': ['the relay asks for one confirmation, not all', 'el publicador pide una confirmación, no todas'],
}

// What broke, as the runs write it, in Spanish: a shape for each, its numbers written as in Colombia. A run that writes what
// no shape says stops the Spanish until one is written here.
const BROKEN_ES = [
  [/^events still wait three minutes after the load$/, () => 'los eventos todavía esperan tres minutos después de la carga'],
  [/^the ledger's checks: (.*)$/, (checks) => `las comprobaciones del libro mayor: ${checks.split(', ').map(checkEs).join(', ')}`],
  [/^an invariant fails$/, () => 'una invariante falla'],
  [/^(\d+) events Kafka had confirmed are not in it$/, (count) => `${number(Number(count))} eventos que Kafka había confirmado no están en él`],
  [/^(\d+) events were confirmed with only one broker up$/, (count) => `${number(Number(count))} eventos se confirmaron con un solo bróker arriba`],
]
const CHECKS_ES = {
  "movements that differ from the ledger's lines": 'movimientos que difieren de las líneas del libro mayor',
  'events a consumer never applied': 'eventos que un consumidor nunca aplicó',
}
function checkEs(check) {
  const [, name, count] = /^(.*): (\d+)$/.exec(check) ?? []
  if (!(name in CHECKS_ES)) throw new Error(`What the ledger's check "${check}" says has no Spanish in deploy/load/document.mjs`)
  return `${CHECKS_ES[name]}: ${number(Number(count))}`
}
/** One thing that broke in a run, in the language being written; where to see it stays as it is. */
function brokenSaid(what) {
  if (speaking !== 'es') return what
  const [, thing, see] = /^(.*?)(?: \(see ([^)]*)\))?$/.exec(what)
  for (const [shape, say] of BROKEN_ES) {
    const found = shape.exec(thing)
    if (found) return `${say(...found.slice(1))}${see === undefined ? '' : ` (ver ${see})`}`
  }
  throw new Error(`What broke, "${what}", has no Spanish in deploy/load/document.mjs`)
}
/** What broke in a run: the runs join several things in one with "; ". */
const brokenAll = (list) => list.flatMap((what) => what.split('; ')).map(brokenSaid).join('; ')

const PARTS = {
  spring: ["Spring's own", 'el propio de Spring'],
  telemetry: [
    "the telemetry's: the traces, the metrics, and the proxies that observe each query",
    'el de la telemetría: las trazas, las métricas y los proxies que observan cada consulta',
  ],
  product: ["the product's own", 'el propio del producto'],
  tomcat: ["Tomcat's, the web server", 'el de Tomcat, el servidor web'],
  driver: ["PostgreSQL's driver's", 'el del driver de PostgreSQL'],
  hibernate: ["Hibernate's", 'el de Hibernate'],
  json: ['what reads and writes JSON', 'lo que lee y escribe JSON'],
  kafka: ["Kafka's producer's", 'el del productor de Kafka'],
  security: ["Spring Security's", 'el de Spring Security'],
  rest: ['any other', 'cualquier otro'],
}

// --- the tables ---------------------------------------------------------------------------------------------------------

function table(head, body) {
  const line = (cells) => `| ${cells.join(' | ')} |`
  return [line(head), line(head.map(() => '---')), ...body.map(line)].join('\n')
}

const TABLES = {
  machine() {
    const { processor, memory, disk, system, docker, otherContainers } = kept('load/machine')
    const others = otherContainers.running === 0
      ? t('no other container', 'ningún otro contenedor')
      : t(
          `${otherContainers.running} containers of other work, which held ${mib(otherContainers.memoryMiB)} and took ${otherContainers.processors} processors`,
          `${otherContainers.running} contenedores de otro trabajo, que ocupaban ${mib(otherContainers.memoryMiB)} y tomaban ${number(otherContainers.processors)} procesadores`,
        )
    return table(
      [t('What', 'Qué'), t('Which', 'Cuál')],
      [
        [t('Processor', 'Procesador'), `${processor.model}, ${processor.logical} ${t('logical processors', 'procesadores lógicos')}`],
        [
          t('Memory', 'Memoria'),
          t(
            `${mib(memory.totalMiB)}, ${mib(memory.availableMiB)} of them available as the load began`,
            `${mib(memory.totalMiB)}, ${mib(memory.availableMiB)} de ellos disponibles al empezar la carga`,
          ),
        ],
        [t('Disk', 'Disco'), `${number(disk.sizeGiB)} GiB, ${disk.filesystem}, ${number(disk.freeGiB)} ${t('free', 'libres')}`],
        [t('System', 'Sistema'), `${system.name}, Linux ${system.kernel}${system.virtual === '' ? '' : ` (${virtualSaid(system.virtual)})`}`],
        ['Docker', t(`Engine ${docker.version}, which may take every processor and all the memory`, `Engine ${docker.version}, que puede tomar todos los procesadores y toda la memoria`)],
        [t('Beside the product', 'Junto al producto'), others],
      ],
    )
  },

  scenarios() {
    const says = { sustained: t('Sustained', 'Sostenida'), spike: t('Spike', 'Pico') }
    return table(
      [
        t('Scenario', 'Escenario'),
        t('Requests', 'Solicitudes'),
        t('Failed', 'Fallidas'),
        t('A transfer: p50', 'Una transferencia: p50'),
        'p95',
        'p99',
        t('The slowest', 'La más lenta'),
        t('Objectives kept', 'Objetivos cumplidos'),
      ],
      Object.entries(says).map(([name, title]) => {
        const figures = kept(`load/${name}`)
        const { p50, p95, p99, max } = figures.operations.transfer
        return [title, number(figures.requests.count), number(figures.requests.failed), ms(p50), ms(p95), ms(p99), ms(max), objectives(figures)]
      }),
    )
  },

  steps() {
    return table(
      [
        t('Requests a second', 'Solicitudes por segundo'),
        t('Requests', 'Solicitudes'),
        t('Failed', 'Fallidas'),
        t('A transfer: p50', 'Una transferencia: p50'),
        'p95',
        'p99',
        t('Commits a second', 'Confirmaciones por segundo'),
        t('The log on its way to the disk', 'El registro camino al disco'),
        t('Objectives kept', 'Objetivos cumplidos'),
      ],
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
          `${walShare(figures)} % ${t('of the time', 'del tiempo')}`,
          objectives(figures),
        ]
      }),
    )
  },

  accounts() {
    const { scenarios } = kept('load/accounts')
    return table(
      [t('The transfers', 'Las transferencias'), t('How many', 'Cuántas'), 'p50', 'p95', 'p99', t('The slowest', 'La más lenta')],
      Object.entries(ACCOUNTS).map(([name, [, says]]) => {
        const { count, p50, p95, p99, max } = scenarios[name]
        return [said(says), number(count), ms(p50), ms(p95), ms(p99), ms(max)]
      }),
    )
  },

  fixes() {
    const after = stepsOf('load')
    const both = (pick) => (pair) => pair.map(pick).join(' → ')
    const columnsOf = {
      [t('Requests a second', 'Solicitudes por segundo')]: ([before]) => number(rateOf(before)),
      [t('Events waiting for a consumer, at most', 'Eventos que esperan a un consumidor, como máximo')]: both(({ backlogMax }) =>
        number(Math.max(backlogMax['movements-projection'], backlogMax['reconciliation-movements'])),
      ),
      [t("The API's own memory, at most", 'La memoria propia de la API, como máximo')]: both((figures) =>
        mib(Math.max(...['stack-api', 'stack-api-2'].map((name) => container(figures, name).memoryMiB.own))),
      ),
      [t("A transfer's p99", 'El p99 de una transferencia')]: both(({ operations }) => ms(operations.transfer.p99)),
      [t('Commits a second', 'Confirmaciones por segundo')]: both(({ database }) => number(database.commitsPerSecond)),
      [t('Objectives kept', 'Objetivos cumplidos')]: both(objectives),
    }
    const pairs = stepsOf('before')
      .map((before) => [before, after.find((figures) => rateOf(figures) === rateOf(before))])
      .filter(([, figures]) => figures !== undefined)
    return table(Object.keys(columnsOf), pairs.map((pair) => Object.values(columnsOf).map((column) => column(pair))))
  },

  parts() {
    const { parts } = kept('profile/profile')
    return table(
      [t('Whose code it was running', 'De quién era el código que corría'), t('Of the samples', 'De las muestras')],
      Object.entries(PARTS)
        .map(([name, says]) => [capital(said(says)), parts[name]])
        .sort(([, one], [, other]) => other - one)
        .map(([says, share]) => [says, percent(share)]),
    )
  },

  consumer() {
    const { consumer } = kept('profile/profile')
    const says = {
      statement: [t("it waits for the database's answer to a statement", 'espera la respuesta de la base de datos a una sentencia')],
      running: [t('it runs', 'corre')],
      commit: [
        t(
          'it waits for the database to commit, which is for the log to reach the disk',
          'espera a que la base de datos confirme, que es esperar a que el registro llegue al disco',
        ),
      ],
      kafka: [t('it waits for Kafka to note how far it has read', 'espera a que Kafka anote hasta dónde ha leído')],
      events: [t('it waits for an event', 'espera un evento')],
    }
    return table(
      [t('What the thread does', 'Qué hace el hilo'), t('Of its time', 'De su tiempo')],
      Object.entries(says)
        .sort(([one], [other]) => consumer[other] - consumer[one])
        .map(([name, [what]]) => [capital(what), percent(consumer[name])]),
    )
  },

  waits() {
    const { activity } = last(stepsOf('load')).database
    const says = {
      'LWLock:WALWrite': t('its turn to write the log, or that another write it', 'su turno para escribir el registro, o que otra lo escriba'),
      'IO:WalSync': t('the disk, to keep the log', 'el disco, para guardar el registro'),
      'Client:ClientRead': t('its client, in the middle of a transaction', 'su programa cliente, en mitad de una transacción'),
      running: t('nothing: it runs', 'nada: corre'),
      'Lock:transactionid': t('another transaction, over the same row', 'otra transacción, sobre la misma fila'),
      'Lock:tuple': t('its turn at a row', 'su turno en una fila'),
    }
    const shares = {}
    for (const { name, share } of activity) {
      const event = name.slice(name.indexOf(' ') + 1)
      if (event in says) shares[event] = (shares[event] ?? 0) + share
    }
    return table(
      [t('What a busy session waits for', 'Qué espera una sesión ocupada'), t('Of the time of the busy ones', 'Del tiempo de las ocupadas')],
      Object.entries(shares)
        .sort(([, one], [, other]) => other - one)
        .map(([event, share]) => [`${capital(says[event])}${event === 'running' ? '' : ` (\`${event}\`)`}`, percent(share)]),
    )
  },

  containers() {
    const [steady, step] = [kept('load/sustained'), keptStep()]
    return table(
      [
        t('Container', 'Contenedor'),
        t(`Processors at ${rateOf(steady)} a second`, `Procesadores a ${rateOf(steady)} por segundo`),
        t(`at ${rateOf(step)}`, `a ${rateOf(step)}`),
        t('Memory of its own', 'Memoria propia'),
        t('Its limit', 'Su límite'),
      ],
      Object.entries(SERVICES).map(([name, says]) => {
        const [one, other] = [container(steady, name), container(step, name)]
        return [said(says), number(one.processors.mean), number(other.processors.mean), mib(Math.max(one.memoryMiB.own, other.memoryMiB.own)), mib(other.memoryMiB.limit)]
      }),
    )
  },

  jvms() {
    const step = keptStep()
    return table(
      [
        t('Service', 'Servicio'),
        t('Limit', 'Límite'),
        t('Memory of its own', 'Memoria propia'),
        'Heap',
        t('Beside the heap', 'Fuera del heap'),
        t('Pauses in the minute', 'Pausas en el minuto'),
        'p99',
        t('The longest', 'La más larga'),
        t('Of the time', 'Del tiempo'),
      ],
      Object.keys(step.collector).sort((one, other) => Object.keys(SERVICES).indexOf(one) - Object.keys(SERVICES).indexOf(other)).map((name) => {
        const { own, limit } = container(step, name).memoryMiB
        const { heapMiB, besideMiB } = step.signals.jvm[name]
        const { pauses, full, p99Ms, maxMs, shareOfTime } = step.collector[name]
        const fullOnes = full > 0 ? t(`, ${full} of them full`, `, ${full} de ellas completas`) : ''
        return [said(SERVICES[name]), mib(limit), mib(own), mib(heapMiB), mib(besideMiB), `${pauses}${fullOnes}`, ms(p99Ms), ms(maxMs), percent(shareOfTime)]
      }),
    )
  },

  native() {
    const { besideTheHeapMiB } = kept('profile/profile')
    return table(
      [t('For what', 'Para qué'), t('How much', 'Cuánto')],
      Object.entries(besideTheHeapMiB)
        .sort(([, one], [, other]) => other - one)
        .filter(([, size]) => size >= 5)
        .map(([name, size]) => [name, mib(size)]),
    )
  },

  benchmarks() {
    return table(
      [t('What', 'Qué'), t('Microseconds', 'Microsegundos'), 'Error', t('What it allocates', 'Lo que asigna'), t('Its benchmark', 'Su benchmark')],
      benchmarks().map(({ says, microseconds, error, bytes, name }) => [
        capital(says),
        number(microseconds),
        error === 0 ? t('under 0.001', 'menos de 0,001') : `± ${number(error)}`,
        `${number(bytes)} bytes`,
        `\`${name.split('.')[1]}\``,
      ]),
    )
  },

  experiments() {
    return table(
      [
        t('Experiment', 'Experimento'),
        t('Operations answered', 'Operaciones respondidas'),
        t('Attempts that failed', 'Intentos que fallaron'),
        t('Longest time with none answered', 'El tiempo más largo sin ninguna respondida'),
        t('The event that waited most', 'El evento que más esperó'),
        t('Caught up', 'Se puso al día'),
        t('Sent twice to Kafka', 'Enviados dos veces a Kafka'),
        t('Found applied already', 'Encontrados ya aplicados'),
        t('What broke', 'Qué se rompió'),
      ],
      EXPERIMENTS.map((name) => {
        const { clients, events, repeated, broken } = kept(`chaos/${name}`)
        const failed = clients.failedAttempts === 0
          ? t('none', 'ninguno')
          : t(
              `${number(clients.failedAttempts)}, the last ${number(clients.untilTheLastFailure)} s after the fault`,
              `${number(clients.failedAttempts)}, el último ${number(clients.untilTheLastFailure)} s después de la falla`,
            )
        const caughtUp = events.caughtUpAfter === null
          ? t('never behind', 'nunca atrasado')
          : t(`${number(events.caughtUpAfter)} s after the fault`, `${number(events.caughtUpAfter)} s después de la falla`)
        return [
          `[${name}](#${name})`,
          number(clients.operations.answered),
          failed,
          `${number(clients.gap.seconds)} s`,
          `${number(events.worstAppliedSeconds)} s`,
          caughtUp,
          number(repeated.extraRecords),
          number(sum(repeated.foundAppliedAlready)),
          broken.length === 0 ? t('nothing', 'nada') : brokenAll(broken),
        ]
      }),
    )
  },

  bites() {
    return table(
      [t('What is lowered', 'Lo que se rebaja'), t('The experiment', 'El experimento'), t('What it found', 'Lo que encontró')],
      Object.entries(BITES).map(([name, says]) => [
        capital(said(says)),
        `\`${name === 'bite-acks' ? 'leader' : 'brokers'}\``,
        capital(brokenAll(kept(`chaos/${name}`).broken.map((what) => what.replace(/ \(see [^)]*\)/g, '')))),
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
      [
        t('Node', 'Nodo'),
        t('Memory of its own, at most', 'Memoria propia, como máximo'),
        t('Its limit', 'Su límite'),
        t('Processors, the most in an experiment', 'Procesadores, lo máximo en un experimento'),
      ],
      Object.entries(used)
        .sort(([one], [other]) => one.localeCompare(other))
        .map(([name, { processors, own, limit }]) => [`\`${name}\``, mib(own), mib(limit), number(processors)]),
    )
  },

  restore() {
    const figures = kept('restore/restore')
    const moments = {
      before: t('Before', 'Antes'),
      restored: t('Restored', 'Al restaurar'),
      resent: t('Sent again', 'Al reenviar'),
      recovered: t('After the procedure', 'Después del procedimiento'),
      rebuilt: t('After a rebuild', 'Después de una reconstrucción'),
    }
    const of = (moment) => figures[moment]
    return table(
      [t('What', 'Qué'), ...Object.values(moments)],
      [
        ...Object.keys(of('before').counts).map((name) => [capital(countSaid(name)), ...Object.keys(moments).map((moment) => number(of(moment).counts[name]))]),
        [t('Invariants that fail', 'Invariantes que fallan'), ...Object.keys(moments).map((moment) => failingSaid(of(moment).failing))],
      ],
    )
  },
}

// What the restore counts, in Spanish: a count the data have and this does not stops the Spanish until it is written here.
const COUNTS_ES = {
  entries: 'asientos',
  events: 'eventos',
  seals: 'sellos',
  'incoming payments': 'pagos entrantes',
  'lines without their movement': 'líneas sin su movimiento',
  'movements without their line': 'movimientos sin su línea',
  'events not published': 'eventos sin publicar',
  'events published that a consumer has not applied': 'eventos publicados que un consumidor no ha aplicado',
  'webhooks received of events the ledger does not have': 'webhooks recibidos de eventos que el libro mayor no tiene',
  'webhooks received more than once': 'webhooks recibidos más de una vez',
  'transfers settled by the rail that the ledger does not have': 'transferencias liquidadas por el riel que el libro mayor no tiene',
}
function countSaid(name) {
  if (speaking !== 'es') return name
  if (!(name in COUNTS_ES)) throw new Error(`The restore's count "${name}" has no Spanish in deploy/load/document.mjs`)
  return COUNTS_ES[name]
}

/** The invariants that fail, as deploy/chaos/restore.sh writes them: none, or each with the organizations where it fails. */
function failingSaid(failing) {
  if (speaking !== 'es') return failing
  if (failing === 'none') return 'ninguno'
  return failing
    .split(', ')
    .map((one) => {
      const [, invariant, count] = /^([a-z-]+) in (\d+) organizations$/.exec(one) ?? []
      if (invariant === undefined) throw new Error(`What fails, "${one}", has no Spanish in deploy/load/document.mjs`)
      return `${invariant} en ${count} ${count === '1' ? 'organización' : 'organizaciones'}`
    })
    .join(', ')
}

// What deploy/load/machine.sh says of a virtual machine.
const VIRTUAL_ES = { 'WSL 2, a virtual machine of Windows: its disk is a file there': 'WSL 2, una máquina virtual de Windows: su disco es un archivo allí' }
function virtualSaid(virtual) {
  if (speaking !== 'es') return virtual
  if (!(virtual in VIRTUAL_ES)) throw new Error(`The machine's "${virtual}" has no Spanish in deploy/load/document.mjs`)
  return VIRTUAL_ES[virtual]
}

// --- the charts -----------------------------------------------------------------------------------------------------------

const CHART = {
  steps() {
    const steps = stepsOf('load')
    return lines({
      title: t('How long a transfer took, step by step', 'Cuánto tardó una transferencia, escalón por escalón'),
      about: t(
        'Milliseconds, on a logarithmic scale: the median, and what 95 and 99 of each 100 took at most',
        'Milisegundos, en escala logarítmica: la mediana, y lo que tardaron como máximo 95 y 99 de cada 100',
      ),
      x: { domain: [0, rateOf(last(steps))], ticks: [0, ...steps.map(rateOf)], name: t('requests a second', 'solicitudes por segundo') },
      y: { domain: [1, 1000], log: true, name: 'ms' },
      series: ['p99', 'p95', 'p50'].map((name) => ({ name, points: steps.map((figures) => [rateOf(figures), figures.operations.transfer[name]]) })),
      limit: { y: 500, name: t('the objective: 99 % within half a second', 'el objetivo: el 99 % en menos de medio segundo') },
    })
  },

  wal() {
    const steps = stepsOf('load')
    return columns({
      title: t("The time the database's log was on its way to the disk", 'El tiempo en que el registro de la base de datos iba camino al disco'),
      about: t(
        'One trip at a time: how many there were in a second, by how long each took',
        'Un viaje a la vez: cuántos hubo en un segundo, por lo que tardó cada uno',
      ),
      names: steps.map((figures) => `${rateOf(figures)} ${t('a second', 'por segundo')}`),
      series: [{ name: t('time', 'tiempo'), values: steps.map(walShare) }],
      y: { domain: [0, 100], name: t('% of the time', '% del tiempo') },
    })
  },

  backlog() {
    const steps = stepsOf('load')
    const waited = (figures) => [rateOf(figures), Math.max(1, figures.backlogMax['movements-projection'])]
    return lines({
      title: t('The events that waited for the consumer that writes the movements', 'Los eventos que esperaron al consumidor que escribe los movimientos'),
      about: t('The most that were seen waiting at each step, on a logarithmic scale', 'El máximo que se vio esperando en cada escalón, en escala logarítmica'),
      x: { domain: [0, rateOf(last(steps))], ticks: [0, ...steps.map(rateOf)], name: t('requests a second', 'solicitudes por segundo') },
      y: { domain: [1, 1000], log: true, name: t('events', 'eventos') },
      series: [
        { name: t('now', 'ahora'), points: steps.map(waited) },
        { name: t('before the changes', 'antes de los cambios'), points: stepsOf('before').map(waited) },
      ],
      limit: { y: 100, name: t('the objective: fewer than a hundred', 'el objetivo: menos de cien') },
    })
  },

  spike() {
    const { series, window, settings } = kept('load/spike')
    const [rate, peak] = [rateOf({ settings }), rateOf({ settings }) * Number(/LOAD_PEAK=(\d+)/.exec(settings)[1])]
    return timeline({
      title: t('The spike, second by second', 'El pico, segundo a segundo'),
      about: t(`From ${rate} requests a second to ${peak}, and back`, `De ${rate} solicitudes por segundo a ${peak}, y de vuelta`),
      seconds: window.seconds,
      plots: [
        {
          name: t('operations that move money, answered each second', 'operaciones que mueven dinero, respondidas cada segundo'),
          series: [{ name: t('answered', 'respondidas'), points: series.money.map((row) => [row[0], row[1]]) }],
        },
        { name: t('their p99: ms', 'su p99: ms'), series: [{ name: 'p99', points: series.money.map((row) => [row[0], row[4]]), color: 2 }] },
      ],
    })
  },

  accounts() {
    const { scenarios } = kept('load/accounts')
    return columns({
      title: t('The same transfers, over spread accounts and over hot ones', 'Las mismas transferencias, sobre cuentas repartidas y de alta concurrencia'),
      about: t('Milliseconds, on a logarithmic scale', 'Milisegundos, en escala logarítmica'),
      names: Object.values(ACCOUNTS).map(([name]) => said(name)),
      series: ['p50', 'p95', 'p99'].map((name) => ({ name, values: Object.keys(ACCOUNTS).map((kind) => scenarios[kind][name]) })),
      y: { domain: [1, 1000], log: true, name: 'ms' },
    })
  },

  memory() {
    const step = keptStep()
    return rows({
      title: t(`What each container took of its memory, at ${rateOf(step)} requests a second`, `Lo que cada contenedor tomó de su memoria, a ${rateOf(step)} solicitudes por segundo`),
      about: t(
        'Of its own: without the files it read, which the kernel keeps while there is room',
        'La propia: sin los archivos que leyó, que el kernel guarda mientras hay espacio',
      ),
      items: Object.entries(SERVICES).map(([name, says]) => {
        const { own, limit } = container(step, name).memoryMiB
        return { name: said(says), value: Math.round((own / limit) * 100), says: `${number(own)} ${t('of', 'de')} ${mib(limit)}` }
      }),
      domain: [0, 100],
      unit: t('% of its limit', '% de su límite'),
    })
  },

  benchmarks() {
    return rows({
      title: t('One call of each step of the core', 'Una llamada de cada paso del núcleo'),
      about: t('Microseconds, on a logarithmic scale', 'Microsegundos, en escala logarítmica'),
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
      title: t(`The experiment ${name}, second by second`, `El experimento ${name}, segundo a segundo`),
      about: `${rate} ${t('requests a second', 'solicitudes por segundo')}`,
      seconds: series.money.length,
      plots: [
        {
          name: t('operations that move money', 'operaciones que mueven dinero'),
          series: [
            { name: t('answered', 'respondidas'), points: column(1) },
            { name: t('failed, and tried again', 'fallidas, e intentadas otra vez'), points: column(2) },
          ],
        },
        {
          name: t("the longest wait of that second's events, until they were applied: s", 'la espera más larga de los eventos de ese segundo, hasta aplicarse: s'),
          series: [{ name: t('wait', 'espera'), points: column(3), color: 3 }],
          height: 80,
        },
      ],
      marks: [
        { x: (fault - began) / 1000, name: t('the fault', 'la falla') },
        ...(released === undefined ? [] : [{ x: (released - began) / 1000, name: t('its end', 'su fin') }]),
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
      try {
        return `<!-- figures: ${name} -->\n\n${TABLES[name]()}\n\n<!-- end figures -->`
      } catch (failure) {
        wrong(`the table ${name}: ${failure.message}`)
        return whole
      }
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
  const count = { documents: 0, charts: 0 }
  for (const [language, { documents, charts }] of Object.entries(LANGUAGES)) {
    speaking = language
    speak(language)
    // A Spanish document is written once it is translated; its charts, once the page that shows them is.
    for (const file of documents.filter((one) => language === 'en' || existsSync(one))) {
      const source = readFileSync(file, 'utf8')
      const result = filled(source, (problem) => problems.push(`${file}: ${problem}`))
      if (language === 'en') for (const own of ownNumbers(result)) problems.push(`${file} says "${own}", which is neither from the data nor given`)
      count.documents++
      if (result === source) continue
      if (check) problems.push(`${file} does not say what the data give (make figures)`)
      else writeFileSync(file, result)
    }
    if (language !== 'en' && !existsSync(documents[0])) continue
    mkdirSync(charts, { recursive: true })
    for (const [name, draw] of Object.entries(CHART)) {
      const file = `${charts}/${name}.svg`
      let drawn
      try {
        drawn = draw()
      } catch (failure) {
        problems.push(`${file}: ${failure.message}`)
        continue
      }
      count.charts++
      if (existsSync(file) && readFileSync(file, 'utf8') === drawn) continue
      if (check) problems.push(`${file} is not what the data give (make figures)`)
      else writeFileSync(file, drawn)
    }
    for (const file of readdirSync(charts)) if (!(file.replace('.svg', '') in CHART)) problems.push(`${charts}/${file} is a chart that nothing draws`)
  }
  for (const problem of problems) console.error(problem)
  if (problems.length > 0) process.exit(1)
  console.log(`${count.documents} documents and ${count.charts} charts say what the data give`)
} else {
  console.error('usage: node deploy/load/document.mjs [--check | keep <set> <folder>...]')
  process.exit(2)
}
