// The diagrams of the documents (ADR 273). Plain Node, no package, from the repository's root. Its standard input is what
// `docker compose config --format json` says of compose.yaml (deploy/docs/diagrams.sh).
//   node deploy/docs/diagrams.mjs           writes the diagrams that come from the code, each between its marks;
//   node deploy/docs/diagrams.mjs --check   writes nothing, and fails when one is not what the code gives today, or when one drawn
//                                           by hand uses a name that is not where it says it comes from.
// In a document, <!-- diagram: modules --> ... <!-- /diagram --> is one that comes from the code. Any other has right above it
// <!-- names: ... -->: a line for each file, or folder, and the names of the diagram that are in it.
import { existsSync, readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs'
import { diagrams, documents, files, languageOf, read, report } from './documents.mjs'

const unique = (list) => [...new Set(list)]
const all = (text, pattern) => [...text.matchAll(pattern)]

// --- the pieces that are deployed, and who talks to whom: compose.yaml and the panel's web server ----------------------------

const PIECES = {
  web: ['web', 'the panel, in React'],
  api: ['ledger-api', 'the HTTP API, and the relay of the events'],
  worker: ['ledger-worker', 'the event consumers, and the scheduled work'],
  simulator: ['rail-simulator', 'a payment rail and a bank, both simulated'],
  postgres: ['PostgreSQL'],
  kafka: ['Kafka'],
}

// Which lines there are, compose.yaml says; how each is drawn and what it says is written here, for all of them and no other.
const LINES = {
  'web>api': ['web -->', 'HTTP', 'api'],
  'web>simulator': ['web -->', "the simulator's controls", 'simulator'],
  'api>simulator': ['api <-->', 'payment messages, signed', 'simulator'],
  'simulator>api': ['api <-->', 'payment messages, signed', 'simulator'],
  'worker>simulator': ['simulator <-->', 'bank files, settlement files', 'worker'],
  'api>kafka': ['api -->', 'the events, relayed', 'kafka'],
  'worker>kafka': ['kafka -->', 'the events', 'worker'],
  'api>postgres': ['api -->', 'entries, with their events', 'postgres'],
  'worker>postgres': ['worker -->', "each event's effect, and entries of its own", 'postgres'],
  'simulator>postgres': ['simulator -->', 'schemas of its own', 'postgres'],
}

// An address that a service hands to another, which is the one that calls it.
const HANDED = { LEDGER_PAYMENTS_RAIL_INBOUNDURL: 'simulator' }

// What the diagrams say, in the Spanish documents (ADR 282): the names of the code stay as they are.
const SPANISH = {
  'the panel, in React': 'el panel, en React',
  'the HTTP API, and the relay of the events': 'la API HTTP, y el publicador de los eventos',
  'the event consumers, and the scheduled work': 'los consumidores de eventos, y el trabajo programado',
  'a payment rail and a bank, both simulated': 'un riel de pagos y un banco, los dos simulados',
  "the simulator's controls": 'los controles del simulador',
  'payment messages, signed': 'mensajes de pago, firmados',
  'bank files, settlement files': 'archivos del banco, archivos de liquidación',
  'the events, relayed': 'los eventos, publicados',
  'the events': 'los eventos',
  'entries, with their events': 'asientos, con sus eventos',
  "each event's effect, and entries of its own": 'el efecto de cada evento, y asientos propios',
  'schemas of its own': 'esquemas propios',
  'The module that writes the event': 'El módulo que escribe el evento',
  'The topic of Kafka': 'El tópico de Kafka',
  'The consumer, in ledger-worker': 'El consumidor, en ledger-worker',
  partitions: 'particiones',
}

/** What a diagram says, in a language. */
const say = (words, language) => (language === 'es' ? (SPANISH[words] ?? words) : words)

function pieces(root, { services }, language = 'en') {
  const stack = Object.entries(services).filter(([, service]) => service.profiles === undefined)
  const waited = stack.flatMap(([, { depends_on: before = {} }]) => Object.entries(before))
  const jobs = waited.filter(([, { condition }]) => condition === 'service_completed_successfully').map(([name]) => name)
  const names = stack.map(([name]) => name).filter((name) => !jobs.includes(name))
  for (const name of unique([...names, ...Object.keys(PIECES)])) {
    if (!names.includes(name)) throw new Error(`the diagram of the pieces has ${name}, which compose.yaml's stack has not`)
    if (!(name in PIECES)) throw new Error(`compose.yaml's stack has ${name}, which the diagram of the pieces has not`)
  }
  const said = stack.flatMap(([name, { environment = {} }]) =>
    Object.entries(environment).map(([variable, value]) => [HANDED[variable] ?? name, String(value)]),
  )
  for (const file of files(root, 'web/nginx/conf.d', '.conf')) said.push(['web', read(root, file)])
  const lines = said.flatMap(([from, text]) =>
    all(text, /(?:^|\/\/)([a-z]+):\d+/g)
      .map(([, to]) => to)
      .filter((to) => names.includes(from) && names.includes(to) && to !== from)
      .map((to) => `${from}>${to}`),
  )
  for (const line of unique([...lines, ...Object.keys(LINES)])) {
    if (!lines.includes(line)) throw new Error(`the diagram of the pieces draws ${line}, and no setting of compose.yaml says so`)
    if (!(line in LINES)) throw new Error(`compose.yaml says ${line}, and the diagram of the pieces does not know what for`)
  }
  for (const [name, [title]] of Object.entries(PIECES)) {
    const service = services[name].build?.args?.SERVICE
    if (service !== undefined && service !== title) throw new Error(`compose.yaml's ${name} is ${service}, not ${title}`)
  }
  const shape = { postgres: ['[("', '")]'], kafka: ['[["', '"]]'] }
  return [
    'flowchart TB',
    ...Object.entries(PIECES).map(
      ([name, words]) => `  ${name}${(shape[name] ?? ['["', '"]']).join(words.map((one) => say(one, language)).join('<br/>'))}`,
    ),
    ...unique(Object.values(LINES).map(([from, says, to]) => `  ${from}|"${say(says, language)}"| ${to}`)),
  ].join('\n')
}

// --- the modules, and which uses which: the poms ----------------------------------------------------------------------------

const FOLDERS = { services: 'backend/services', domain: 'backend/domain' }

function modules(root) {
  const [, listed] = /<modules>([^]*?)<\/modules>/.exec(read(root, 'backend/pom.xml'))
  const paths = all(listed, /<module>([^<]+)<\/module>/g).map(([, path]) => path)
  const names = paths.map((path) => path.split('/').pop())
  const uses = {}
  paths.forEach((path, index) => {
    const named = all(read(root, `backend/${path}/pom.xml`), /<artifactId>([^<]+)<\/artifactId>/g).map(([, name]) => name)
    uses[names[index]] = unique(named).filter((name) => names.includes(name) && name !== names[index])
  })
  // What a module reaches through the ones it uses; a line that others already imply is not drawn.
  const reached = (name) => unique(uses[name].flatMap((other) => [other, ...reached(other)]))
  const drawn = (name) => uses[name].filter((other) => !uses[name].some((one) => one !== other && reached(one).includes(other)))
  const inside = (folder) => names.filter((_, index) => paths[index].startsWith(`${folder}/`))
  return [
    'flowchart TB',
    ...Object.entries(FOLDERS).flatMap(([folder, says]) => [
      `  subgraph ${folder} ["${says}"]`,
      ...inside(folder).map((name) => `    ${name}`),
      '  end',
    ]),
    ...names.flatMap((name) => drawn(name).map((other) => `  ${name} --> ${other}`)),
  ].join('\n')
}

// --- the topics, who writes their events and who reads them: the catalogue, the outbox's callers and the worker ----------------

const CATALOGUE = 'backend/common/src/main/java/com/iamcesarcuellar/ledger/common/events/EventCatalog.java'
const CONSUMERS = 'backend/services/ledger-worker/src/main/java/com/iamcesarcuellar/ledger/worker/events/WorkerEventsConfiguration.java'

function catalogue(root) {
  const text = read(root, CATALOGUE)
  const topics = all(text, /Topic (\w+) = new Topic\("([\w.]+)", (\d+)\)/g).map(([, id, name, partitions]) => ({ id, name, partitions }))
  const types = all(text, /EventType (\w+) =\s+new EventType\("([\w.]+)", \d+, (\w+),/g).map(([, id, name, topic]) => ({ id, name, topic }))
  const there = (made) => all(text, new RegExp(`new ${made}\\(`, 'g')).length
  if (topics.length !== there('Topic') || types.length !== there('EventType')) throw new Error(`a topic or an event of ${CATALOGUE} was not read`)
  return { topics, types }
}

function topics(root, language = 'en') {
  const { topics: every, types } = catalogue(root)
  const java = files(root, 'backend', '.java')
  // Whoever calls the outbox writes the events of the types it names.
  const writers = java
    .filter((file) => file.startsWith('backend/domain/') && file.includes('/src/main/'))
    .map((file) => ({ module: file.split('/')[2], text: read(root, file) }))
    .filter(({ text }) => text.includes('.common.events.Outbox;'))
    .flatMap(({ module, text }) => all(text, /EventCatalog\.(\w+)/g).map(([, id]) => ({ module, type: types.find((one) => one.id === id) })))
    .filter(({ type }) => type !== undefined)
  for (const type of types) {
    if (!writers.some((one) => one.type === type)) throw new Error(`no module writes the event ${type.name}`)
  }
  const worker = read(root, CONSUMERS)
  const readers = all(worker, /new ConsumerDefinition\(\s*([\w."-]+),\s*List\.of\(([^;{]+?)\),\s*new /g).map(([, name, list]) => {
    const [owner] = name.split('.')
    const file = java.find((one) => one.endsWith(`/${owner}.java`))
    const said = name.startsWith('"') ? name.slice(1, -1) : /CONSUMER = "([\w-]+)"/.exec(read(root, file))[1]
    return { name: said, topics: all(list, /EventCatalog\.(\w+)\.name/g).map(([, id]) => id) }
  })
  if (readers.length !== all(worker, /new ConsumerDefinition\(/g).length) throw new Error(`a consumer of ${CONSUMERS} was not read`)
  return [
    'flowchart LR',
    `  subgraph writers ["${say('The module that writes the event', language)}"]`,
    ...unique(writers.map(({ module }) => module)).map((module) => `    ${module}`),
    '  end',
    `  subgraph kafka ["${say('The topic of Kafka', language)}"]`,
    ...every.map(({ id, name, partitions }) => `    ${id}[["${name}<br/>${partitions} ${say('partitions', language)}"]]`),
    '  end',
    `  subgraph readers ["${say('The consumer, in ledger-worker', language)}"]`,
    ...readers.map(({ name }) => `    ${name}`),
    '  end',
    ...unique(writers.map(({ module, type }) => `  ${module} --> ${type.topic}`)),
    ...readers.flatMap(({ name, topics: taken }) => taken.map((id) => `  ${id} --> ${name}`)),
  ].join('\n')
}

// --- the states of a payment and of a payout: the triggers of the database that let each step happen ----------------------------

/** The version of a migration, as numbers: V040_2__grants.sql is 40 and 2. */
const version = (file) => /V(\d+)(?:_(\d+))?__/.exec(file).slice(1).map((part) => Number(part ?? 0))

function states(root, rule, fact) {
  const migrations = files(root, 'backend', '.sql').filter((file) => file.includes('/src/main/resources/db/migration/'))
  migrations.sort((one, other) => version(one)[0] - version(other)[0] || version(one)[1] - version(other)[1])
  const written = migrations.flatMap((file) => read(root, file).split(/^CREATE /m)).filter((statement) => statement.includes(`FUNCTION ${rule}()`) && statement.includes('RETURNS trigger'))
  const body = written.at(-1)
  const either = (one, list) => (one === undefined ? all(list, /'(\w+)'/g).map(([, state]) => state) : [one])
  const steps = all(body, /OLD\.status (?:= '(\w+)'|IN \(([^)]+)\)) AND NEW\.status (?:= '(\w+)'|IN \(([^)]+)\))/g)
  if (steps.length !== all(body, /OLD\.status (?:=|IN) /g).length) throw new Error(`a step of ${rule} was not read`)
  const moves = steps.flatMap(([, from, fromList, to, toList]) =>
    either(from, fromList).flatMap((one) => either(to, toList).map((other) => [one, other])),
  )
  const born = /NEW\.status <> '(\w+)'/.exec(body)[1]
  const told = catalogue(root).types.map(({ name }) => name)
  const event = (state) => (told.includes(`${fact}.${state}`) ? `: ${fact}.${state}` : '')
  const last = unique(moves.map(([, to]) => to)).filter((state) => !moves.some(([from]) => from === state))
  return [
    'stateDiagram-v2',
    `  [*] --> ${born}${event(born)}`,
    ...moves.map(([from, to]) => `  ${from} --> ${to}${event(to)}`),
    ...last.map((state) => `  ${state} --> [*]`),
  ].join('\n')
}

// --- the documents ----------------------------------------------------------------------------------------------------------

const START = /^<!-- diagram: ([a-z-]+) -->$/
const END = '<!-- /diagram -->'

/** A document with each diagram that comes from the code as the code gives it. */
function written(document, text, drawn) {
  const lines = []
  let open = null
  for (const line of text.split('\n')) {
    const name = START.exec(line)?.[1]
    if (open !== null && name !== undefined) throw new Error(`${document}: the diagram ${open} has no end`)
    if (open !== null && line !== END) continue
    open = null
    lines.push(line)
    if (name === undefined) continue
    if (!(name in drawn)) throw new Error(`${document}: no diagram of the code is called ${name}`)
    lines.push('', '```mermaid', drawn[name], '```', '')
    open = name
  }
  if (open !== null) throw new Error(`${document}: the diagram ${open} has no end`)
  return lines.join('\n')
}

// What looks like a name of the code in a diagram: two words joined by a hyphen, a point, a slash or an underscore, a path, or an
// account's number.
const NAME = /\/?[\w{}]+(?:[-./][\w{}]+)+|\b[A-Za-z]+_\w+|\b\d{4}\b/g
const literal = (name) => name.replace(/[^\w]/g, '\\$&')
const holds = (text, name) => new RegExp(`(?<![\\w-])${literal(name)}(?![\\w-])`).test(text)

/** What is wrong with the names of a diagram drawn by hand. */
function misnamed(root, { text, above }) {
  if (!above.startsWith('names:')) return ['a diagram drawn by hand, without the names it uses right above it (<!-- names: ... -->)']
  const findings = []
  const listed = []
  for (const line of above.slice('names:'.length).split('\n').filter((one) => one.trim() !== '')) {
    const [file, names] = line.split(': ')
    if (names === undefined || !existsSync(`${root}/${file}`)) {
      findings.push(`the names of a diagram come from ${file}, which is not there`)
      continue
    }
    const there = statSync(`${root}/${file}`).isDirectory() ? readdirSync(`${root}/${file}`).join('\n') : read(root, file)
    for (const name of names.split(',').map((one) => one.trim())) {
      listed.push(name)
      if (!holds(there, name)) findings.push(`a diagram says ${name}, which ${file} has not`)
      if (!holds(text, name)) findings.push(`a diagram does not say ${name}, which is among its names`)
    }
  }
  // Its first line is the kind of diagram it is.
  const said = text.slice(text.indexOf('\n') + 1)
  const used = unique((said.match(NAME) ?? []).filter((name) => !name.includes('br/')))
  return [...findings, ...used.filter((name) => !listed.includes(name)).map((name) => `a diagram says ${name}, and not where it comes from`)]
}

/** Every finding about the diagrams of a copy of the repository, and those that come from its code, unless one cannot be drawn. */
export function findings(root, compose) {
  const found = []
  // Each diagram in each language: a document has them in its own (ADR 282).
  const drawn = { en: {}, es: {} }
  const sources = {
    pieces: (language) => pieces(root, compose, language),
    modules: () => modules(root),
    topics: (language) => topics(root, language),
    'payment-states': () => states(root, 'payments.move_payment_once', 'payment'),
    'payout-states': () => states(root, 'payouts.move_payout_once', 'payout'),
  }
  for (const [name, draw] of Object.entries(sources)) {
    try {
      for (const language of Object.keys(drawn)) drawn[language][name] = draw(language)
    } catch (failure) {
      return { found: [`the diagram ${name} cannot be drawn from the code: ${failure.message}`], drawn: null }
    }
  }
  const placed = []
  for (const document of documents(root)) {
    const text = read(root, document)
    const theirs = drawn[languageOf(document)]
    try {
      if (written(document, text, theirs) !== text) found.push(`${document}: a diagram is not what the code gives today (make diagrams writes it)`)
    } catch (failure) {
      found.push(failure.message)
    }
    for (const diagram of diagrams(text)) {
      const name = START.exec(`<!-- ${diagram.above} -->`)?.[1]
      if (name === undefined) found.push(...misnamed(root, diagram).map((finding) => `${document}:${diagram.line}: ${finding}`))
      else {
        placed.push(name)
        if (diagram.text !== theirs[name]) found.push(`${document}:${diagram.line}: the diagram ${name} is not what the code gives`)
      }
    }
  }
  for (const name of Object.keys(sources)) if (!placed.includes(name)) found.push(`no document has the diagram ${name}`)
  for (const file of files(root, '.', '.md').filter((one) => !documents(root).includes(one))) {
    if (diagrams(read(root, file)).length > 0) found.push(`${file}: a diagram outside the front page and docs, where nothing checks it`)
  }
  return { found, drawn }
}

if (import.meta.main) {
  const compose = JSON.parse(readFileSync(0, 'utf8'))
  const { found, drawn } = findings('.', compose)
  if (drawn === null || process.argv.includes('--check')) {
    report('every diagram that comes from the code is what the code gives, and every name of the others is in it', found)
  } else {
    for (const document of documents('.')) {
      const text = read('.', document)
      const now = written(document, text, drawn[languageOf(document)])
      if (now === text) continue
      writeFileSync(document, now)
      console.log(`${document}: its diagrams are written`)
    }
  }
}
