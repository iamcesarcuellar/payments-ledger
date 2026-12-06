// make cloud-test (docs/operations/cloud.md, ADR 253), inside its container: the cloud environment's tests, each module's
// and the whole's, and the rules its plan keeps, with the values of each size; the shape of its variables; and that
// nothing the repository runs names a credential, a profile or a secret of a cloud. It reads from its input the files to
// look at for that, as git lists them, each ended by a zero.
import { readFileSync } from 'node:fs'
import { named, ways } from './account.mjs'
import { rules, shape, variables } from './rules.mjs'
import { Environment, explain, sizes } from './terraform.mjs'

const started = Date.now()
let failed = false

// What holds, or what breaks it.
function check(what, broken) {
  if (broken.length === 0) return console.log(`   ${what}`)
  failed = true
  console.error(`   NOT: ${what}`)
  for (const each of broken) console.error(`      ${each}`)
}

console.log('== cloud: no account')
check('these checks have no network and no credential', ways())
const files = readFileSync(0, 'utf8').split('\0').filter(Boolean)
if (files.length === 0) throw new Error('no file to look at: the list that git gives is empty')
check(`nothing the repository runs names a credential, a profile or a secret of a cloud (${files.length} files)`, named('/repository', files))

console.log('== cloud: code')
check(shape, variables('/repository'))

const environment = new Environment('/repository', '/work/data')
await environment.init()
for (const size of sizes) {
  console.log(`== cloud: ${size}`)
  const { passed, runs, said } = await environment.test(size)
  for (const [file, of] of Map.groupBy(runs, (run) => run.file)) {
    const well = of.filter((run) => run.status === 'pass')
    if (well.length === of.length) console.log(`   ${file}: ${of.length} ${of.length === 1 ? 'test' : 'tests'}`)
    for (const run of of.filter((each) => each.status !== 'pass')) console.error(`   NOT: ${file}: ${run.name} (${run.status})\n${explain(run.said)}`)
  }
  // A warning is an error, as everywhere in make lint.
  if (said.length > 0) console.error(explain(said))
  if (!passed || said.length > 0 || runs.some((run) => run.status !== 'pass')) {
    failed = true
    continue
  }
  const plan = await environment.plan(size)
  console.log(`   the ${plan.resources.length} resources it would create:`)
  for (const [rule, broken] of Object.entries(rules)) check(rule, broken(plan))
}

console.log(`cloud: ${failed ? 'findings' : 'no finding'} (${Math.round((Date.now() - started) / 1000)} s)`)
process.exitCode = failed ? 1 : 0
