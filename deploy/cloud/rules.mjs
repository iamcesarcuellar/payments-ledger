// The rules that hold for all of the cloud environment (docs/operations/cloud.md, ADR 253). A module's tests say what the
// module does; these say what nothing may do, a resource written tomorrow in a module of its own included: they read the
// plan of the whole environment, every resource it would create, as Terraform's tests draw it. Each gives the places
// that break it.
import { readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'

const product = 'payments-ledger'

// The text of the secrets the tests make up (tests/mocks/aws): no plan may hold it.
const madeUp = 'the-value-of-a-secret-that-no-plan-may-hold'

// Each resource's value at any depth, with the name it is under.
function* values(value, name = '') {
  yield [name, value]
  if (Array.isArray(value)) for (const inner of value) yield* values(inner, name)
  else if (value !== null && typeof value === 'object') for (const [key, inner] of Object.entries(value)) yield* values(inner, key)
}

const all = (value) => (value === undefined ? [] : [value].flat())
const after = (resource) => resource.change.after ?? {}
const aws = ({ resources }) => resources.filter(({ type }) => type.startsWith('aws_'))
const ofType = ({ resources }, type) => resources.filter((resource) => resource.type === type)

// The policies a resource carries, wherever it carries them.
function policies(resource) {
  return [...values(after(resource))].flatMap(([, value]) => {
    if (typeof value !== 'string' || !value.startsWith('{')) return []
    try {
      return all(JSON.parse(value).Statement)
    } catch {
      return []
    }
  })
}

// The policies of AWS's own that the services ask for (ADR 252): what each allows is AWS's to say.
const theirs = new Set([
  'arn:aws:iam::aws:policy/AmazonEKSClusterPolicy',
  'arn:aws:iam::aws:policy/AmazonEKSWorkerNodePolicy',
  'arn:aws:iam::aws:policy/AmazonEC2ContainerRegistryPullOnly',
  'arn:aws:iam::aws:policy/AmazonEKS_CNI_Policy',
  'arn:aws:eks::aws:cluster-access-policy/AmazonEKSClusterAdminPolicy',
])

// Who reaches whom, over TCP, and nothing else does (ADR 242): the tests name each security group.
const doors = new Set([
  'into sg-entrance on 443 from the clients',
  'out of sg-entrance on 30704 to sg-nodes',
  'into sg-nodes on 30704 from sg-entrance',
  'into sg-database on 5432 from sg-nodes',
  'into sg-kafka on 9096 from sg-nodes',
])

export const rules = {
  'every resource says its product and its environment': (plan) =>
    aws(plan).flatMap((resource) => {
      const { attributes } = plan.schemas[resource.provider_name].resource_schemas[resource.type].block
      const tags = [...('tags' in attributes ? [after(resource).tags] : []), ...all(after(resource).tag_specifications).map((each) => each.tags)]
      const says = tags.every((each) => each?.Product === product && each?.Environment === plan.environment)
      return says ? [] : [`${resource.address} does not`]
    }),

  'no permission has a wildcard': (plan) => [
    ...aws(plan).flatMap((resource) =>
      policies(resource)
        .filter((statement) => statement.Effect !== 'Deny')
        .flatMap((statement) => {
          const said = `${resource.address}${statement.Sid ? ` (${statement.Sid})` : ''}`
          const found = []
          if (['NotAction', 'NotResource', 'NotPrincipal'].some((key) => key in statement)) found.push(`${said} allows everything but something`)
          if (all(statement.Action).some((action) => action.includes('*'))) found.push(`${said} allows ${all(statement.Action).join(', ')}`)
          if (JSON.stringify(statement.Principal ?? '').includes('*')) found.push(`${said} allows anybody`)
          // In a key's own policy, "*" is the key; in the bucket's, a service writes under its own folder of this account.
          const every = all(statement.Resource).filter(
            (what) => what.includes('*') && !(resource.type === 'aws_kms_key' && what === '*') && !/^arn:aws:s3:::[^*]+\/AWSLogs\/[0-9]{12}\/\*$/.test(what),
          )
          if (every.length > 0) found.push(`${said} allows it on ${every.join(', ')}`)
          return found
        }),
    ),
    ...aws(plan)
      .flatMap((resource) => [...values(after(resource))].filter(([name, value]) => /^(?:managed_)?policy_arns?$/.test(name) && typeof value === 'string').map(([, value]) => [resource, value]))
      .filter(([, policy]) => !theirs.has(policy))
      .map(([resource, policy]) => `${resource.address} takes ${policy}`),
    // A role is lent for an hour; a user's key is for ever.
    ...aws(plan)
      .filter(({ type }) => /^aws_iam_(?:access_key|group|user)/.test(type))
      .map((resource) => `${resource.address} is an identity with a key of its own`),
  ],

  'nothing is reached but as it is written': (plan) => {
    const opened = aws(plan)
      .filter(({ type }) => /^aws_vpc_security_group_(?:ingress|egress)_rule$/.test(type))
      .map((resource) => {
        const { security_group_id, ip_protocol, from_port, to_port, referenced_security_group_id, cidr_ipv4, cidr_ipv6, prefix_list_id } = after(resource)
        const into = resource.type.includes('ingress')
        const peer = referenced_security_group_id ?? (into && security_group_id === 'sg-entrance' ? 'the clients' : (cidr_ipv4 ?? cidr_ipv6 ?? prefix_list_id))
        const port = ip_protocol === 'tcp' && from_port === to_port ? from_port : `${ip_protocol} ${from_port} to ${to_port}`
        return [resource, `${into ? 'into' : 'out of'} ${security_group_id} on ${port} ${into ? 'from' : 'to'} ${peer}`]
      })
    const written = new Set(opened.map(([, door]) => door))
    return [
      ...opened.filter(([, door]) => !doors.has(door)).map(([resource, door]) => `${resource.address} opens ${door}`),
      ...[...doors].filter((door) => !written.has(door)).map((door) => `nothing opens ${door}`),
      ...[...ofType(plan, 'aws_security_group'), ...ofType(plan, 'aws_default_security_group')]
        .filter((resource) => all(after(resource).ingress).length + all(after(resource).egress).length > 0)
        .map((resource) => `${resource.address} opens something by itself`),
      ...ofType(plan, 'aws_security_group_rule').map((resource) => `${resource.address} is a rule of the old kind`),
    ]
  },

  'nothing but the way in and the way out has a public address': (plan) => [
    ...aws(plan).flatMap((resource) =>
      [...values(after(resource))]
        .filter(([name, value]) => /^(?:publicly_accessible|associate_public_ip_address|map_public_ip_on_launch|assign_public_ip)$/.test(name) && String(value) === 'true')
        .map(([name]) => `${resource.address} says ${name}`),
    ),
    ...ofType(plan, 'aws_lb')
      .filter((resource) => !after(resource).internal && resource.address !== 'module.entrance.aws_lb.entrance')
      .map((resource) => `${resource.address} is another way in`),
    ...ofType(plan, 'aws_eip')
      .filter((resource) => !resource.address.startsWith('module.network.aws_eip.nat['))
      .map((resource) => `${resource.address} is another address`),
    ...aws(plan)
      .filter((resource) => [...values(after(resource))].some(([name, value]) => name === 'public_access_cidrs' && all(value).some((cidr) => cidr.endsWith('/0'))))
      .map((resource) => `${resource.address} answers to everybody`),
  ],

  'everything that is kept is encrypted': (plan) => [
    ...aws(plan).flatMap((resource) =>
      [...values(after(resource))]
        .filter(([name, value]) => /^(?:storage_encrypted|encrypted|at_rest_encryption_enabled|in_cluster)$/.test(name) && String(value) !== 'true')
        .map(([name]) => `${resource.address} says ${name} = false`),
    ),
    ...['aws_cloudwatch_log_group', 'aws_secretsmanager_secret', 'aws_db_instance']
      .flatMap((type) => ofType(plan, type))
      .filter((resource) => !after(resource).kms_key_id)
      .map((resource) => `${resource.address} has no key of the account's`),
    ...(ofType(plan, 'aws_s3_bucket').length === ofType(plan, 'aws_s3_bucket_server_side_encryption_configuration').length
      ? []
      : ['a bucket is not said how to encrypt what it keeps']),
  ],

  'no secret is in the plan': (plan) =>
    plan.resources.flatMap((resource) => {
      // What would write one in the state, whatever the plan says of it.
      if (['random_password', 'random_string', 'tls_private_key', 'aws_iam_access_key'].includes(resource.type)) return [`${resource.address} keeps one in the state`]
      if (JSON.stringify(resource).includes(madeUp)) return [`${resource.address} holds one`]
      const kept = [...values(after(resource))].find(
        ([name, value]) => /^(?:password|master_password|secret_string|secret_binary|private_key|private_key_pem|auth_token)$/.test(name) && value !== null,
      )
      return kept ? [`${resource.address} says its ${kept[0]}`] : []
    }),
}

// The folders of code the cloud environment is made of: its own, and every module it reaches from there.
function folders(folder, found = new Set()) {
  if (!found.has(folder)) {
    found.add(folder)
    for (const [, text] of sources(folder)) {
      for (const [, module] of text.matchAll(/^ {2}source\s+= "(\.[^"]+)"$/gm)) folders(join(folder, module), found)
    }
  }
  return [...found]
}

const sources = (folder) =>
  readdirSync(folder)
    .filter((file) => file.endsWith('.tf'))
    .map((file) => [file, readFileSync(join(folder, file), 'utf8')])

export const shape = 'every variable has a type, a description and a validation, and none of the cloud has a value by default'

// The variables of that code that break it. A yes or no that cannot be left empty needs no other validation.
export function variables(root) {
  const terraform = `${root}/deploy/terraform`
  return folders(`${terraform}/environments/aws`).flatMap((folder) =>
    sources(folder).flatMap(([file, text]) =>
      [...text.matchAll(/^variable "(\w+)" \{\n([\s\S]*?)^\}/gm)].flatMap(([, name, body]) => {
        const says = (argument) => new RegExp(`^ {2}${argument}\\b`, 'm').test(body)
        const where = `${join(folder, file).slice(terraform.length + 1)}: ${name}`
        const validated = says('validation') || (/^ {2}type\s+= bool$/m.test(body) && /^ {2}nullable\s+= false$/m.test(body))
        return [
          ...['type', 'description'].filter((argument) => !says(argument)).map((argument) => `${where} has no ${argument}`),
          ...(validated ? [] : [`${where} has no validation`]),
          ...(/\/(?:environments\/aws|modules\/aws-\w+)$/.test(folder) && says('default') ? [`${where} has a value by default`] : []),
        ]
      }),
    ),
  )
}
