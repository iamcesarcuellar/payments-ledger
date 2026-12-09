// The lists of the documents that come from the code (ADR 278). Plain Node, no package, from the repository's root. Its standard
// input is what `docker compose --profile '*' config --format json` says of compose.yaml (deploy/docs/reference.sh).
//   node deploy/docs/reference.mjs           writes every list that comes from the code, each between its marks, keeping in each
//                                            row what is written by hand, and the words of make help in docs/commands.md;
//   node deploy/docs/reference.mjs --check   writes nothing, and fails when a list is not what the code gives today, when a row
//                                            lacks what is written by hand, or when a document names a command that is not one.
// In a document, <!-- list: configuration --> ... <!-- /list --> is one list: a table whose first cell names what its row is
// about. The lists:
//   configuration  every environment variable that a service of the product reads: who reads it, the setting it gives, its
//                  default and who sets it (compose.yaml, the rehearsal of the alerts' rehearsal.env, the chart and the
//                  images); what it governs is written by hand (docs/operations/configuration.md);
//   jobs           every job that a scheduler runs: where, how often and the setting of its interval; what it does and what
//                  happens when it fails are written by hand (docs/operations/jobs.md);
//   permissions    every permission: what it allows, the roles that have it, and whether a token may (docs/api/README.md);
//   problems       every problem type the code answers: its status and its title, as the API answers them and the panel
//                  shows them in each language; what it means is written by hand (docs/api/problems.md).
// And what is checked, not written: every command of make help is in a row of docs/commands.md, once, with the words make
// help gives it; every topic and every type of event of the catalogue is in docs/events/README.md, with its version and its
// topic; every dashboard is in docs/operations/observability.md; and a chain of links leads from docs/README.md to every
// document of the repository.
import { existsSync, readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs'
import { documents, files, read, report } from './documents.mjs'
import { problemsInCode } from './problems.mjs'

const unique = (list) => [...new Set(list)]
const all = (text, pattern) => [...text.matchAll(pattern)]
const code = (text) => `\`${text}\``
/** A document's text, or nothing when it is not there yet. */
const held = (root, file) => (existsSync(`${root}/${file}`) ? read(root, file) : '')

// --- tables between marks -----------------------------------------------------------------------------------------------

const MARKS = /<!-- list: ([a-z-]+) -->\n(?:([\s\S]*?)\n)?<!-- \/list -->/g

/** The cells of a row of a table. */
const cellsOf = (row) =>
  row
    .trim()
    .replace(/^\|/, '')
    .replace(/\|$/, '')
    .split(/(?<!\\)\|/)
    .map((cell) => cell.trim())

/** The name a first cell is about: its first code span, or the cell itself. */
const nameIn = (cell) => /`([^`]+)`/.exec(cell)?.[1] ?? cell

const table = (header, rows) => {
  const line = (cells) => `| ${cells.join(' | ')} |`
  return [line(header), line(header.map(() => '---')), ...rows.map(line)].join('\n')
}

/** What is between the marks of a list in a document, or nothing. */
function listIn(text, name) {
  const found = all(text, MARKS).find(([, list]) => list === name)
  return found === undefined ? null : (found[2] ?? '')
}

/** The rows of a list, by the name in their first cell: what a person wrote in them is kept. */
function rowsOf(body) {
  const rows = new Map()
  for (const line of (body ?? '').split('\n').slice(2)) if (line.startsWith('|')) rows.set(nameIn(cellsOf(line)[0]), cellsOf(line))
  return rows
}

/** The document with a list written between its marks. */
function placed(text, name, body) {
  if (listIn(text, name) === null) throw new Error(`it has no marks of the list ${name}`)
  return text.replace(MARKS, (whole, list) => (list === name ? `<!-- list: ${name} -->\n${body}\n<!-- /list -->` : whole))
}

/** The rows of the tables of a section of a document, from its heading to the next of its level. */
function sectionRows(text, heading) {
  const lines = text.split('\n')
  const start = lines.findIndex((line) => line === heading)
  if (start < 0) return null
  const level = heading.split(' ')[0]
  const end = lines.findIndex((line, at) => at > start && (line.startsWith(`${level} `) || (line.startsWith('#') && line.split(' ')[0].length < level.length)))
  return lines
    .slice(start, end < 0 ? undefined : end)
    .filter((line) => line.startsWith('|') && !/^\|\s*-/.test(line))
    .map(cellsOf)
}

// --- what the Java code says ----------------------------------------------------------------------------------------------

const javaFiles = (root) => files(root, 'backend', '.java').filter((file) => file.includes('/src/main/java/'))

/** The text of a parenthesis that opens at an index, without its parentheses. */
function inside(text, open) {
  let depth = 0
  for (let at = open; at < text.length; at += 1) {
    if (text[at] === '(') depth += 1
    if (text[at] === ')' && --depth === 0) return text.slice(open + 1, at)
  }
  throw new Error('a parenthesis that never closes')
}

/** A list split at its commas, those inside parentheses, angle brackets and quotes apart. */
function commas(text) {
  const parts = []
  let depth = 0
  let quoted = false
  let start = 0
  for (let at = 0; at < text.length; at += 1) {
    const char = text[at]
    if (char === '"' && text[at - 1] !== '\\') quoted = !quoted
    if (quoted) continue
    if ('(<'.includes(char)) depth += 1
    if (')>'.includes(char)) depth -= 1
    if (char === ',' && depth === 0) {
      parts.push(text.slice(start, at))
      start = at + 1
    }
  }
  return [...parts, text.slice(start)].map((part) => part.trim()).filter(Boolean)
}

const kebab = (name) => name.replace(/[A-Z]/g, (letter) => `-${letter.toLowerCase()}`)

/** A Java expression of a default, as a person writes it in a setting. */
function shown(expression, constants) {
  const value = expression.trim()
  const string = /^"((?:[^"\\]|\\.)*)"$/.exec(value)
  if (string) return string[1]
  if (/^-?[\d_]+[Ll]?$/.test(value)) return value.replace(/[_Ll]/g, '')
  const duration = /^Duration\.of(Millis|Seconds|Minutes|Hours|Days)\((\d+)\)$/.exec(value)
  if (duration) return `${duration[2]}${{ Millis: 'ms', Seconds: 's', Minutes: 'm', Hours: 'h', Days: 'd' }[duration[1]]}`
  const list = /^List\.of\(([\s\S]*)\)$/.exec(value)
  if (list) return commas(list[1]).map((item) => shown(item, constants)).join(',') || '(empty)'
  if (/^[A-Z][A-Z0-9_]*$/.test(value) && constants.has(value)) return shown(constants.get(value), constants)
  return value
}

/** Every setting the Java code gives a default to: in a ${name:default} of an annotation, or in a class of settings. */
function javaSettings(root) {
  const settings = new Map()
  const known = (key, value, where, file) => {
    if (!settings.has(key)) settings.set(key, { value, where, files: new Set() })
    settings.get(key).files.add(file)
  }
  for (const file of javaFiles(root)) {
    const text = read(root, file)
    const where = file.split('/').pop().replace('.java', '')
    for (const [, key, value] of all(text, /"\$\{([a-z][a-z0-9.-]*)(?::([^}"]*))?\}"/g)) known(key, value ?? null, where, file)
    const constants = new Map(all(text, /\b([A-Z][A-Z0-9_]*) = ([^;]+);/g).map(([, name, value]) => [name, value]))
    const records = new Map(all(text, /\brecord (\w+)\s*\(/g).map((found) => [found[1], inside(text, found.index + found[0].length - 1)]))
    const defaults = new Map(
      all(text, /\b(\w+) = \1 == null(?: \|\| [^?]+)?\s*\?\s*((?:"(?:[^"\\]|\\.)*"|[^:;"])+?)\s*:/g).map(([, name, value]) => [name, value]),
    )
    const walk = (prefix, record) => {
      for (const component of commas(records.get(record) ?? '')) {
        const [, annotation, type, name] = /^((?:@\w+(?:\([^)]*\))?\s+)*)([\w.<>?, [\]]+?)\s+(\w+)$/.exec(component) ?? []
        if (name === undefined) continue
        const key = `${prefix}.${kebab(name)}`
        if (records.has(type)) walk(key, type)
        const given = /@DefaultValue\("([^"]*)"\)/.exec(annotation)?.[1]
        if (given !== undefined) known(key, given, where, file)
        else if (defaults.has(name)) known(key, shown(defaults.get(name), constants), where, file)
        else known(key, null, where, file)
      }
    }
    for (const [, prefix, record] of all(text, /@ConfigurationProperties\("([^"]+)"\)\s*(?:public\s+)?record (\w+)/g)) walk(prefix, record)
  }
  return settings
}

// --- the settings files of the services -----------------------------------------------------------------------------------

/** The keys of a YAML file of settings, as dotted paths, with their values and lines; lists are passed over. */
function flattened(text) {
  const keys = []
  const path = []
  text.split('\n').forEach((raw, index) => {
    const line = raw.replace(/\s+#.*$/, '')
    const found = /^(\s*)("[^"]*"|[^\s:#-][^:]*):(?:\s+(.+))?$/.exec(line)
    if (!found) return
    const indent = found[1].length
    while (path.length && path.at(-1).indent >= indent) path.pop()
    const key = found[2].replace(/^"|"$/g, '')
    const value = found[3]?.replace(/^"(.*)"$/, '$1')
    if (value === undefined) {
      path.push({ indent, key })
      return
    }
    keys.push({ key: [...path.map((part) => part.key), key].join('.'), value, line: index + 1 })
    // A value may read another setting with a default of its own, as ${ledger.environment:unnamed}: that setting is read too.
    for (const [, other, fallback] of all(value, /\$\{([a-z][a-z0-9.-]*):([^${}]*)\}/g)) keys.push({ key: other, value: fallback, line: index + 1 })
  })
  return keys
}

const PLACEHOLDER = /\$\{([A-Z][A-Z0-9_]*)(?::((?:\$\{[^}]*\}|[^}])*))?\}/g

/** The settings files of the services, each with the services that read it: its own, and the files it imports. */
function settingsFiles(root) {
  const found = []
  const imported = new Map()
  for (const service of readdirSync(`${root}/backend/services`).sort()) {
    const file = `backend/services/${service}/src/main/resources/application.yaml`
    if (!existsSync(`${root}/${file}`)) continue
    const text = read(root, file)
    found.push({ file, readers: [service], keys: flattened(text) })
    for (const [, name] of all(text, /import: classpath:([\w.-]+)/g)) imported.set(name, [...(imported.get(name) ?? []), service])
  }
  for (const [name, readers] of imported) {
    const file = files(root, 'backend', name).find((one) => one.endsWith(`/src/main/resources/${name}`))
    if (file === undefined) throw new Error(`no settings file ${name}, which an application.yaml imports`)
    found.push({ file, readers, keys: flattened(read(root, file)) })
  }
  return found
}

// --- configuration ----------------------------------------------------------------------------------------------------------

const READERS = ['ledger-api', 'ledger-worker', 'rail-simulator', 'ledger migrations', 'rail migrations']
// Read by the runtime, not by the code: a service reads it when whoever runs it gives it.
const RUNTIME = ['TZ']
// Set by what runs the container, whoever that is.
const SET_BY_RUNTIME = { HOSTNAME: 'container runtime' }
const SECRET = /(PASSWORD|SECRET|SECRETS_KEYS|TOKEN)$/
// A class of the shared module that reads the environment itself, and the service whose container runs it: the worker's
// operations, which make runs inside the worker's container (Makefile, WORKER_JAVA).
const SHARED_READERS = { 'common/container/WorkerOperation.java': ['ledger-worker'] }

/** Who reads what a Java class reads from the environment, by where it is. */
function javaReaders(file) {
  const service = /^backend\/services\/([^/]+)\//.exec(file)?.[1]
  if (service !== undefined && file.includes('/migrations/')) return [service === 'ledger-api' ? 'ledger migrations' : 'rail migrations']
  if (service !== undefined) return [service]
  const shared = Object.entries(SHARED_READERS).find(([ending]) => file.endsWith(ending))
  if (shared === undefined) throw new Error(`${file} reads the environment: say in reference.mjs which service runs it`)
  return shared[1]
}

/** Who reads the environment of a service of compose.yaml, and as what compose runs it. */
function composeReader(name, service) {
  const image = service.image ?? (service.build ? `payments-ledger-${name}` : '')
  const run = [service.entrypoint, service.command].flat().filter(Boolean).join(' ')
  if (/LedgerMigrations/.test(run)) return 'ledger migrations'
  if (/RailMigrations/.test(run)) return 'rail migrations'
  const which = /^payments-ledger-(api|worker|simulator)(?::|$)/.exec(image)?.[1]
  if (which === undefined && ['api', 'worker', 'simulator'].includes(name)) return { api: 'ledger-api', worker: 'ledger-worker', simulator: 'rail-simulator' }[name]
  return which === undefined ? null : { api: 'ledger-api', worker: 'ledger-worker', simulator: 'rail-simulator' }[which]
}

/** Which stack of compose.yaml a service belongs to: the local one, or the stack under test. */
const setBy = (service) => {
  const profiles = service.profiles ?? []
  if (profiles.length === 0) return 'local stack'
  return profiles.includes('stack') ? 'stack under test' : null
}

// What make test-alerts adds to the settings of the stack under test's Java services, for the rehearsal of the alerts (ADR
// 213): compose.yaml reads it into each service that names its x-stack-settings, and only when that command says so.
const REHEARSAL = 'deploy/observability/rehearsal.env'

/** The variables of the rehearsal of the alerts, each with the services of compose.yaml that take it. */
function rehearsalVariables(root, compose) {
  const takers = []
  let service = null
  let inServices = false
  for (const line of read(root, 'compose.yaml').split('\n')) {
    if (/^\S/.test(line)) inServices = line.startsWith('services:')
    else if (inServices && /^ {2}[a-z][a-z0-9-]*:\s*$/.test(line)) service = line.trim().slice(0, -1)
    else if (inServices && service !== null && /^ {4}env_file: \*stack-settings\s*$/.test(line)) takers.push(service)
  }
  const readers = unique(takers.map((name) => composeReader(name, compose.services[name] ?? {})).filter(Boolean))
  if (readers.length === 0) throw new Error(`no service of compose.yaml takes ${REHEARSAL}`)
  return all(read(root, REHEARSAL), /^([A-Z][A-Z0-9_]*)=/gm).map(([, variable]) => ({ variable, readers, by: 'rehearsal of the alerts', where: REHEARSAL }))
}

/** The variables that the chart gives each workload: by name, or through a helper of its own that the workload includes. */
function chartVariables(root) {
  const folder = 'deploy/chart/templates'
  const named = (text) => [...all(text, /- name: ([A-Z][A-Z0-9_]+)/g), ...all(text, /"name" "([A-Z][A-Z0-9_]+)"/g)].map(([, name]) => name)
  const helpers = new Map()
  for (const [, name, body] of all(read(root, `${folder}/_helpers.tpl`), /\{\{-? define "([^"]+)" -?\}\}([\s\S]*?)\{\{-? end -?\}\}(?=\s*(?:\{\{\/\*|\{\{-? define|$))/g)) {
    helpers.set(name, named(body))
  }
  const given = []
  for (const [template, readers] of Object.entries({ 'api.yaml': ['ledger-api'], 'worker.yaml': ['ledger-worker'], 'simulator.yaml': ['rail-simulator'], 'migrations.yaml': ['ledger migrations', 'rail migrations'] })) {
    const text = read(root, `${folder}/${template}`)
    const variables = [...named(text), ...all(text, /include "([^"]+)"/g).flatMap(([, helper]) => helpers.get(helper) ?? [])]
    for (const variable of unique(variables)) given.push({ variable, readers, by: 'chart' })
  }
  // What a workload's map `environment` of the local cluster's values adds (deploy/chart/values-local.yaml).
  const workloads = { api: ['ledger-api'], worker: ['ledger-worker'], simulator: ['rail-simulator'] }
  let workload = null
  let inside = null
  for (const line of read(root, 'deploy/chart/values-local.yaml').split('\n')) {
    const indent = line.length - line.trimStart().length
    if (line.trim() === '' || line.trim().startsWith('#')) continue
    if (indent === 0) {
      workload = workloads[line.replace(/:.*/, '')] ? line.replace(/:.*/, '') : null
      inside = null
    } else if (workload !== null && line.trim() === 'environment:') inside = indent
    else if (inside !== null && indent > inside) {
      const name = /^\s*([A-Z][A-Z0-9_]*):/.exec(line)?.[1]
      if (name) given.push({ variable: name, readers: workloads[workload], by: 'local cluster' })
    } else inside = null
  }
  return given
}

/** The variables that an image's Dockerfile sets. */
const imageVariables = (root) =>
  all(read(root, 'backend/Dockerfile'), /^ENV ([\s\S]*?)(?<!\\)$/gm).flatMap(([, list]) => all(list, /([A-Z][A-Z0-9_]*)=/g).map(([, name]) => name))

/** Whether a variable gives a setting, by Spring's relaxed binding: the dots become underscores, and the dashes go or become
 * underscores too. */
const bindsTo = (variable, key) =>
  [key.replace(/-/g, ''), key.replace(/-/g, '_')].some((form) => form.replace(/\./g, '_').toUpperCase() === variable)

/** A default as the table says it: a setting's own reference is said in words. */
const defaultShown = (value) => {
  if (value === '') return '(empty)'
  if (value === '${random.uuid}') return 'a random UUID'
  return value
}

function configuration(root, compose) {
  const findings = []
  const variables = new Map()
  const entry = (name) => {
    if (!variables.has(name)) variables.set(name, { readers: new Set(), settings: new Set(), defaults: new Map(), by: new Set(), direct: false })
    return variables.get(name)
  }
  /** What a variable's readers take when it is not given: a default, and who takes it. */
  const read_ = (one, readers, value) => {
    readers.forEach((reader) => one.readers.add(reader))
    if (!one.defaults.has(value)) one.defaults.set(value, new Set())
    readers.forEach((reader) => one.defaults.get(value).add(reader))
  }
  const settingFiles = settingsFiles(root)
  const yamlKeys = settingFiles.flatMap(({ readers, keys }) => keys.map((key) => ({ ...key, readers })))
  // Named by the settings files: ${NAME} and ${NAME:default}.
  for (const { key, value, readers } of yamlKeys) {
    for (const [, name, fallback] of all(value, PLACEHOLDER)) {
      const one = entry(name)
      one.settings.add(key)
      read_(one, readers, fallback === undefined ? 'none: required' : defaultShown(fallback))
    }
  }
  // Named by the code itself.
  for (const file of javaFiles(root)) {
    const text = read(root, file)
    if (!text.includes('System.getenv')) continue
    for (const [, name] of all(text, /"([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+)"/g)) {
      const one = entry(name)
      one.direct = true
      read_(one, javaReaders(file), new RegExp(`required\\(environment, "${name}"\\)`).test(text) ? 'none: required' : 'none')
    }
  }
  // Given by whoever runs the services: compose, the chart and the images.
  const given = []
  for (const [name, service] of Object.entries(compose.services)) {
    const reader = composeReader(name, service)
    const by = setBy(service)
    if (reader === null || by === null) continue
    for (const variable of Object.keys(service.environment ?? {})) given.push({ variable, readers: [reader], by, where: `compose.yaml's ${name}` })
  }
  for (const one of chartVariables(root)) given.push({ ...one, where: 'the chart' })
  given.push(...rehearsalVariables(root, compose))
  for (const { variable, by } of given) entry(variable).by.add(by)
  for (const name of imageVariables(root)) variables.get(name)?.by.add('image')
  for (const [name, by] of Object.entries(SET_BY_RUNTIME)) variables.get(name)?.by.add(by)
  // Spring binds a variable to the setting of the same name, its dots made underscores and its dashes dropped: in the
  // settings files, in the classes of settings, and among Spring's own settings.
  const java = javaSettings(root)
  for (const [name, one] of variables) {
    const givenTo = unique(given.filter(({ variable }) => variable === name).flatMap(({ readers }) => readers))
    for (const { key, value, readers } of yamlKeys.filter(({ key }) => bindsTo(name, key))) {
      one.settings.add(key)
      if (!value.includes('${')) read_(one, readers, defaultShown(value))
      else readers.forEach((reader) => one.readers.add(reader))
    }
    if (one.readers.size > 0) continue
    const inJava = [...java.keys()].find((key) => bindsTo(name, key))
    if (RUNTIME.includes(name)) {
      read_(one, givenTo, 'none')
    } else if (inJava !== undefined) {
      one.settings.add(inJava)
      // Read by the services whose own code names the setting, when only they name it; a shared module's, by those given it.
      const own = unique([...java.get(inJava).files].map((file) => /^backend\/services\/([^/]+)\/(?!.*\/migrations\/)/.exec(file)?.[1]))
      const readers = own.every((service) => service !== undefined) ? givenTo.filter((reader) => own.includes(reader)) : givenTo
      read_(one, readers.length > 0 ? readers : givenTo, java.get(inJava).value === null ? 'none' : defaultShown(java.get(inJava).value))
    } else if (name.startsWith('SPRING_')) {
      one.settings.add(name.toLowerCase().replace(/_/g, '.'))
      read_(one, givenTo, 'none')
    } else {
      findings.push(`${name}: ${given.find(({ variable }) => variable === name)?.where} gives it, and no service reads it`)
    }
  }

  const shownDefault = (value, secret) => {
    if (secret && !value.startsWith('none')) return '(a secret: never shown)'
    return value.startsWith('none') || value.startsWith('(') || value.startsWith('a ') ? value : code(value)
  }
  const before = rowsOf(listIn(held(root, CONFIGURATION), 'configuration'))
  const rows = [...variables.keys()].sort().map((name) => {
    const one = variables.get(name)
    const secret = SECRET.test(name)
    const governs = before.get(name)?.[5] ?? ''
    if (governs === '') findings.push(`${CONFIGURATION}: ${name} needs what it governs, written by hand`)
    // A reader that has it required, in one place, has no default of its own somewhere else.
    const required = one.defaults.get('none: required') ?? new Set()
    const defaults = [...one.defaults]
      .map(([value, readers]) => [value, value === 'none: required' ? readers : new Set([...readers].filter((reader) => !required.has(reader)))])
      .filter(([, readers]) => readers.size > 0)
    const said =
      defaults.length === 1
        ? shownDefault(defaults[0][0], secret)
        : defaults.map(([value, readers]) => `${shownDefault(value, secret)} for ${READERS.filter((reader) => readers.has(reader)).join(', ')}`).join('; ')
    return [
      `${code(name)}${secret ? ' (secret)' : ''}`,
      READERS.filter((reader) => one.readers.has(reader)).join(', '),
      one.settings.size > 0 ? [...one.settings].map(code).join(', ') : one.direct ? 'read as it is' : '—',
      said,
      [...one.by].sort().join(', ') || '—',
      governs,
    ]
  })
  return { findings, body: table(['Variable', 'Read by', 'Setting', 'Default', 'Set by', 'What it governs'], rows) }
}

// --- jobs -----------------------------------------------------------------------------------------------------------------

/** What a scheduler's string says: a ${setting:default}, or a value. */
const scheduled = (value) => {
  const found = /^\$\{([a-z][a-z0-9.-]*)(?::([^}]*))?\}$/.exec(value ?? '')
  return found ? { key: found[1], value: found[2] ?? null } : { key: null, value: value ?? null }
}

/** The value a service has for a setting: its settings files', or the code's default. */
const valueIn = (settingFiles, service, { key, value }) =>
  settingFiles.filter(({ readers }) => readers.includes(service)).flatMap(({ keys }) => keys).find((one) => one.key === key)?.value ?? value

/** The setting that switches on a class: on the class, on a configuration of its package, or on the bean that makes it. */
function switchOf(root, file, className) {
  const condition = /@ConditionalOnProperty\(name = "([^"]+)", havingValue = "true"\)/g
  const own = read(root, file)
  const onClass = all(own, condition).find((found) => /^\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:public\s+|final\s+)*(?:class|record)\s/.test(own.slice(found.index + found[0].length)))
  if (onClass) return onClass[1]
  const folder = file.slice(0, file.lastIndexOf('/'))
  for (const other of javaFiles(root).filter((one) => one.startsWith(`${folder}/`) && one !== file)) {
    const text = read(root, other)
    const configuration = all(text, condition).find((found) => /^\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:public\s+)?(?:class)\s/.test(text.slice(found.index + found[0].length)))
    if (configuration) return configuration[1]
  }
  for (const other of javaFiles(root)) {
    const text = read(root, other)
    for (const found of all(text, condition)) {
      const signature = text.slice(found.index + found[0].length).split(/[{;]/)[0]
      if (new RegExp(`\\b${className}\\b`).test(signature)) return found[1]
    }
  }
  return null
}

function jobs(root) {
  const findings = []
  const settingFiles = settingsFiles(root)
  const services = readdirSync(`${root}/backend/services`).sort()
  const found = []
  for (const file of javaFiles(root)) {
    const text = read(root, file)
    const className = file.split('/').pop().replace('.java', '')
    const runs = []
    for (const match of all(text, /@Scheduled\(/g)) {
      const settings = inside(text, match.index + match[0].length - 1)
      const method = /^\s*(?:public\s+|protected\s+|private\s+)?(?:void|\w+)\s+(\w+)\s*\(/.exec(text.slice(match.index + match[0].length + settings.length + 1))?.[1]
      const field = (name) => scheduled(new RegExp(`${name}\\s*=\\s*"([^"]+)"`).exec(settings)?.[1])
      const cron = field('cron')
      runs.push({ method, every: cron.value !== null || cron.key !== null ? { cron, zone: field('zone') } : field('fixedDelayString') })
    }
    if (/scheduleWithFixedDelay\(/.test(text)) {
      const interval = all(text, /"\$\{([a-z][a-z0-9.-]*(?:every|interval)[a-z0-9.-]*)(?::([^}"]*))?\}"/g)[0]
      if (interval === undefined) findings.push(`${file}: a job with no setting of its interval that reference.mjs can find`)
      else runs.push({ method: null, every: { key: interval[1], value: interval[2] ?? null } })
    }
    runs.forEach((run) => found.push({ file, className, name: runs.length > 1 ? `${className}.${run.method}` : className, every: run.every }))
  }
  const before = rowsOf(listIn(held(root, JOBS), 'jobs'))
  const rows = found
    .sort((a, b) => a.name.localeCompare(b.name))
    .map(({ file, className, name, every }) => {
      const service = /^backend\/services\/([^/]+)\//.exec(file)?.[1]
      const flag = switchOf(root, file, className)
      // A switch is on in a service, or on there when a variable says so.
      const state = (one) => (flag === null ? 'true' : valueIn(settingFiles, one, { key: flag, value: 'false' }))
      const when = (one) => /^\$\{([A-Z][A-Z0-9_]*)(?::[^}]*)?\}$/.exec(state(one))?.[1]
      const where = services.filter((one) => (service === undefined || one === service) && (state(one) === 'true' || when(one) !== undefined))
      if (where.length === 0) findings.push(`${JOBS}: ${name} runs in no service (switched on by ${flag ?? 'nothing'})`)
      const runsIn = where.map((one) => (when(one) === undefined ? one : `${one}, when ${code(when(one))} is \`true\``)).join('; ')
      const often = every.cron
        ? `${code(valueIn(settingFiles, where[0], every.cron))}, ${valueIn(settingFiles, where[0], every.zone)}`
        : valueIn(settingFiles, where[0], every)
      const [, , , , does = '', fails = ''] = before.get(name) ?? []
      if (does === '' || fails === '') findings.push(`${JOBS}: ${name} needs what it does and what happens when it fails, written by hand`)
      const setting = every.cron ? every.cron.key : every.key
      return [code(name), runsIn, often === null ? '—' : `${often}`, setting ? code(setting) : 'none: fixed in the code', does, fails]
    })
  return { findings, body: table(['Job', 'Runs in', 'Every', 'Setting', 'What it does', 'If it fails'], rows) }
}

// --- permissions --------------------------------------------------------------------------------------------------------------

const IDENTITY = 'backend/domain/identity/src/main/java/com/iamcesarcuellar/ledger/identity'

/** A Javadoc's text, in one line, its tags as code. */
const javadoc = (text) =>
  text
    .replace(/^\s*\*\s?/gm, ' ')
    .replace(/\{@(?:code|link) ([^}]+)\}/g, (_, inner) => code(inner.replace(/#/g, '.')))
    .replace(/\s+/g, ' ')
    .trim()

function permissions(root) {
  const source = read(root, `${IDENTITY}/Permission.java`)
  const body = source.slice(source.indexOf('enum Permission {') + 'enum Permission {'.length)
  const constants = body.slice(0, body.search(/;\s*\n/))
  const all_ = all(constants, /(?:\/\*\*([\s\S]*?)\*\/\s*)?\b([A-Z][A-Z0-9_]*)\s*(?=,|$)/g).map(([, doc, name]) => ({ name, doc: doc ? javadoc(doc) : '' }))
  const roles = all(read(root, `${IDENTITY}/Role.java`), /\b([A-Z]+)\("([a-z]+)"\)/g).map(([, constant, name]) => ({ constant, name }))
  const grants = read(root, `${IDENTITY}/RolePermissions.java`)
  const granted = new Map()
  for (const found of all(grants, /GRANTS\.put\(\s*Role\.(\w+),\s*EnumSet\./g)) {
    const rest = grants.slice(found.index + found[0].length)
    granted.set(found[1], rest.startsWith('allOf(Permission.class)') ? all_.map(({ name }) => name) : all(inside(rest, rest.indexOf('(')), /Permission\.(\w+)/g).map(([, name]) => name))
  }
  const peopleStart = grants.indexOf('PEOPLE_ONLY =')
  const peopleOnly = all(inside(grants, grants.indexOf('EnumSet.of(', peopleStart) + 'EnumSet.of'.length), /Permission\.(\w+)/g).map(([, name]) => name)
  const findings = []
  for (const { name, doc } of all_) if (doc === '') findings.push(`${IDENTITY}/Permission.java: ${name} needs its Javadoc, which the table says`)
  for (const { constant } of roles) if (!granted.has(constant)) findings.push(`RolePermissions grants nothing to ${constant}`)
  const rows = all_.map(({ name, doc }) => [
    code(name.toLowerCase().replaceAll('_', '.')),
    doc,
    ...roles.map(({ constant }) => ((granted.get(constant) ?? []).includes(name) ? '✓' : '')),
    peopleOnly.includes(name) ? '' : '✓',
  ])
  return { findings, body: table(['Permission', 'What it allows', ...roles.map(({ name }) => code(name)), 'A token may hold it'], rows) }
}

// --- the problems' catalogue ----------------------------------------------------------------------------------------------------

const PANEL_EN = 'web/src/i18n/locales/en.json'
const PANEL_ES = 'web/src/i18n/locales/es.json'

/**
 * Every problem type the code answers (deploy/docs/problems.mjs), by status and in the catalogue's order: its identifier,
 * its status and its title as the API answers them, the title being the panel's too; what it means is written by hand
 * (docs/api/problems.md). Each type has its section in each language, where the address of the type leads (ADR 290).
 */
function problems(root) {
  const { problems: inCode, findings } = problemsInCode(root)
  const lines = (listIn(held(root, PROBLEMS), 'problems') ?? '').split('\n')
  const meaningAt = cellsOf(lines[0] ?? '').indexOf('Meaning')
  const kept = new Map()
  for (const line of lines.slice(2)) {
    const cells = cellsOf(line)
    const slug = /^\[([a-z0-9-]+)\]/.exec(cells[0])?.[1]
    if (slug !== undefined) kept.set(slug, meaningAt < 0 ? '' : (cells[meaningAt] ?? ''))
  }
  const order = [...kept.keys()]
  const english = JSON.parse(read(root, PANEL_EN)).problemTitles
  const rows = []
  for (const [slug, { statuses, titles }] of inCode) {
    if (statuses.size !== 1) findings.push(`${PROBLEMS}: the code answers ${slug} with ${statuses.size === 0 ? 'no status this reading finds' : `the statuses ${[...statuses].join(' and ')}`}`)
    if (titles.size !== 1) findings.push(`${PROBLEMS}: the code gives ${slug} ${titles.size === 0 ? 'no title this reading finds' : `the titles ${[...titles].join(' and ')}`}`)
    const title = [...titles][0] ?? ''
    if (english[slug] !== title) findings.push(`${PANEL_EN}: problemTitles.${slug} is not «${title}», the title the API answers`)
    if (!kept.has(slug)) findings.push(`${PROBLEMS}: the code answers ${slug}, which the catalogue does not list`)
    else if (kept.get(slug) === '') findings.push(`${PROBLEMS}: ${slug} needs its meaning, written by hand`)
    rows.push({ slug, status: [...statuses][0] ?? 0, title, meaning: kept.get(slug) ?? '' })
  }
  for (const slug of order) if (!inCode.has(slug)) findings.push(`${PROBLEMS}: the catalogue lists ${slug}, which the code no longer answers`)
  for (const document of [PROBLEMS, SPANISH[PROBLEMS]].filter((file) => existsSync(`${root}/${file}`))) {
    const sections = all(read(root, document), /^### ([a-z0-9-]+)$/gm).map(([, slug]) => slug)
    for (const slug of inCode.keys()) if (!sections.includes(slug)) findings.push(`${document}: ${slug} needs its section, ### ${slug}, where its address leads`)
    for (const slug of sections) if (!inCode.has(slug)) findings.push(`${document}: the section ${slug} is not a type the code answers`)
  }
  const rank = (slug) => (kept.has(slug) ? order.indexOf(slug) : order.length)
  rows.sort((a, b) => a.status - b.status || rank(a.slug) - rank(b.slug) || a.slug.localeCompare(b.slug))
  return {
    findings,
    body: table(
      ['Identifier', 'Status', 'Title', 'Meaning'],
      rows.map(({ slug, status, title, meaning }) => [`[${slug}](#${slug})`, String(status), title, meaning]),
    ),
  }
}

// --- commands -------------------------------------------------------------------------------------------------------------------

/** The commands of the Makefile: those make help lists, with their words, and every other target. */
function makeTargets(root) {
  const text = read(root, 'Makefile')
  const listed = new Map(all(text, /^([a-z0-9-]+):.*## (.*)$/gm).map(([, name, words]) => [name, words.trim()]))
  const every = new Set(all(text, /^([a-z0-9][a-z0-9-]*):(?!=)/gm).map(([, name]) => name))
  return { listed, every }
}

const COMMAND_ROW = /^\| `make ([a-z0-9-]+)` \|/

/** docs/commands.md, its rows given the words of make help. */
// The commands' document in Spanish: its rows say what make help says, whose words are never translated (ADR 282).
const COMMANDS_ES = 'docs/es/commands.md'
const commandDocuments = (root) => [COMMANDS, ...(existsSync(`${root}/${COMMANDS_ES}`) ? [COMMANDS_ES] : [])]

function commandsWritten(root, document = COMMANDS) {
  const { listed } = makeTargets(root)
  return held(root, document)
    .split('\n')
    .map((line) => {
      const found = COMMAND_ROW.exec(line)
      if (!found || !listed.has(found[1])) return line
      return `| ${code(`make ${found[1]}`)} | ${listed.get(found[1]).replace(/[\\|]/g, '\\$&')} |`
    })
    .join('\n')
}

function commands(root) {
  const findings = []
  const { listed, every } = makeTargets(root)
  for (const document of commandDocuments(root)) {
    const rows = held(root, document).split('\n').map((line) => COMMAND_ROW.exec(line)?.[1]).filter(Boolean)
    for (const name of listed.keys()) {
      const times = rows.filter((row) => row === name).length
      if (times !== 1) findings.push(`${document}: make ${name} is in ${times} rows, not one`)
    }
    for (const name of unique(rows)) if (!listed.has(name)) findings.push(`${document}: make ${name} is not a command of make help`)
    if (commandsWritten(root, document) !== held(root, document)) findings.push(`${document}: a command does not say what make help says (make reference writes it)`)
  }
  const decision = (file) => file.startsWith('docs/adr/0') || file.startsWith('docs/es/adr/0')
  for (const document of [...documents(root), ...ROOT_DOCUMENTS].filter((file) => !decision(file) && existsSync(`${root}/${file}`))) {
    for (const [, name] of all(read(root, document), /`make ([a-z0-9][a-z0-9-]*)/g)) {
      if (!every.has(name)) findings.push(`${document}: make ${name} is not a command of the Makefile`)
    }
  }
  return findings
}

// --- the catalogue of events and the dashboards: checked only -----------------------------------------------------------------

const CATALOGUE = 'backend/common/src/main/java/com/iamcesarcuellar/ledger/common/events/EventCatalog.java'

function events(root) {
  const findings = []
  const source = read(root, CATALOGUE)
  const topics = new Map(all(source, /(\w+) = new Topic\("([^"]+)", (\d+)\)/g).map(([, constant, name]) => [constant, name]))
  const types = all(source, /new EventType\(\s*"([^"]+)",\s*(\d+),\s*(\w+),\s*(?:true|false)\)/g).map(([, name, version, topic]) => ({ name, version, topic: topics.get(topic) }))
  const text = read(root, EVENTS)
  const listedTopics = (sectionRows(text, '## Topics') ?? []).slice(1).map((cells) => nameIn(cells[0]))
  const catalogue = (sectionRows(text, '## Catalogue') ?? []).slice(1)
  for (const topic of topics.values()) if (!listedTopics.includes(topic)) findings.push(`${EVENTS}: the topic ${topic} is not in the table of topics`)
  for (const topic of listedTopics) if (![...topics.values()].includes(topic)) findings.push(`${EVENTS}: ${topic} is not a topic of EventCatalog`)
  for (const { name, version, topic } of types) {
    const row = catalogue.find((cells) => nameIn(cells[0]) === name)
    if (row === undefined) findings.push(`${EVENTS}: the event ${name} is not in the catalogue`)
    else if (row[1] !== version || nameIn(row[2]) !== topic) findings.push(`${EVENTS}: ${name} is of version ${version}, on ${topic}`)
  }
  for (const cells of catalogue) if (!types.some(({ name }) => name === nameIn(cells[0]))) findings.push(`${EVENTS}: ${nameIn(cells[0])} is not an event of EventCatalog`)
  return findings
}

function dashboards(root) {
  const folder = 'deploy/observability/grafana/dashboards'
  const titles = readdirSync(`${root}/${folder}`).filter((file) => file.endsWith('.json')).map((file) => JSON.parse(read(root, `${folder}/${file}`)).title)
  // The table whose header begins with Dashboard: its rows, up to the first line that is not one.
  const lines = read(root, OBSERVABILITY).split('\n')
  const header = lines.findIndex((line) => line.startsWith('|') && cellsOf(line)[0] === 'Dashboard')
  const listed = []
  for (const line of header < 0 ? [] : lines.slice(header + 2)) {
    if (!line.startsWith('|')) break
    listed.push(cellsOf(line)[0])
  }
  const findings = []
  for (const title of titles) if (!listed.includes(title)) findings.push(`${OBSERVABILITY}: the dashboard ${title} is not in its table`)
  for (const title of listed) if (!titles.includes(title)) findings.push(`${OBSERVABILITY}: ${title} is not a dashboard of ${folder}`)
  return findings
}

// --- the way to every document ------------------------------------------------------------------------------------------

const INDEX = 'docs/README.md'
const LINKED = /\]\(([^)\s#]+)(?:#[^)\s]*)?\)/g
// The documents at the root besides the front page: those that GitHub shows of a repository, and their Spanish (ADR 282).
const ROOT_DOCUMENTS = ['CONTRIBUTING.md', 'SECURITY.md', 'CONTRIBUTING.es.md', 'SECURITY.es.md']

/** A path with its "." and ".." resolved. */
function normal(path) {
  const parts = []
  for (const part of path.split('/')) {
    if (part === '..') parts.pop()
    else if (part !== '' && part !== '.') parts.push(part)
  }
  return parts.join('/')
}

/**
 * Every document of the repository, the decision records included, that no chain of links leads to from the index of the
 * documents. A link to a folder leads to the documents its listing shows.
 */
function unreached(root) {
  const seen = new Set([INDEX])
  const waiting = [INDEX]
  while (waiting.length > 0) {
    const from = waiting.pop()
    const folder = from.includes('/') ? from.slice(0, from.lastIndexOf('/')) : '.'
    for (const [, target] of all(read(root, from), LINKED)) {
      if (/^[a-z]+:/.test(target)) continue
      const path = normal(`${folder}/${target}`)
      if (!existsSync(`${root}/${path}`)) continue
      const listing = statSync(`${root}/${path}`).isDirectory()
      if (!listing && !path.endsWith('.md')) continue
      const led = listing ? files(root, path, '.md').filter((file) => file === `${path}/${file.split('/').pop()}`) : [path]
      for (const file of led) {
        if (seen.has(file) || !existsSync(`${root}/${file}`)) continue
        seen.add(file)
        waiting.push(file)
      }
    }
  }
  return [...documents(root), ...ROOT_DOCUMENTS.filter((file) => existsSync(`${root}/${file}`))]
    .filter((file) => !seen.has(file))
    .map((file) => `${file}: no chain of links leads to it from ${INDEX}`)
}

// --- all of them --------------------------------------------------------------------------------------------------------------

// --- the simulators' own API --------------------------------------------------------------------------------------------------
// Each route of the simulator's controllers, by its method and its path, with what it does written by hand: the simulators
// are not the product's API and have no OpenAPI document (ADR 290).

const SIMULATORS = 'docs/simulators.md'
const SIMULATOR_WEB = 'backend/services/rail-simulator/src/main/java/com/iamcesarcuellar/ledger/simulator/web'
const VERBS = ['GET', 'POST', 'PUT', 'PATCH', 'DELETE']

function simulatorApi(root) {
  const findings = []
  const found = []
  for (const name of readdirSync(`${root}/${SIMULATOR_WEB}`).filter((file) => file.endsWith('.java')).sort()) {
    const text = read(root, `${SIMULATOR_WEB}/${name}`)
    const classAt = text.search(/\n(?:public\s+)?(?:final\s+)?class\s/)
    const prefix = /@RequestMapping\(\s*(?:(?:path|value)\s*=\s*)?"([^"]*)"/.exec(text.slice(0, classAt))?.[1] ?? ''
    for (const match of all(text, /@(Get|Post|Put|Patch|Delete)Mapping\b(?:\(([^)]*)\))?/g)) {
      const path = /^(?:(?:path|value)\s*=\s*)?"([^"]*)"/.exec((match[2] ?? '').trim())?.[1] ?? ''
      found.push(`${match[1].toUpperCase()} ${prefix}${path}`)
    }
  }
  const before = rowsOf(listIn(held(root, SIMULATORS), 'simulator-api'))
  const place = (operation) => {
    const [verb, path] = operation.split(' ')
    return [path, VERBS.indexOf(verb)]
  }
  const rows = [...new Set(found)]
    .sort((one, other) => {
      const [path, verb] = place(one)
      const [otherPath, otherVerb] = place(other)
      return path === otherPath ? verb - otherVerb : path.localeCompare(otherPath)
    })
    .map((operation) => {
      const [, does = ''] = before.get(operation) ?? []
      if (does === '') findings.push(`${SIMULATORS}: ${operation} needs what it does, written by hand`)
      return [code(operation), does]
    })
  if (found.length !== rows.length) findings.push(`${SIMULATORS}: a route of the simulator is mapped twice`)
  return { findings, body: table(['Operation', 'What it does'], rows) }
}

const CONFIGURATION = 'docs/operations/configuration.md'
const JOBS = 'docs/operations/jobs.md'
const PERMISSIONS = 'docs/api/README.md'
const PROBLEMS = 'docs/api/problems.md'
const COMMANDS = 'docs/commands.md'
const EVENTS = 'docs/events/README.md'
const OBSERVABILITY = 'docs/operations/observability.md'

// --- the lists in Spanish (ADR 282) ---------------------------------------------------------------------------------------------
// Each list is written in the Spanish of its document from the same rows: its headings and the words the code's cells carry
// are said in Spanish, what is code stays as it is, and the columns that a person writes are kept from the Spanish document.
// What a permission allows comes from the code's Javadoc in English: in Spanish, it is written by hand.

const SPANISH = {
  'docs/operations/configuration.md': 'docs/es/operations/configuration.md',
  'docs/operations/jobs.md': 'docs/es/operations/jobs.md',
  'docs/api/README.md': 'docs/es/api/README.md',
  'docs/api/problems.md': 'docs/es/api/problems.md',
  'docs/simulators.md': 'docs/es/simulators.md',
}
const HEADINGS_ES = {
  Operation: 'Operación',
  Variable: 'Variable',
  'Read by': 'La lee',
  Setting: 'Parámetro',
  Default: 'Por defecto',
  'Set by': 'La define',
  'What it governs': 'Qué gobierna',
  Job: 'Trabajo',
  'Runs in': 'Corre en',
  Every: 'Cada',
  'What it does': 'Qué hace',
  'If it fails': 'Si falla',
  Permission: 'Permiso',
  'What it allows': 'Qué permite',
  'A token may hold it': 'Un token de API puede tenerlo',
  Identifier: 'Identificador',
  Status: 'Estado',
  Title: 'Título',
  Meaning: 'Significado',
}
// The longest first: a phrase is said once, before any shorter one inside it.
const PHRASES_ES = [
  ['(a secret: never shown)', '(un secreto: nunca se muestra)'],
  ['none: fixed in the code', 'ninguno: fijo en el código'],
  ['rehearsal of the alerts', 'ensayo de las alertas'],
  ['container runtime', 'motor de contenedores'],
  ['stack under test', 'pila de pruebas'],
  ['ledger migrations', 'migraciones del libro mayor'],
  ['none: required', 'ninguno: obligatorio'],
  ['rail migrations', 'migraciones del riel'],
  ['local cluster', 'clúster local'],
  ['a random UUID', 'un UUID al azar'],
  ['read as it is', 'se lee tal cual'],
  ['local stack', 'pila local'],
  ['(secret)', '(secreto)'],
  ['(empty)', '(vacío)'],
  [', when ', ', cuando '],
  [' is ', ' es '],
  [' for ', ' para '],
  ['image', 'imagen'],
  ['none', 'ninguno'],
]

/** A cell the code wrote, said in Spanish: its code spans stay as they are. */
function cellEs(cell) {
  return cell
    .split(/(`[^`]*`)/)
    .map((part, at) => {
      if (at % 2 === 1) return part
      let said = part
      const held_ = []
      for (const [english, spanish] of PHRASES_ES) {
        said = said.replaceAll(english, () => {
          held_.push(spanish)
          return `\u0000${held_.length - 1}\u0000`
        })
      }
      return said.replace(/\u0000(\d+)\u0000/g, (_, at_) => held_[Number(at_)])
    })
    .join('')
}

/** A list written for the Spanish of its document: the columns a person writes come from what that document holds. */
function listEs(root, name, document, body, findings) {
  const lines = body.split('\n')
  const header = cellsOf(lines[0])
  const written = header.flatMap((heading, at) => (WRITTEN_ES.includes(heading) ? [at] : []))
  const before = rowsOf(listIn(held(root, document), name))
  // A problem's title in Spanish is the panel's, so that the two never say it differently.
  const titles = name === 'problems' ? JSON.parse(read(root, PANEL_ES)).problemTitles : {}
  const rows = lines.slice(2).map((line) => {
    const cells = cellsOf(line)
    const key = nameIn(cells[0])
    return cells.map((cell, at) => {
      if (name === 'problems' && header[at] === 'Title') {
        const slug = /^\[([a-z0-9-]+)\]/.exec(key)?.[1]
        if (titles[slug] === undefined) findings.push(`${PANEL_ES}: ${slug} needs its title in problemTitles`)
        return titles[slug] ?? ''
      }
      if (!written.includes(at)) return cellEs(cell)
      const kept = before.get(key)?.[at] ?? ''
      if (kept === '') findings.push(`${document}: ${key} needs its «${HEADINGS_ES[header[at]]}», written by hand in Spanish`)
      return kept
    })
  })
  return table(header.map((heading) => HEADINGS_ES[heading] ?? heading), rows)
}

// The columns that a Spanish list keeps from its document: those a person writes, and what a permission allows.
const WRITTEN_ES = ['What it governs', 'What it does', 'If it fails', 'What it allows', 'Meaning']

export function findings(root, compose) {
  const found = []
  const lists = []
  const make = {
    configuration: () => configuration(root, compose),
    jobs: () => jobs(root),
    permissions: () => permissions(root),
    problems: () => problems(root),
    'simulator-api': () => simulatorApi(root),
  }
  const where = { configuration: CONFIGURATION, jobs: JOBS, permissions: PERMISSIONS, problems: PROBLEMS, 'simulator-api': SIMULATORS }
  for (const [name, list] of Object.entries(make)) {
    try {
      const { findings: more, body } = list()
      found.push(...more)
      lists.push({ name, document: where[name], body })
      const spanish = SPANISH[where[name]]
      if (existsSync(`${root}/${spanish}`)) lists.push({ name, document: spanish, body: listEs(root, name, spanish, body, found) })
    } catch (failure) {
      found.push(`the list ${name} cannot be made from the code: ${failure.message}`)
    }
  }
  for (const { name, document, body } of lists) {
    const now = listIn(held(root, document), name)
    if (now === null) found.push(`${document}: it has no marks of the list ${name}`)
    else if (now !== body) found.push(`${document}: the list ${name} is not what the code gives today (make reference writes it)`)
  }
  for (const check of [commands, events, dashboards, unreached]) {
    try {
      found.push(...check(root))
    } catch (failure) {
      found.push(`${check.name} cannot be checked: ${failure.message}`)
    }
  }
  return { found, lists }
}

if (import.meta.main) {
  const compose = JSON.parse(readFileSync(0, 'utf8'))
  const { found, lists } = findings('.', compose)
  if (process.argv.includes('--check')) {
    report('every list that comes from the code is what the code gives, every command, topic, event and dashboard is in its place, and every document can be reached', found)
  } else {
    for (const { name, document, body } of lists) {
      const text = held('.', document)
      if (listIn(text, name) === null) continue
      const now = placed(text, name, body)
      if (now !== text) {
        writeFileSync(document, now)
        console.log(`${document}: the list ${name} is written`)
      }
    }
    for (const document of commandDocuments('.')) {
      const commandsNow = commandsWritten('.', document)
      if (commandsNow !== held('.', document)) {
        writeFileSync(document, commandsNow)
        console.log(`${document}: the commands say what make help says`)
      }
    }
    // What is left once the lists are written: what only a person can write, or a list with no place yet.
    const left = findings('.', compose).found
    report('every list that comes from the code is written', left)
  }
}
