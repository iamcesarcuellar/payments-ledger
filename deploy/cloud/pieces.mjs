// What of the cloud environment costs money (docs/operations/cloud-cost.md, ADR 254): for each type of resource a size
// would create, what AWS charges for it, how much of that a month and which price of its lists is its own. How much
// travels and how much is written, which no plan says, is assumed (deploy/cloud/assumptions.json). A type that is neither
// here nor among the ones that cost nothing is an error: no resource is added without saying what it costs.

// Where the prices are of: the region, as the environment names it and as the lists do.
export const region = 'us-east-2'
const listed = 'USE2'

// A price, by the row of the lists it is in: a service's list, a type of usage and an operation.
const price = (service, usage, operation = '') => ({ service, usage, operation })
export const key = ({ service, usage, operation }) => [service, usage, operation].filter(Boolean).join(' ')

const machine = (type) => price('AmazonEC2', `${listed}-BoxUsage:${type}`, 'RunInstances')
const database = (type, twoZones) => price('AmazonRDS', `${listed}-${twoZones ? 'Multi-AZUsage' : 'InstanceUsage'}:${type}`, 'CreateDBInstance:0014')
const databaseDisk = (twoZones) => price('AmazonRDS', `${listed}-RDS:${twoZones ? 'Multi-AZ-' : ''}GP3-Storage`, 'CreateDBInstance:0014')
const broker = (type) => price('AmazonMSK', `${listed}-${type.replace(/^k/, 'K')}`, 'RunBroker')
const address = price('AmazonVPC', `${listed}-PublicIPv4:InUseAddress`)
const logs = price('AmazonCloudWatch', `${listed}-DataProcessing-Bytes`, 'PutLogEvents')

// The price is right only while a resource is as it is counted here.
function only(what, is, counted) {
  if (is !== counted) throw new Error(`the cost counts ${what} as ${counted}, and the environment says ${is}: deploy/cloud/pieces.mjs`)
}

// How many days' worth of what is written in a month is kept at once, in months.
const months = (days) => (days * 12) / 365

// By type, what all the resources of that type cost: the piece of the environment they belong to, what is charged, how
// much a month, in which unit, and its price. The assumed ones are charged by use, and the others by the hour or by the
// size, used or not. a is what is assumed for the size, and one gives the only resource of another type.
const charged = {
  aws_eks_cluster([cluster], { a }) {
    only("Kubernetes's support", cluster.upgrade_policy[0].support_type, 'STANDARD')
    return [['Kubernetes', 'The control plane', a.hours, 'hours', price('AmazonEKS', `${listed}-AmazonEKS-Hours:perCluster`, 'CreateOperation')]]
  },
  aws_eks_node_group([nodes], { a }) {
    only('the nodes', nodes.capacity_type, 'ON_DEMAND')
    const [{ desired_size: count }] = nodes.scaling_config
    const [type] = nodes.instance_types
    return [
      ['Nodes', `${count} machines \`${type}\``, count * a.hours, 'hours', machine(type)],
      ['Nodes', 'Their processors, above their share', a.burst, 'processor-hours', price('AmazonEC2', `${listed}-CPUCredits:t3`, 'T3CPUCredits'), 'assumed'],
    ]
  },
  aws_launch_template([template], { one }) {
    const [{ ebs }] = template.block_device_mappings
    const [{ desired_size: count }] = one('aws_eks_node_group').scaling_config
    return [['Nodes', `Their disks, of ${ebs[0].volume_size} GB`, count * ebs[0].volume_size, 'GB a month', price('AmazonEC2', `${listed}-EBS:VolumeUsage.${ebs[0].volume_type}`)]]
  },
  aws_db_instance([one], { a }) {
    only("the database's disk", one.storage_type, 'gp3')
    return [
      ['PostgreSQL', `\`${one.instance_class}\`, in ${one.multi_az ? 'two zones' : 'one zone'}`, a.hours, 'hours', database(one.instance_class, one.multi_az)],
      ['PostgreSQL', `Its disk${one.multi_az ? ', in each zone' : ''}`, one.allocated_storage, 'GB a month', databaseDisk(one.multi_az)],
      ['PostgreSQL', "Its copies, beyond the disk's size", a.copies, 'GB a month', price('AmazonRDS', `${listed}-RDS:ChargedBackupUsage`, 'CreateDBInstance:0014'), 'assumed'],
    ]
  },
  aws_msk_cluster([kafka], { a }) {
    const count = kafka.number_of_broker_nodes
    const [{ instance_type: type, storage_info: disks }] = kafka.broker_node_group_info
    const [{ volume_size: size }] = disks[0].ebs_storage_info
    return [
      ['Kafka', `${count} brokers \`${type}\``, count * a.hours, 'hours', broker(type)],
      ['Kafka', `Their disks, of ${size} GB`, count * size, 'GB a month', price('AmazonMSK', `${listed}-Kafka.Storage.GP2`, 'RunVolume')],
    ]
  },
  aws_lb([balancer], { a }) {
    only('the load balancer', balancer.load_balancer_type, 'network')
    return [
      ['Way in', 'The load balancer', a.hours, 'hours', price('AWSELB', `${listed}-LoadBalancerUsage`, 'LoadBalancing:Network')],
      ['Way in', 'A public address in each zone', balancer.subnets.length * a.hours, 'hours', address],
      ['Way in', 'What it carries', a.balancer * a.hours, 'unit-hours', price('AWSELB', `${listed}-LCUUsage`, 'LoadBalancing:Network'), 'assumed'],
    ]
  },
  aws_nat_gateway(gateways, { a }) {
    return [
      ['Way out', `${gateways.length} NAT ${gateways.length === 1 ? 'gateway' : 'gateways'}`, gateways.length * a.hours, 'hours', price('AmazonEC2', `${listed}-NatGateway-Hours`, 'NatGateway')],
      ['Way out', 'What goes through', a.nat, 'GB', price('AmazonEC2', `${listed}-NatGateway-Bytes`, 'NatGateway'), 'assumed'],
    ]
  },
  aws_eip: (addresses, { a }) => [['Way out', 'A public address for each', addresses.length * a.hours, 'hours', address]],
  aws_vpc: (_, { a }) => [
    ['Traffic', 'To the internet', a.internet, 'GB', price('AWSDataTransfer', `${listed}-DataTransfer-Out-Bytes`), 'assumed'],
    ['Traffic', 'Between zones, out of one and into the other', 2 * a.zones, 'GB', price('AWSDataTransfer', `${listed}-DataTransfer-Regional-Bytes`), 'assumed'],
  ],
  aws_kms_key: (keys, { a }) => [
    ['Keys and secrets', 'Keys', keys.length, 'keys', price('awskms', `${region}-KMS-Keys`)],
    ['Keys and secrets', 'What is asked of them', a.keyRequests, 'requests', price('awskms', `${region}-KMS-Requests`), 'assumed'],
  ],
  aws_secretsmanager_secret: (secrets, { a }) => [
    ['Keys and secrets', 'Secrets', secrets.length, 'secrets', price('AWSSecretsManager', `${listed}-AWSSecretsManager-Secrets`)],
    ['Keys and secrets', 'How often they are read', a.secretRequests, 'requests', price('AWSSecretsManager', `${listed}-AWSSecretsManagerAPIRequest`), 'assumed'],
  ],
  aws_ecr_repository: (_, { a }) => [['Images', 'What the registry keeps', a.images, 'GB a month', price('AmazonECR', `${listed}-TimedStorage-ByteHrs`), 'assumed']],
  aws_cloudwatch_log_group([group], { a }) {
    const kept = price('AmazonCloudWatch', `${listed}-TimedStorage-ByteHrs`)
    return [
      ['Logs', "The control plane's", a.clusterLogs, 'GB', logs, 'assumed'],
      ['Logs', "The database's", a.databaseLogs, 'GB', logs, 'assumed'],
      ['Logs', "Kafka's", a.kafkaLogs, 'GB', logs, 'assumed'],
      ['Logs', `Kept ${group.retention_in_days} days`, (a.clusterLogs + a.databaseLogs + a.kafkaLogs) * months(group.retention_in_days), 'GB a month', kept, 'assumed'],
    ]
  },
  aws_flow_log: (_, { a }) => [['Logs', "The network's connections", a.records, 'GB', price('AmazonCloudWatch', `${listed}-S3-Egress-Bytes`), 'assumed']],
  aws_s3_bucket_lifecycle_configuration([{ rule }], { a }) {
    const [{ days }] = rule[0].expiration
    return [['Logs', `The connections, kept ${days} days`, a.records * months(days), 'GB a month', price('AmazonS3', `${listed}-TimedStorage-ByteHrs`), 'assumed']]
  },

  // Free while they are of this kind.
  aws_vpc_endpoint(endpoints) {
    for (const endpoint of endpoints) only("the VPC's endpoint", endpoint.vpc_endpoint_type, 'Gateway')
    return []
  },
  kubernetes_service_v1(services) {
    for (const service of services) only('a Service of the cluster', service.spec[0].type === 'LoadBalancer' ? 'a load balancer' : 'free', 'free')
    return []
  },
}

// What AWS charges nothing for, and what runs on the nodes, which are already counted.
const free = new Set([
  ...['aws_acm_certificate', 'aws_acm_certificate_validation', 'aws_autoscaling_attachment', 'aws_db_parameter_group', 'aws_db_subnet_group'],
  ...['aws_default_security_group', 'aws_ecr_lifecycle_policy', 'aws_eks_access_entry', 'aws_eks_access_policy_association', 'aws_eks_addon'],
  ...['aws_iam_role', 'aws_iam_role_policy_attachment', 'aws_internet_gateway', 'aws_kms_alias', 'aws_lb_listener', 'aws_lb_target_group'],
  ...['aws_msk_configuration', 'aws_msk_scram_secret_association', 'aws_route', 'aws_route53_record', 'aws_route_table'],
  ...['aws_route_table_association', 'aws_s3_bucket', 'aws_s3_bucket_policy', 'aws_s3_bucket_public_access_block'],
  ...['aws_s3_bucket_server_side_encryption_configuration', 'aws_s3_bucket_versioning', 'aws_secretsmanager_secret_policy'],
  ...['aws_secretsmanager_secret_version', 'aws_security_group', 'aws_subnet', 'aws_vpc_security_group_egress_rule'],
  ...['aws_vpc_security_group_ingress_rule', 'helm_release', 'kubernetes_config_map_v1', 'kubernetes_deployment_v1'],
  ...['kubernetes_namespace_v1', 'kubernetes_network_policy_v1', 'kubernetes_pod_disruption_budget_v1', 'kubernetes_secret_v1'],
  ...['tls_self_signed_cert'],
])

// What a size costs, in lines, from its plan and what is assumed for it.
export function lines({ resources }, a) {
  const types = Map.groupBy(resources, (resource) => resource.type)
  const all = (type) => types.get(type).map((resource) => resource.change.after)
  for (const subnet of all('aws_subnet')) only('the region', subnet.availability_zone.slice(0, -1), region)
  return [...types.keys()]
    .flatMap((type) => {
      if (free.has(type)) return []
      if (!charged[type]) throw new Error(`nobody has said what ${type} costs: deploy/cloud/pieces.mjs`)
      return charged[type](all(type), { a, one: (other) => all(other)[0] })
    })
    .map(([piece, what, amount, unit, its, assumed]) => ({ piece, what, amount, unit, price: its, assumed: assumed !== undefined }))
    .filter((line) => line.amount > 0)
}

// What would make the heaviest pieces of each size cheaper, and what would be lost. less gives what a month of some
// machines costs more than a month of others.
export const cheaper = {
  small: {
    Nodes: {
      prices: [machine('t3.large'), machine('t3.medium')],
      say: (less) =>
        `Three machines \`t3.medium\` in place of two \`t3.large\`: ${less([2, machine('t3.large')], [3, machine('t3.medium')])} less, with 12 GB of memory in all and not 16, which two versions at once would almost fill.`,
    },
    Kubernetes: { prices: [], say: () => 'Nothing but turning it off: the control plane has one price, whatever its size.' },
    Kafka: { prices: [], say: () => 'A Kafka in the cluster, as on the laptop: almost all of it less, with one copy of each event and nobody at AWS to look after it.' },
  },
  production: {
    Kafka: {
      prices: [broker('kafka.m7g.large'), broker('kafka.t3.small')],
      say: (less) =>
        `The small size's brokers, \`kafka.t3.small\`: ${less([3, broker('kafka.m7g.large')], [3, broker('kafka.t3.small')])} less, with a processor that is shared and 300 partitions in each and not 1,000.`,
    },
    PostgreSQL: {
      prices: [database('db.m9g.large', true), database('db.m9g.large', false)],
      say: (less) =>
        `One zone in place of two: ${less([1, database('db.m9g.large', true)], [1, database('db.m9g.large', false)])} less, and half of the disk; a zone that failed would stop the payments until a copy was restored in another.`,
    },
    Nodes: {
      prices: [machine('m7i.large'), machine('m8g.large')],
      say: (less) =>
        `Arm machines, \`m8g.large\`: ${less([3, machine('m7i.large')], [3, machine('m8g.large')])} less; the images are built for x86-64 and would have to be built for both.`,
    },
  },
}

// Every price the two sizes ask for, and their cheaper ways.
export const asked = (sizes) =>
  new Map([...sizes.flat().map((line) => line.price), ...Object.values(cheaper).flatMap((pieces) => Object.values(pieces).flatMap((each) => each.prices))].map((its) => [key(its), its]))
