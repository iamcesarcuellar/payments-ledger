// make cloud-bites (docs/testing.md, ADR 253), inside the container of the cloud's checks: whether they bite. On a copy of
// the code in the build folder it takes away, one at a time, what protects the environment, and asks the check that
// guards it, which must fail; then it puts it back. It fails when a check did not, or when the code has changed so much
// that there is nothing to take away.
import { cpSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { dirname } from 'node:path'
import { named } from './account.mjs'
import { cost, differences, old } from './cost.mjs'
import { rules, shape, variables } from './rules.mjs'
import { Environment } from './terraform.mjs'

const root = '/work/bites/repository'
const aws = 'deploy/terraform/environments/aws'
const module = (name) => `deploy/terraform/modules/aws-${name}/main.tf`

// Code added to a file that is there.
const added = (file, text) => ({ file, from: /$(?![\s\S])/, to: () => `\n${text}\n` })

// What is taken away, where, and what must fail: a run of a file of tests, a rule of the whole plan, the shape of the
// variables, the search for a cloud's credentials, or the cost. A run fails because something it asserts is not so; where
// Terraform or Helm refuse the change before that, what they must say.
const bites = [
  ["the database's encryption", { file: module('database'), from: 'storage_encrypted = true', to: 'storage_encrypted = false' }, { test: 'database', run: 'the_database_is_encrypted' }],
  ["the database's TLS", { file: module('database'), from: '"rds.force_ssl"\n    value = "1"', to: '"rds.force_ssl"\n    value = "0"' }, { test: 'database', run: 'the_database_is_encrypted' }],
  ["the database's private address", { file: module('database'), from: 'publicly_accessible    = false', to: 'publicly_accessible    = true' }, { test: 'database', run: 'the_database_is_reached_from_the_cluster_alone' }],
  ["the database's closed port", { file: module('database'), from: 'referenced_security_group_id = var.clients_security_group_id', to: 'cidr_ipv4                    = "0.0.0.0/0"' }, { test: 'database', run: 'the_database_is_reached_from_the_cluster_alone' }],
  ["the database's copies", { file: module('database'), from: 'backup_retention_period  = var.database.backup_days', to: 'backup_retention_period  = 0' }, { test: 'database', run: 'the_database_is_copied_every_night' }],
  ["the database's protection against deletion", { file: module('database'), from: 'deletion_protection       = var.protected', to: 'deletion_protection       = false' }, { test: 'database', run: 'a_protected_database_is_not_deleted_by_mistake' }],
  ["the password that stays out of the state", { file: module('database'), from: 'password_wo         = var.admin_password', to: 'password            = var.admin_password' }, { test: 'database', refused: 'Invalid use of ephemeral value' }],

  ["Kafka's TLS", { file: module('kafka'), from: 'client_broker = "TLS"', to: 'client_broker = "TLS_PLAINTEXT"' }, { test: 'kafka', run: 'kafka_is_encrypted' }],
  ["the key of Kafka's disks", { file: module('kafka'), from: 'encryption_at_rest_kms_key_arn = var.key_arn', to: 'encryption_at_rest_kms_key_arn = "arn:aws:kms:us-east-2:000000000000:alias/aws/kafka"' }, { test: 'kafka', run: 'kafka_is_encrypted' }],
  ["Kafka's users", { file: module('kafka'), from: 'unauthenticated = false', to: 'unauthenticated = true' }, { test: 'kafka', run: 'kafka_asks_for_a_user' }],
  ["Kafka's private addresses", { file: module('kafka'), from: 'type = "DISABLED"', to: 'type = "SERVICE_PROVIDED_EIPS"' }, { test: 'kafka', run: 'kafka_is_reached_from_the_cluster_alone' }],
  ["the leader that has every event", { file: module('kafka'), from: 'unclean.leader.election.enable=false', to: 'unclean.leader.election.enable=true' }, { test: 'kafka', run: 'no_event_is_lost_when_a_broker_goes_away' }],

  ["the control plane closed but to its operators", { file: module('cluster'), from: 'public_access_cidrs     = var.operators.cidrs', to: 'public_access_cidrs     = ["0.0.0.0/0"]' }, { test: 'cluster', run: 'the_control_plane_is_open_to_its_operators_alone' }],
  ["the key of the cluster's Secrets", { file: module('cluster'), from: 'resources = ["secrets"]', to: 'resources = []' }, { test: 'cluster', run: 'the_cluster_is_encrypted' }],
  ["the encryption of the nodes' disks", { file: module('cluster'), from: 'encrypted             = true', to: 'encrypted             = false' }, { test: 'cluster', run: 'the_cluster_is_encrypted' }],
  ["the audit of the control plane", { file: module('cluster'), from: '["api", "audit", "authenticator", "controllerManager", "scheduler"]', to: '["api"]' }, { test: 'cluster', run: 'everything_the_control_plane_does_is_logged' }],
  ["the nodes' identity kept from the pods", { file: module('cluster'), from: 'http_tokens                 = "required"', to: 'http_tokens                 = "optional"' }, { test: 'cluster', run: 'no_pod_takes_the_nodes_identity' }],
  ["the nodes' least permissions", { file: module('cluster'), from: 'toset(["AmazonEKSWorkerNodePolicy", ', to: 'toset(["AdministratorAccess", "AmazonEKSWorkerNodePolicy", ' }, { test: 'cluster', run: 'no_pod_takes_the_nodes_identity' }],
  ["the pods' network policies", { file: module('cluster'), from: 'enableNetworkPolicy = "true"', to: 'enableNetworkPolicy = "false"' }, { test: 'cluster', run: 'the_network_policies_are_enforced' }],

  ["the keys' least permissions", { file: module('key'), from: 'Action    = concat(local.administration, local.use)', to: 'Action    = "kms:*"' }, { test: 'key', run: 'a_key_gives_nobody_more_than_it_says' }],
  ["the keys' rotation", { file: module('key'), from: 'enable_key_rotation     = true', to: 'enable_key_rotation     = false' }, { test: 'key', run: 'a_key_rotates_and_can_be_recovered' }],
  ["the key of the secrets", { file: module('secrets'), from: 'name                    = "${var.name}/${each.key}"\n  kms_key_id              = var.key_arn', to: 'name                    = "${var.name}/${each.key}"' }, { test: 'secrets', run: 'the_secrets_are_encrypted' }],
  ["the least permission on Kafka's secrets", { file: module('secrets'), from: 'Action    = "secretsmanager:GetSecretValue"', to: 'Action    = "secretsmanager:*"' }, { test: 'secrets', run: 'kafka_reads_its_users_and_nothing_else' }],
  ["the sealing keys drawn only once", { file: module('secrets'), from: 'secret_string_wo_version = 1', to: 'secret_string_wo_version = local.revisions[each.key]' }, { test: 'secrets', run: 'a_sealing_key_is_drawn_once' }],

  ["the key of the logs", { file: module('logs'), from: '  kms_key_id        = var.key_arn\n', to: '' }, { test: 'logs', run: 'the_records_are_encrypted_and_end' }],
  ["the closed bucket of the logs", { file: module('logs'), from: 'block_public_policy     = true', to: 'block_public_policy     = false' }, { test: 'logs', run: 'the_records_are_closed_to_the_public' }],

  ["the data's private addresses", { file: module('network'), from: /(for_each = local\.data\n(?:\n| .*\n)*?  map_public_ip_on_launch = )false/, to: (_, before) => `${before}true` }, { test: 'network', run: 'nothing_gets_a_public_address_by_itself' }],
  ["the data's subnets with no way out", { file: module('network'), from: 'route_table_id = aws_route_table.data.id', to: 'route_table_id = aws_route_table.public.id' }, { test: 'network', run: 'the_data_have_no_way_out' }],
  ["the nodes' subnets with no way in", { file: module('network'), from: 'nat_gateway_id         = aws_nat_gateway.nat[each.value].id', to: 'gateway_id             = aws_internet_gateway.network.id' }, { test: 'network', run: 'the_nodes_go_out_and_nobody_comes_in' }],
  ["the record of the network's connections", { file: module('network'), from: 'traffic_type             = "ALL"', to: 'traffic_type             = "REJECT"' }, { test: 'network', run: 'every_connection_is_recorded' }],

  ["the images' tags written once", { file: module('registry'), from: '"IMMUTABLE"', to: '"MUTABLE"' }, { test: 'registry', run: 'a_tag_is_written_once' }],
  ["the images' scan", { file: module('registry'), from: 'scan_on_push = true', to: 'scan_on_push = false' }, { test: 'registry', run: 'the_images_are_scanned_and_encrypted' }],

  ["the entrance's versions of TLS", { file: module('entrance'), from: 'ELBSecurityPolicy-TLS13-1-2-Res-PQ-2025-09', to: 'ELBSecurityPolicy-2016-08' }, { test: 'entrance', run: 'the_way_in_is_https_alone' }],
  ["the TLS behind the load balancer", { file: module('entrance'), from: 'protocol           = "TLS"', to: 'protocol           = "TCP"' }, { test: 'entrance', run: 'it_is_encrypted_as_far_as_the_nodes' }],
  ["the record of the entrance's connections", { file: module('entrance'), from: 'enabled = true', to: 'enabled = false' }, { test: 'entrance', run: 'every_connection_is_recorded' }],

  ["the restricted pods", { file: module('workloads'), from: '"pod-security.kubernetes.io/enforce"         = "restricted"', to: '"pod-security.kubernetes.io/enforce"         = "privileged"' }, { test: 'workloads', run: 'the_product_runs_restricted' }],
  ["the check that the database is the database", { file: module('workloads'), from: 'sslmode=verify-full', to: 'sslmode=prefer' }, { test: 'workloads', run: 'everything_it_reaches_is_over_tls' }],
  ["the services' TLS to Kafka", { file: module('workloads'), from: 'protocol          = "SASL_SSL"', to: 'protocol          = "PLAINTEXT"' }, { test: 'workloads', run: 'everything_it_reaches_is_over_tls' }],
  ["the images' digests", { file: module('workloads'), from: 'digest = digest }', to: 'digest = "" }' }, { test: 'workloads', run: 'the_images_are_the_accounts_own' }],

  ["a secret the chart asks for", { file: module('workloads'), from: 'key = "api-kafka-password"', to: 'key = "kafka-password"' }, { test: 'environment', run: 'the_chart_gets_everything_it_asks_for' }],
  ["a value the chart asks for", { file: module('workloads'), from: '      ledgerActiveKey = var.active_keys.ledger\n', to: '' }, { test: 'environment', run: 'the_chart_gets_everything_it_asks_for', refused: "values don't meet the specifications of the schema" }],
  ["the production size's protection", { file: `${aws}/examples/production.tfvars`, from: 'protected = true', to: 'protected = false' }, { test: 'environment', run: 'the_production_size_is_spread_and_protected' }],
  ["the production size's way out in each zone", { file: `${aws}/examples/production.tfvars`, from: 'nat_gateways = 3', to: 'nat_gateways = 1' }, { test: 'environment', run: 'the_production_size_is_spread_and_protected' }],

  ["a resource's tags", { file: module('database'), from: 'subnet_ids  = var.subnets\n  tags        = var.tags', to: 'subnet_ids  = var.subnets' }, { rule: 'every resource says its product and its environment' }],
  [
    "a permission's limits, with a wildcard",
    added(module('cluster'), 'resource "aws_iam_role_policy" "more" {\n  role   = aws_iam_role.nodes.name\n  policy = jsonencode({ Version = "2012-10-17", Statement = [{ Effect = "Allow", Action = "s3:*", Resource = "*" }] })\n}'),
    { rule: 'no permission has a wildcard' },
  ],
  ["the folder the log service is kept to", { file: module('logs'), from: '${aws_s3_bucket.logs.arn}/${folder}/AWSLogs/${var.account_id}/*', to: '${aws_s3_bucket.logs.arn}/*' }, { rule: 'no permission has a wildcard' }],
  [
    "the nodes' closed ports",
    added(`${aws}/main.tf`, 'resource "aws_vpc_security_group_ingress_rule" "more" {\n  security_group_id = module.cluster.nodes_security_group_id\n  cidr_ipv4         = "0.0.0.0/0"\n  ip_protocol       = "tcp"\n  from_port         = 22\n  to_port           = 22\n  tags              = local.tags\n}'),
    { rule: 'nothing is reached but as it is written' },
  ],
  ["the only way in", added(`${aws}/main.tf`, 'resource "aws_eip" "more" {\n  domain = "vpc"\n  tags   = local.tags\n}'), { rule: 'nothing but the way in and the way out has a public address' }],
  ["the encryption of a disk written tomorrow", added(`${aws}/main.tf`, 'resource "aws_ebs_volume" "more" {\n  availability_zone = "us-east-2a"\n  size              = 1\n  encrypted         = false\n  tags              = local.tags\n}'), { rule: 'everything that is kept is encrypted' }],
  ["the state with no secret in it", added(`${aws}/main.tf`, 'resource "tls_private_key" "more" {\n  algorithm = "ED25519"\n}'), { rule: 'no secret is in the plan' }],
  ["the cost that is always written", { file: `${aws}/variables.tf`, from: 'description = "How many days every log is kept."', to: 'description = "How many days every log is kept."\n  default     = 731' }, { rule: shape }],

  ["the workflows with no secret of a cloud", added('.github/workflows/ci.yml', 'env:\n  CLOUD: ${{ secrets.CLOUD_KEY }}'), { account: 'names a secret' }],
  ["the commands with no profile of a cloud", { file: 'deploy/cloud/apply.sh', from: null, to: ['export AWS', 'PROFILE=demo\n'].join('_') }, { account: "names a cloud's credential variable" }],
  ["the code with no profile of a cloud", { file: `${aws}/main.tf`, from: '  region              = var.region\n', to: '  region              = var.region\n  profile             = "demo"\n' }, { account: 'names an identity of a provider' }],

  ["the cost of what there is", { file: `${aws}/examples/small.tfvars`, from: 'count       = 2', to: 'count       = 3' }, { costs: 'the cost the document says' }],
  ["the cost of every resource", added(`${aws}/main.tf`, 'resource "aws_ebs_volume" "more" {\n  availability_zone = "us-east-2a"\n  size              = 1\n  encrypted         = true\n  tags              = local.tags\n}'), { costs: 'the cost the document says' }],
  ["the prices of these days", { file: 'deploy/cloud/prices.json', from: /"taken": "[0-9-]+"/, to: () => '"taken": "2026-01-01"' }, { costs: 'the age of the prices' }],
]

// Changes a file of the copy, and gives how to put it back.
function change({ file, from, to }) {
  const path = `${root}/${file}`
  if (from === null) {
    mkdirSync(dirname(path), { recursive: true })
    writeFileSync(path, to)
    return () => rmSync(path)
  }
  const text = readFileSync(path, 'utf8')
  const times = typeof from === 'string' ? text.split(from).length - 1 : [...text.matchAll(new RegExp(from, 'g'))].length
  if (times !== 1) throw new Error(`${file} says ${times} times, and not once: ${from}`)
  writeFileSync(path, text.replace(from, typeof to === 'string' ? () => to : to))
  return () => writeFileSync(path, text)
}

// What the check that guards it says, or nothing when it does not fail.
async function bitten(environment, file, { test, run: name, refused, rule, account, costs }) {
  if (account) return named(root, [file]).find((found) => found.endsWith(account))
  if (costs === 'the age of the prices') return old(root, new Date())
  if (costs) {
    const tables = await cost(root, environment).then(({ tables }) => tables, (error) => error.message)
    return typeof tables === 'string' ? tables : differences(root, tables)[0]
  }
  if (rule === shape) return variables(root)[0]
  if (rule) return rules[rule](await environment.plan('production'))[0]
  const { runs } = await environment.test('production', [test])
  return runs
    .filter((run) => (name === undefined || run.name === name) && run.status === (refused ? 'error' : 'fail'))
    .flatMap((run) => run.said.map(({ summary, detail }) => (refused ? `${summary}: ${detail}` : detail).replace(/\s+/g, ' ').trim()))
    .find((said) => refused === undefined || said.includes(refused))
}

const started = Date.now()
rmSync('/work/bites', { recursive: true, force: true })
for (const part of ['deploy', '.github', 'compose.yaml', 'docs/operations']) cpSync(`/repository/${part}`, `${root}/${part}`, { recursive: true })
const environment = new Environment(root, '/work/bites/data')
await environment.init()

let missed = 0
for (const [what, changed, guard] of bites) {
  const back = change(changed)
  try {
    const said = await bitten(environment, changed.file, guard)
    const check = guard.account ? 'the search for credentials' : (guard.costs ?? guard.rule ?? `${guard.test}: ${guard.run ?? 'Terraform refuses it'}`)
    if (said === undefined) missed += 1
    console.log(`   ${said === undefined ? 'DID NOT BITE' : 'taken away'}: ${what}\n      ${check}\n      ${said ?? 'it did not fail'}`)
  } finally {
    back()
  }
}
rmSync('/work/bites', { recursive: true, force: true })
const seconds = Math.round((Date.now() - started) / 1000)
console.log(
  missed === 0
    ? `cloud bites: ${bites.length} things taken away, one at a time, and the check that guards each one failed (${seconds} s)`
    : `cloud bites: ${missed} of ${bites.length} things taken away without a check that failed (${seconds} s)`,
)
process.exitCode = missed === 0 ? 0 : 1
