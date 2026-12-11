// The product's version, one number in every place that carries it (ADR 301): the backend's modules, the panel, the chart,
// the citation file, and the API's document in each language, which the API writes from its own build. The backend's
// version is the one the others follow. Plain Node, no package, from the repository's root.
//   node deploy/docs/version.mjs --check [version]       writes nothing, and fails on each place that carries another
//                                                        version than the backend's, or than the one given
//   node deploy/docs/version.mjs <version> --into <dir>  writes the version in each place but the API's documents, at the
//                                                        same path under the folder: the repository, mounted to be written
import { readFileSync, readdirSync, statSync, writeFileSync } from 'node:fs'
import { report } from './documents.mjs'

const VERSION = /^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?$/
const BACKEND = 'backend/pom.xml'

/** The backend's modules: every pom.xml under backend but its root's, each naming the root as its parent. */
function modules(folder = 'backend', found = []) {
  for (const name of readdirSync(folder).sort()) {
    const path = `${folder}/${name}`
    if (['target', 'node_modules', 'src'].includes(name) || name.startsWith('.')) continue
    if (statSync(path).isDirectory()) modules(path, found)
    else if (name === 'pom.xml' && path !== BACKEND) found.push(path)
  }
  return found
}

// Each place: its file, and the pattern whose second group is the version it carries, between the first and the third.
const PLACES = [
  { file: BACKEND, pattern: /(<artifactId>payments-ledger<\/artifactId>\s*<version>)([^<]+)(<\/version>)/ },
  ...modules().map((file) => ({
    file,
    pattern: /(<parent>\s*<groupId>com\.iamcesarcuellar\.ledger<\/groupId>\s*<artifactId>payments-ledger<\/artifactId>\s*<version>)([^<]+)(<\/version>)/,
  })),
  { file: 'web/package.json', pattern: /^(  "version": ")([^"]+)(",)$/m },
  { file: 'deploy/chart/Chart.yaml', pattern: /^(version: )(\S+)()$/m },
  { file: 'deploy/chart/Chart.yaml', pattern: /^(appVersion: ")([^"]+)(")$/m },
  { file: 'CITATION.cff', pattern: /^(version: )(\S+)()$/m },
]

// Written by the API, from the version of its build (make openapi, then make api-reference for the Spanish one).
const DOCUMENTS = ['docs/api/openapi.json', 'docs/es/api/openapi.json']

const carried = ({ file, pattern }) => pattern.exec(readFileSync(file, 'utf8'))?.[2] ?? null

const findings = []
const [first, second, into] = process.argv.slice(2)

if (first === '--check') {
  const version = carried(PLACES[0])
  if (version === null || !VERSION.test(version)) findings.push(`${BACKEND} carries no version`)
  else if (second !== undefined && second !== version) findings.push(`the repository carries ${version}, not ${second}: make version VERSION=${second}`)
  for (const place of PLACES.slice(1)) {
    const said = carried(place)
    if (said === null) findings.push(`${place.file}: no version where it is looked for (${String(place.pattern)})`)
    else if (said !== version) findings.push(`${place.file} carries ${said}, and ${BACKEND} ${String(version)}: make version VERSION=${String(version)}`)
  }
  for (const file of DOCUMENTS) {
    const said = JSON.parse(readFileSync(file, 'utf8')).info?.version
    if (said !== version) findings.push(`${file} carries ${String(said)}, and ${BACKEND} ${String(version)}: make openapi, then make api-reference`)
  }
  report(`every place carries the version ${String(version)}: ${String(PLACES.length + DOCUMENTS.length)} of them, in ${String(new Set(PLACES.map(({ file }) => file)).size + DOCUMENTS.length)} files`, findings)
} else if (first !== undefined && VERSION.test(first) && into !== undefined) {
  const written = new Map()
  for (const place of PLACES) {
    const text = written.get(place.file) ?? readFileSync(place.file, 'utf8')
    if (!place.pattern.test(text)) {
      findings.push(`${place.file}: no version where it is looked for (${String(place.pattern)})`)
      continue
    }
    written.set(place.file, text.replace(place.pattern, (_, before, _said, after) => `${before}${first}${after}`))
  }
  if (findings.length === 0) for (const [file, text] of written) writeFileSync(`${into}/${file}`, text)
  report(`the version ${first} written in ${String(PLACES.length)} places, in ${String(written.size)} files; the API's document comes from the API`, findings)
} else {
  console.error('usage: version.mjs --check | version.mjs <major.minor.patch> --into <folder>')
  process.exitCode = 2
}
