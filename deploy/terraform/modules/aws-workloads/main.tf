# What runs inside the cloud's cluster, once its images are in the registry (ADR 240): the product from its chart, in the
# blue-green form of the changes of version (ADR 225), with the simulated rail and bank, which are the only ones there
# are; its entrance, the observability and the controller of the changes of version, which are the local cluster's own
# modules. What is the cloud's is how each is reached: the images from the account's registry, the database and Kafka by
# their addresses in the VPC and over TLS, and the secrets from the account's (ADR 245), written into the cluster without
# passing through a plan or the state.

terraform {
  required_providers {
    kubernetes = {
      source = "hashicorp/kubernetes"
    }
    tls = {
      source = "hashicorp/tls"
    }
  }
}

variable "repository" {
  description = "The repository's root: the chart, compose.yaml's pinned versions and the observability's settings."
  type        = string

  validation {
    condition     = fileexists("${var.repository}/deploy/chart/Chart.yaml")
    error_message = "The product's chart is not under that folder: name the repository's root."
  }
}

variable "rollouts_chart" {
  description = "Argo Rollouts' chart: the archive make cluster-tools downloads and checks."
  type        = string

  validation {
    condition     = fileexists(var.rollouts_chart)
    error_message = "Argo Rollouts' chart is not there: run make cluster-tools."
  }
}

variable "environment" {
  description = "The environment the services run as (LEDGER_ENVIRONMENT, ADR 160), which is not the local one."
  type        = string

  validation {
    condition     = !contains(["", "local", "test"], var.environment)
    error_message = "The cloud's environment has a name of its own: local and test allow the repository's example secrets."
  }
}

variable "release" {
  description = "The version of the product: its images' tag in the registry, and each image's digest."
  type = object({
    version = string
    digests = map(string)
  })

  validation {
    condition     = can(regex("^[0-9]+\\.[0-9]+\\.[0-9]+$", var.release.version))
    error_message = "A version of the product is written as 1.0.0."
  }

  validation {
    condition = sort(keys(var.release.digests)) == tolist(["api", "simulator", "web", "worker"]) && alltrue([
      for digest in var.release.digests : can(regex("^sha256:[a-f0-9]{64}$", digest))
    ])
    error_message = "Each of the product's four images (api, worker, simulator and web) is pinned by its digest."
  }
}

variable "images" {
  description = "Where the images are: the registry's address, and each image's repository in it."
  type = object({
    registry     = string
    repositories = map(string)
  })

  validation {
    condition     = length(var.images.registry) > 0 && length(var.images.repositories) > 0
    error_message = "Name the registry and its repositories."
  }
}

variable "entrance" {
  description = "The entrance: the name it answers to, the port of the nodes it listens on and how many pods it has, one on each node that the load balancer sends to."
  type = object({
    host      = string
    node_port = number
    replicas  = number
  })

  validation {
    condition     = var.entrance.replicas >= 2
    error_message = "The entrance has a pod in two zones at least."
  }
}

variable "services" {
  description = "How many instances each service has: the API, the worker and the panel's web server. The simulator has one. The worker may have none, while the database is restored."
  type = object({
    api    = number
    worker = number
    web    = number
  })

  validation {
    condition     = alltrue([for count in values(var.services) : count >= 0 && floor(count) == count]) && var.services.api >= 1 && var.services.web >= 1
    error_message = "The API and the panel's web server have one instance at least, and the worker none or more."
  }
}

variable "database" {
  description = "The database: its address and port in the VPC, its name, its administrator, the authority that signs its certificate (PEM) and the addresses it may have."
  type = object({
    address    = string
    port       = number
    name       = string
    admin_user = string
    authority  = string
    cidrs      = list(string)
  })

  validation {
    condition     = strcontains(var.database.authority, "-----BEGIN CERTIFICATE-----")
    error_message = "The authority of the database's certificate is a PEM file of certificates."
  }

  validation {
    condition     = length(var.database.cidrs) > 0
    error_message = "Name the addresses the database may have: a rule that names none opens its port towards any."
  }
}

variable "kafka" {
  description = "Kafka: its brokers, their port and the addresses they may have, the users of the API and the worker, and how many replicas each topic has and how many must have each write."
  type = object({
    brokers          = string
    port             = number
    cidrs            = list(string)
    api_user         = string
    worker_user      = string
    replicas         = number
    in_sync_replicas = number
  })

  validation {
    condition     = length(var.kafka.cidrs) > 0
    error_message = "Name the addresses Kafka may have: a rule that names none opens its port towards any."
  }
}

variable "vpc_cidr" {
  description = "The VPC's addresses, which the pods' are part of: the proxies the API believes are among them (ADR 161)."
  type        = string

  validation {
    condition     = can(regex("^10\\.[0-9]{1,3}\\.0\\.0/16$", var.vpc_cidr))
    error_message = "The VPC's addresses are a block of 10.0.0.0/8 that ends in .0.0/16."
  }
}

variable "active_keys" {
  description = "The sealing key in use of each set (ADR 173): the ledger's and the simulated rail's."
  type = object({
    ledger = string
    rail   = string
  })

  validation {
    condition     = alltrue([for key in values(var.active_keys) : can(regex("^[a-z0-9][a-z0-9-]{0,31}$", key))])
    error_message = "A sealing key's name has from 1 to 32 lowercase letters, digits and hyphens."
  }
}

variable "secrets" {
  description = "The keys the chart reads the product's secrets by, the one of the private key of the entrance's certificate, and how many times each value has changed."
  type = object({
    product     = list(string)
    certificate = string
    revisions   = map(number)
  })

  validation {
    condition     = alltrue([for key in concat(var.secrets.product, [var.secrets.certificate]) : contains(keys(var.secrets.revisions), key)])
    error_message = "Every secret has a revision."
  }
}

variable "secret_values" {
  description = "Each secret's value, by its key: never kept in a plan or in the state."
  type        = map(string)
  ephemeral   = true
  sensitive   = true

  validation {
    condition     = alltrue([for value in var.secret_values : length(value) >= 32])
    error_message = "A secret has 32 characters at least."
  }
}

locals {
  namespace = "payments-ledger"
  product   = "payments-ledger"
  labels = {
    "app.kubernetes.io/part-of"    = local.product
    "app.kubernetes.io/managed-by" = "terraform"
  }

  # The images of what runs beside the product, at the tags compose.yaml pins, under the registry's repositories. A tag
  # of the registry is never written again.
  compose = file("${var.repository}/compose.yaml")
  beside = {
    for name in ["web-server", "observability", "alertmanager", "rollouts", "curl"] :
    name => "${var.images.registry}/${var.images.repositories[name]}:${regex("(?m)^  ${name}: &${name}-image [^\\s@]+:([^\\s@:]+)", local.compose)[0]}"
  }

  # A Secret with every value the chart reads, under the key it reads each by, and the ConfigMap with the database's
  # authority: both exist before the chart's first job runs.
  secret_name   = local.product
  authority     = { config_map = "database-authority", key = "authority.pem" }
  authority_at  = "/etc/payments-ledger/database/${local.authority.key}"
  secret_values = { for key in var.secrets.product : key => var.secret_values[key] }
  revision      = sum([for key in var.secrets.product : var.secrets.revisions[key]])

  # The product's pods, as the chart labels them.
  pods = {
    for component in ["api", "worker", "simulator", "web"] :
    component => { "app.kubernetes.io/name" = local.product, "app.kubernetes.io/component" = component }
  }

  # Everything the chart asks of an environment (docs/operations/chart.md), and what differs from its defaults.
  chart_values = {
    environment = var.environment

    images = merge(
      { registry = var.images.registry, tag = var.release.version, pullPolicy = "IfNotPresent" },
      { for image, digest in var.release.digests : image => { repository = var.images.repositories[image], digest = digest } },
    )

    database = {
      url       = "jdbc:postgresql://${var.database.address}:${var.database.port}/${var.database.name}?sslmode=verify-full&sslrootcert=${local.authority_at}"
      adminUser = var.database.admin_user
      authority = { configMap = local.authority.config_map, key = local.authority.key }
    }

    kafka = {
      bootstrapServers  = var.kafka.brokers
      replicationFactor = var.kafka.replicas
      minInsyncReplicas = var.kafka.in_sync_replicas
      protocol          = "SASL_SSL"
      apiUser           = var.kafka.api_user
      workerUser        = var.kafka.worker_user
    }

    sealing = {
      ledgerActiveKey = var.active_keys.ledger
      railActiveKey   = var.active_keys.rail
    }

    secrets = {
      databaseAdminPassword     = { name = local.secret_name, key = "database-admin-password" }
      apiDatabasePassword       = { name = local.secret_name, key = "api-database-password" }
      workerDatabasePassword    = { name = local.secret_name, key = "worker-database-password" }
      simulatorDatabasePassword = { name = local.secret_name, key = "simulator-database-password" }
      ledgerSealingKeys         = { name = local.secret_name, key = "ledger-sealing-keys" }
      railSealingKeys           = { name = local.secret_name, key = "rail-sealing-keys" }
      workerOperationsToken     = { name = local.secret_name, key = "worker-operations-token" }
      apiKafkaPassword          = { name = local.secret_name, key = "api-kafka-password" }
      workerKafkaPassword       = { name = local.secret_name, key = "worker-kafka-password" }
    }

    telemetry = {
      enabled      = true
      otlpEndpoint = module.observability.otlp_endpoint
    }

    versionChange = {
      strategy = "blueGreen"
      blueGreen = {
        prometheus = module.observability.prometheus_url
        checks     = { image = local.beside["curl"] }
      }
    }

    # The API believes the address a proxy forwards when the proxy is one of the VPC's: the entrance and the panel's web
    # server, whose pods have addresses there.
    api = {
      replicas       = var.services.api
      secureCookies  = true
      trustedProxies = "${join("\\.", slice(split(".", var.vpc_cidr), 0, 2))}\\.\\d{1,3}\\.\\d{1,3}"
    }
    worker    = { replicas = var.services.worker }
    web       = { replicas = var.services.web }
    simulator = { enabled = true }

    networkPolicy = {
      database  = { to = [for cidr in var.database.cidrs : { ipBlock = { cidr = cidr } }], ports = [var.database.port] }
      kafka     = { to = [for cidr in var.kafka.cidrs : { ipBlock = { cidr = cidr } }], ports = [var.kafka.port] }
      telemetry = { to = [{ namespaceSelector = { matchLabels = { "kubernetes.io/metadata.name" = module.observability.namespace } }, podSelector = { matchLabels = module.observability.selector } }], ports = [4318] }
      webFrom   = [{ podSelector = { matchLabels = module.entrance.selector } }]
      apiFrom   = [{ podSelector = { matchLabels = module.entrance.selector } }]
    }
  }
}

# Pod Security Admission's restricted level, enforced, as on the local cluster (ADR 195).
resource "kubernetes_namespace_v1" "environment" {
  metadata {
    name = local.namespace
    labels = {
      "pod-security.kubernetes.io/enforce"         = "restricted"
      "pod-security.kubernetes.io/enforce-version" = "v1.37"
      "pod-security.kubernetes.io/warn"            = "restricted"
      "pod-security.kubernetes.io/audit"           = "restricted"
    }
  }
}

resource "kubernetes_secret_v1" "product" {
  metadata {
    name      = local.secret_name
    namespace = kubernetes_namespace_v1.environment.metadata[0].name
    labels    = local.labels
  }
  data_wo          = local.secret_values
  data_wo_revision = local.revision
}

resource "kubernetes_config_map_v1" "authority" {
  metadata {
    name      = local.authority.config_map
    namespace = kubernetes_namespace_v1.environment.metadata[0].name
    labels    = local.labels
  }
  data = {
    (local.authority.key) = var.database.authority
  }
}

# The certificate the load balancer finds behind it: the environment signs it for itself, since the load balancer checks
# no name there, and AWS's own is the one a browser sees (ADR 247). Its key is in Secrets Manager; an apply in its last
# month makes a new one.
resource "tls_self_signed_cert" "entrance" {
  private_key_pem_wo         = var.secret_values[var.secrets.certificate]
  private_key_pem_wo_version = var.secrets.revisions[var.secrets.certificate]
  validity_period_hours      = 24 * 365
  early_renewal_hours        = 24 * 30
  allowed_uses               = ["digital_signature", "key_encipherment", "server_auth"]
  dns_names                  = [var.entrance.host]
  subject {
    common_name = var.entrance.host
  }
}

resource "kubernetes_secret_v1" "certificate" {
  metadata {
    name      = "entrance-certificate"
    namespace = kubernetes_namespace_v1.environment.metadata[0].name
    labels    = local.labels
  }
  type = "kubernetes.io/tls"
  data_wo = {
    "tls.crt" = tls_self_signed_cert.entrance.cert_pem
    "tls.key" = var.secret_values[var.secrets.certificate]
  }
  # Written again when the certificate is another.
  data_wo_revision = parseint(substr(sha256(tls_self_signed_cert.entrance.cert_pem), 0, 8), 16)
}

module "observability" {
  source             = "../observability"
  repository         = var.repository
  image              = local.beside["observability"]
  alertmanager_image = local.beside["alertmanager"]
  pull_policy        = "IfNotPresent"
  clients_namespace  = kubernetes_namespace_v1.environment.metadata[0].name
  clients            = [for component in ["api", "worker", "simulator"] : local.pods[component]]
  prometheus_readers = [{ namespace = module.rollouts.namespace, labels = module.rollouts.selector }]
}

module "rollouts" {
  source      = "../rollouts"
  chart       = var.rollouts_chart
  image       = local.beside["rollouts"]
  pull_policy = "IfNotPresent"
}

module "entrance" {
  source      = "../entrance"
  namespace   = kubernetes_namespace_v1.environment.metadata[0].name
  image       = local.beside["web-server"]
  pull_policy = "IfNotPresent"
  replicas    = var.entrance.replicas
  host        = var.entrance.host
  node_port   = var.entrance.node_port
  certificate_secret = {
    name     = kubernetes_secret_v1.certificate.metadata[0].name
    checksum = sha256(tls_self_signed_cert.entrance.cert_pem)
  }
  panel    = "${local.product}-web.${local.namespace}.svc.cluster.local:8080"
  api      = "${local.product}-api.${local.namespace}.svc.cluster.local:8080"
  backends = [for component in ["web", "api"] : local.pods[component]]
}

module "product" {
  source           = "../product"
  namespace        = kubernetes_namespace_v1.environment.metadata[0].name
  chart            = "${var.repository}/deploy/chart"
  environment      = var.environment
  values           = [yamlencode(local.chart_values)]
  secrets_revision = local.revision
  # The migration jobs need the secrets and the database's authority, the services the collector they send to, and a
  # Rollout the controller's definitions.
  depends_on = [
    kubernetes_secret_v1.product, kubernetes_config_map_v1.authority, module.observability, module.rollouts,
  ]
}

output "chart_values" {
  description = "The values the chart receives."
  value       = local.chart_values
}

output "chart_objects" {
  description = "The Secrets and the ConfigMaps the chart finds in its namespace, each with its keys."
  value = {
    namespace   = kubernetes_namespace_v1.environment.metadata[0].name
    secrets     = { (local.secret_name) = var.secrets.product }
    config_maps = { (local.authority.config_map) = [local.authority.key] }
  }
}
