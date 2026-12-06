// Terraform for the cloud's checks (docs/operations/cloud.md, ADR 253), inside their container (check-cloud in
// compose.yaml): the program and the providers LOCALBIN holds, in an environment made here from nothing, so that no
// variable of whoever runs the checks reaches Terraform.
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { mkdirSync, readFileSync } from 'node:fs'
import { createInterface } from 'node:readline'

// The environment's sizes (ADR 251): each is a file of values, and every check runs with both.
export const sizes = ['small', 'production']

const programs = '/programs'
const pinned = Object.fromEntries(
  [...readFileSync('/repository/deploy/cluster/tools.env', 'utf8').matchAll(/^([A-Z0-9_]+)=(\S+)$/gm)].map((line) => line.slice(1)),
)

// The cloud environment of a copy of the repository: the repository itself, or the one the bites change.
export class Environment {
  constructor(root, data) {
    mkdirSync(data, { recursive: true })
    this.folder = `${root}/deploy/terraform/environments/aws`
    this.variables = {
      HOME: '/tmp',
      PATH: '/usr/bin:/bin',
      CHECKPOINT_DISABLE: '1',
      TF_CLI_CONFIG_FILE: '/repository/deploy/terraform/terraform.rc',
      TF_DATA_DIR: data,
      TF_IN_AUTOMATION: 'true',
      TF_VAR_repository: root,
      TF_VAR_rollouts_chart: `${programs}/argo-rollouts-${pinned.ARGO_ROLLOUTS_CHART_VERSION}.tgz`,
    }
  }

  // Runs Terraform, gives each line it writes to whoever reads, and answers how it ended.
  async run(args, read) {
    const terraform = spawn(`${programs}/terraform-${pinned.TERRAFORM_VERSION}`, [`-chdir=${this.folder}`, ...args], {
      env: this.variables,
      stdio: ['ignore', 'pipe', 'inherit'],
    })
    const lines = createInterface({ input: terraform.stdout }).on('line', read)
    const [[code]] = await Promise.all([once(terraform, 'close'), once(lines, 'close')])
    return code
  }

  // The providers of the lock file, from the folder they are in and nowhere else, and no state.
  async init() {
    const said = []
    const code = await this.run(
      ['init', '-input=false', '-no-color', '-backend=false', '-lockfile=readonly', `-plugin-dir=${programs}/terraform-providers`],
      (line) => said.push(line),
    )
    if (code !== 0) throw new Error(`terraform init ended with ${code}:\n${said.join('\n')}`)
  }

  // Runs files of tests with a size's values (all of them, if none is named): how each run ended, what Terraform said of
  // it, and its plan when it is asked for; and what it said of none in particular.
  async test(size, files = [], { plans = false } = {}) {
    const runs = new Map()
    const said = []
    const code = await this.run(
      [
        'test',
        '-json',
        `-var-file=examples/${size}.tfvars`,
        ...(plans ? ['-verbose'] : []),
        ...files.map((file) => `-filter=tests/${file}.tftest.hcl`),
      ],
      (line) => {
        const message = JSON.parse(line)
        const run = runs.get(`${message['@testfile']} ${message['@testrun']}`)
        switch (message.type) {
          case 'test_abstract':
            for (const [path, names] of Object.entries(message.test_abstract)) {
              const file = path.replace(/^tests\//, '').replace(/\.tftest\.hcl$/, '')
              for (const name of names) runs.set(`${path} ${name}`, { file, name, status: 'skip', said: [] })
            }
            break
          case 'test_run':
            if (message.test_run.progress === 'complete') run.status = message.test_run.status
            break
          case 'test_plan':
            run.plan = message.test_plan
            break
          case 'diagnostic':
            if (run) run.said.push(message.diagnostic)
            else said.push(message.diagnostic)
            break
        }
      },
    )
    return { passed: code === 0, runs: [...runs.values()], said }
  }

  // What a size would create, resource by resource (tests/plan.tftest.hcl).
  async plan(size) {
    const { passed, runs, said } = await this.test(size, ['plan'], { plans: true })
    if (!passed) throw new Error(`the plan of the ${size} size failed:\n${explain([...runs.flatMap((run) => run.said), ...said])}`)
    const { plan } = runs[0]
    return {
      environment: plan.output_changes.chart_values.after.environment,
      resources: plan.resource_changes.filter((resource) => resource.mode === 'managed'),
      schemas: plan.provider_schemas,
    }
  }
}

// What Terraform said, a line for each thing.
export function explain(diagnostics) {
  return diagnostics.map(({ summary, detail }) => `      ${summary}: ${detail.replace(/\s+/g, ' ').trim()}`).join('\n')
}
