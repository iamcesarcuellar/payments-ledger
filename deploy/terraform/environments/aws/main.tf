# The cloud environment (docs/operations/cloud.md, ADR 240 to 255): where the product would live in AWS. The same chart as
# on the local cluster, with the same changes of version and the same observability, on a managed Kubernetes; the database
# on a managed PostgreSQL and Kafka on a managed Kafka, both with no way to them but from the cluster; the secrets and
# the keys in the services of AWS for that; and a load balancer as the only thing reached from outside.
#
# It has never been applied: no resource was created and no account was used. What is shown of it is what can be shown
# without one (make cloud-test, make cloud-cost).
#
# It would be applied in two steps (docs/operations/cloud-deployment.md): with no release, everything that lives in AWS,
# the registry of images among it; then, with the product's images in that registry, a release, and with it everything
# that runs inside the cluster.

locals {
  product = "payments-ledger"
  name    = "${local.product}-${var.environment}"
  tags = {
    Product     = local.product
    Environment = var.environment
    ManagedBy   = "terraform"
  }

  # The port of the nodes the cluster's entrance listens on, as on the local cluster.
  node_port = 30704

  # The images the cluster runs: the product's four, and those of what runs beside it.
  registry = "${var.account_id}.dkr.ecr.${var.region}.amazonaws.com"
  images = [
    "api", "worker", "simulator", "web",
    "web-server", "observability", "alertmanager", "rollouts", "curl",
  ]

  # Who writes logs, and to which group: the names of EKS's and RDS's are theirs to choose.
  log_groups = {
    cluster  = "/aws/eks/${local.name}/cluster"
    database = "/aws/rds/instance/${local.name}/postgresql"
    upgrades = "/aws/rds/instance/${local.name}/upgrade"
    kafka    = "/aws/msk/${local.name}"
  }

  # A protected environment gives its people a month to regret a deletion; another, the shortest AWS allows.
  key_deletion_days = var.protected ? 30 : 7
}

# Every resource of AWS carries the environment's tags, said again by each module; an account that is not the one named is
# refused before anything is read or changed in it.
provider "aws" {
  region              = var.region
  allowed_account_ids = [var.account_id]

  default_tags {
    tags = local.tags
  }
}

# The cluster is entered with the identity Terraform runs with, for a quarter of an hour, and never with a file.
ephemeral "aws_eks_cluster_auth" "cluster" {
  name = module.cluster.name
}

provider "kubernetes" {
  host                   = module.cluster.endpoint
  cluster_ca_certificate = module.cluster.certificate_authority
  token                  = ephemeral.aws_eks_cluster_auth.cluster.token
}

provider "helm" {
  kubernetes = {
    host                   = module.cluster.endpoint
    cluster_ca_certificate = module.cluster.certificate_authority
    token                  = ephemeral.aws_eks_cluster_auth.cluster.token
  }
}

module "data_key" {
  source        = "../../modules/aws-key"
  name          = "${local.name}-data"
  description   = "The database and its copies, Kafka's disks and the images of ${local.name}"
  account_id    = var.account_id
  services      = {}
  deletion_days = local.key_deletion_days
  tags          = local.tags
}

module "secrets_key" {
  source        = "../../modules/aws-key"
  name          = "${local.name}-secrets"
  description   = "The secrets of ${local.name}, in Secrets Manager and in the cluster"
  account_id    = var.account_id
  services      = {}
  deletion_days = local.key_deletion_days
  tags          = local.tags
}

# The services that write logs encrypt them in their own name: CloudWatch, the groups of this environment; the one that
# delivers the network's and the load balancer's to the bucket, what it delivers for this account.
module "logs_key" {
  source      = "../../modules/aws-key"
  name        = "${local.name}-logs"
  description = "The logs of ${local.name}"
  account_id  = var.account_id
  services = {
    LogGroups = {
      principal = "logs.${var.region}.amazonaws.com"
      condition = {
        ArnEquals = {
          "kms:EncryptionContext:aws:logs:arn" = [
            for group in values(local.log_groups) : "arn:aws:logs:${var.region}:${var.account_id}:log-group:${group}"
          ]
        }
      }
    }
    DeliveredLogs = {
      principal = "delivery.logs.amazonaws.com"
      condition = {
        StringEquals = { "aws:SourceAccount" = [var.account_id] }
        ArnLike      = { "aws:SourceArn" = ["arn:aws:logs:${var.region}:${var.account_id}:*"] }
      }
    }
  }
  deletion_days = local.key_deletion_days
  tags          = local.tags
}

module "logs" {
  source     = "../../modules/aws-logs"
  name       = local.name
  account_id = var.account_id
  region     = var.region
  groups     = local.log_groups
  key_arn    = module.logs_key.arn
  days       = var.log_days
  protected  = var.protected
  tags       = local.tags
}

module "network" {
  source       = "../../modules/aws-network"
  name         = local.name
  region       = var.region
  cidr         = var.network.cidr
  zones        = var.zones
  nat_gateways = var.network.nat_gateways
  records      = module.logs.network
  tags         = local.tags
}

module "registry" {
  source    = "../../modules/aws-registry"
  name      = local.name
  images    = local.images
  key_arn   = module.data_key.arn
  protected = var.protected
  tags      = local.tags
}

module "secrets" {
  source        = "../../modules/aws-secrets"
  name          = local.name
  key_arn       = module.secrets_key.arn
  revisions     = var.secrets.revisions
  recovery_days = var.secrets.recovery_days
  tags          = local.tags
}

module "cluster" {
  source             = "../../modules/aws-cluster"
  name               = local.name
  kubernetes_version = var.cluster.version
  vpc_id             = module.network.vpc_id
  subnets            = values(module.network.private_subnets)
  nodes              = var.cluster.nodes
  operators          = var.operators
  key_arn            = module.secrets_key.arn
  protected          = var.protected
  tags               = local.tags
  # EKS would make its log group itself, with no key and no end.
  depends_on = [module.logs]
}

module "database" {
  source                    = "../../modules/aws-database"
  name                      = local.name
  vpc_id                    = module.network.vpc_id
  subnets                   = values(module.network.data_subnets)
  clients_security_group_id = module.cluster.nodes_security_group_id
  database                  = var.database
  admin_password            = module.secrets.values["database-admin-password"]
  admin_password_revision   = module.secrets.revisions["database-admin-password"]
  key_arn                   = module.data_key.arn
  protected                 = var.protected
  tags                      = local.tags
  # RDS would make its log groups itself, too.
  depends_on = [module.logs]
}

module "kafka" {
  source                    = "../../modules/aws-kafka"
  name                      = local.name
  vpc_id                    = module.network.vpc_id
  subnets                   = values(module.network.data_subnets)
  clients_security_group_id = module.cluster.nodes_security_group_id
  kafka                     = var.kafka
  users                     = module.secrets.kafka_secrets
  key_arn                   = module.data_key.arn
  log_group                 = module.logs.groups["kafka"]
  tags                      = local.tags
}

module "entrance" {
  source  = "../../modules/aws-entrance"
  name    = local.name
  host    = var.host
  zone_id = var.dns_zone_id
  clients = var.clients
  vpc_id  = module.network.vpc_id
  subnets = values(module.network.public_subnets)
  nodes = {
    security_group_id = module.cluster.nodes_security_group_id
    autoscaling_group = module.cluster.nodes_autoscaling_group
    port              = local.node_port
  }
  records   = { bucket = module.logs.bucket, folder = module.logs.entrance }
  protected = var.protected
  tags      = local.tags
}

module "workloads" {
  source         = "../../modules/aws-workloads"
  count          = var.release == null ? 0 : 1
  repository     = var.repository
  rollouts_chart = var.rollouts_chart
  environment    = var.environment
  release        = var.release
  images         = { registry = local.registry, repositories = module.registry.repositories }
  # A pod of the entrance on every node: each answers for what the load balancer sends it.
  entrance = { host = var.host, node_port = local.node_port, replicas = var.cluster.nodes.count }
  services = var.services
  database = {
    address    = module.database.address
    port       = module.database.port
    name       = module.database.database
    admin_user = module.database.admin_user
    authority  = file(var.database_authority)
    cidrs      = module.network.data_cidrs
  }
  kafka = {
    brokers          = module.kafka.brokers
    port             = module.kafka.port
    cidrs            = module.network.data_cidrs
    api_user         = module.secrets.kafka_users["api-kafka-password"]
    worker_user      = module.secrets.kafka_users["worker-kafka-password"]
    replicas         = var.kafka.replicas
    in_sync_replicas = var.kafka.in_sync_replicas
  }
  vpc_cidr    = var.network.cidr
  active_keys = { ledger = var.secrets.ledger_key, rail = var.secrets.rail_key }
  secrets = {
    product     = module.secrets.product
    certificate = module.secrets.certificate
    revisions   = module.secrets.revisions
  }
  secret_values = module.secrets.values
  # Its pods need the nodes, their network and the cluster's DNS.
  depends_on = [module.cluster]
}
