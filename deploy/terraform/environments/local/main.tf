# The local environment (docs/operations/cluster.md, ADR 195 to 203): a kind cluster on this machine's Docker, the
# images of this machine loaded into it, a namespace that admits only restricted pods, one PostgreSQL and one Kafka of
# its own, the Secrets the chart names with the local stack's example values, an entrance over HTTPS with a certificate
# of its own, and the product from its chart; when asked (var.observability), the observability container and its
# Alertmanager in a namespace of their own, and the product's telemetry towards them (ADR 217). Everything lives inside
# the cluster and dies with it. It is the only environment that declares itself local (ADR 160).
#
# Another environment would be another folder beside this one, with the same product and entrance modules and its own
# cluster, database, Kafka, Secrets and certificate: none is written.

locals {
  namespace = "payments-ledger"
  host      = "payments-ledger.localhost"
  port      = 8704
  node_port = 30704

  # compose.yaml, read as text: Terraform's YAML reader does not merge YAML's lists of maps, which compose.yaml uses.
  compose = file("${var.repository}/compose.yaml")

  # The images of the environment's dependencies, as x-base-images pins them, by the reference the node holds them
  # under (the tag; the loading checked the digest, ADR 200).
  pinned = {
    for name in ["postgres", "kafka", "web-server", "observability", "alertmanager"] :
    name => split("@", regex("(?m)^  ${name}: &${name}-image (\\S+)$", local.compose)[0])[0]
  }

  # Kafka's settings, as x-kafka-environment gives them to compose's broker.
  kafka_block    = regex("(?ms)^x-kafka-environment: &kafka-environment\\n(.*?)\\n\\n", local.compose)[0]
  kafka_settings = { for setting in regexall("(?m)^  ([A-Z_]+): (.+)$", local.kafka_block) : setting[0] => trim(setting[1], "\"") }

  # The local stack's example secrets (ADR 160, 192): each the default compose.yaml gives its variable, under the key
  # the chart reads it by.
  example_secrets = {
    database-admin-password     = "LEDGER_DB_PASSWORD"
    api-database-password       = "LEDGER_DB_API_PASSWORD"
    worker-database-password    = "LEDGER_DB_WORKER_PASSWORD"
    simulator-database-password = "LEDGER_DB_SIMULATOR_PASSWORD"
    ledger-sealing-keys         = "LEDGER_SECRETS_KEYS"
    rail-sealing-keys           = "RAIL_SECRETS_KEYS"
    worker-operations-token     = "LEDGER_WORKER_OPERATIONSTOKEN"
    rail-signing-secret         = "LEDGER_RAIL_SIGNING_SECRET"
  }

  # The chart's values for this environment: the file beside the chart, which names the Secret below, the services'
  # pods that reach PostgreSQL and Kafka, and this entrance.
  values_file = "${var.repository}/deploy/chart/values-local.yaml"
  values      = yamldecode(file(local.values_file))
  secret_name = local.values.secrets.databaseAdminPassword.name

  # The product's pods, as the chart labels them, that connect to the database and to Kafka.
  product = "payments-ledger"
  database_clients = [
    for component in ["migration", "api", "worker", "simulator"] :
    { "app.kubernetes.io/name" = local.product, "app.kubernetes.io/component" = component }
  ]
  kafka_clients = [
    for component in ["api", "worker"] :
    { "app.kubernetes.io/name" = local.product, "app.kubernetes.io/component" = component }
  ]
  # The product's pods that send telemetry, the only ones the observability container's collector admits.
  telemetry_clients = [
    for component in ["api", "worker", "simulator"] :
    { "app.kubernetes.io/name" = local.product, "app.kubernetes.io/component" = component }
  ]
}

module "cluster" {
  source     = "../../modules/kind-cluster"
  repository = var.repository
  kubeconfig = "${var.cluster_dir}/kubeconfig"
}

module "images" {
  source        = "../../modules/loaded-images"
  repository    = var.repository
  cluster_id    = module.cluster.id
  tag           = var.images_tag
  observability = var.observability
}

# The providers reach the cluster through the kubeconfig kind writes, once the cluster exists.
provider "kubernetes" {
  config_path    = module.cluster.kubeconfig
  config_context = module.cluster.context
}

provider "helm" {
  kubernetes = {
    config_path    = module.cluster.kubeconfig
    config_context = module.cluster.context
  }
  repository_config_path = "${var.cluster_dir}/helm/config/repositories.yaml"
  repository_cache       = "${var.cluster_dir}/helm/cache/repository"
  registry_config_path   = "${var.cluster_dir}/helm/config/registry/config.json"
}

# Pod Security Admission's restricted level, enforced: no pod of the namespace may run as root, keep a capability,
# escalate its privileges or skip its seccomp profile (ADR 195).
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

resource "kubernetes_secret_v1" "examples" {
  metadata {
    name      = local.secret_name
    namespace = kubernetes_namespace_v1.environment.metadata[0].name
    labels = {
      "app.kubernetes.io/part-of"    = "payments-ledger"
      "app.kubernetes.io/managed-by" = "terraform"
    }
  }
  data = {
    for key, variable in local.example_secrets :
    key => regex("\\$\\{${variable}:-([^}]+)\\}", local.compose)[0]
  }
}

module "postgresql" {
  source         = "../../modules/postgresql"
  namespace      = kubernetes_namespace_v1.environment.metadata[0].name
  image          = local.pinned["postgres"]
  admin_password = { name = kubernetes_secret_v1.examples.metadata[0].name, key = "database-admin-password" }
  clients        = local.database_clients
  depends_on     = [module.images]
}

module "kafka" {
  source     = "../../modules/kafka"
  namespace  = kubernetes_namespace_v1.environment.metadata[0].name
  image      = local.pinned["kafka"]
  settings   = local.kafka_settings
  logging    = file("${var.repository}/deploy/kafka/log4j2.yaml")
  clients    = local.kafka_clients
  depends_on = [module.images]
}

# The observability container and its Alertmanager, when asked (ADR 217): compose's, with the same images and settings,
# in a namespace of their own, reached only by the product's pods that send telemetry.
module "observability" {
  source             = "../../modules/observability"
  count              = var.observability ? 1 : 0
  repository         = var.repository
  image              = local.pinned["observability"]
  alertmanager_image = local.pinned["alertmanager"]
  clients_namespace  = kubernetes_namespace_v1.environment.metadata[0].name
  clients            = local.telemetry_clients
  depends_on         = [module.images]
}

# The entrance's certificate, signed by an authority of this environment's own: a browser that does not trust that
# authority warns before it opens the panel (docs/operations/cluster.md). Its certificate is written beside the
# kubeconfig, for the checks and for whoever chooses to trust it.
resource "tls_private_key" "authority" {
  algorithm   = "ECDSA"
  ecdsa_curve = "P256"
}

resource "tls_self_signed_cert" "authority" {
  private_key_pem       = tls_private_key.authority.private_key_pem
  is_ca_certificate     = true
  validity_period_hours = 24 * 90
  allowed_uses          = ["cert_signing", "crl_signing"]
  subject {
    common_name  = "payments-ledger local cluster authority"
    organization = "payments-ledger, synthetic local environment"
  }
}

resource "tls_private_key" "entrance" {
  algorithm   = "ECDSA"
  ecdsa_curve = "P256"
}

# Its names: the panel's, localhost, and the node's name on the cluster's Docker network, for the checks and the
# operations that run in containers there (deploy/cluster/operate.sh).
resource "tls_cert_request" "entrance" {
  private_key_pem = tls_private_key.entrance.private_key_pem
  dns_names       = [local.host, "localhost", "${module.cluster.name}-control-plane"]
  ip_addresses    = ["127.0.0.1"]
  subject {
    common_name  = local.host
    organization = "payments-ledger, synthetic local environment"
  }
}

resource "tls_locally_signed_cert" "entrance" {
  cert_request_pem      = tls_cert_request.entrance.cert_request_pem
  ca_private_key_pem    = tls_private_key.authority.private_key_pem
  ca_cert_pem           = tls_self_signed_cert.authority.cert_pem
  validity_period_hours = 24 * 30
  early_renewal_hours   = 24 * 7
  allowed_uses          = ["digital_signature", "key_encipherment", "server_auth"]
}

resource "local_file" "authority" {
  filename        = "${var.cluster_dir}/authority.crt"
  content         = tls_self_signed_cert.authority.cert_pem
  file_permission = "0644"
}

module "entrance" {
  source    = "../../modules/entrance"
  namespace = kubernetes_namespace_v1.environment.metadata[0].name
  image     = local.pinned["web-server"]
  host      = local.host
  node_port = local.node_port
  certificate = {
    certificate = "${tls_locally_signed_cert.entrance.cert_pem}${tls_self_signed_cert.authority.cert_pem}"
    private_key = tls_private_key.entrance.private_key_pem
  }
  panel = "${local.product}-web.${local.namespace}.svc.cluster.local:8080"
  api   = "${local.product}-api.${local.namespace}.svc.cluster.local:8080"
  backends = [
    for component in ["web", "api"] :
    { "app.kubernetes.io/name" = local.product, "app.kubernetes.io/component" = component }
  ]
  depends_on = [module.images]
}

module "product" {
  source      = "../../modules/product"
  namespace   = kubernetes_namespace_v1.environment.metadata[0].name
  chart       = "${var.repository}/deploy/chart"
  environment = "local"
  # With the observability container up, the services export their telemetry to its collector, which the chart's
  # network policies name as the only peer it leaves towards.
  values = concat(
    [
      file(local.values_file),
      yamlencode({ images = { tag = module.images.tag } }),
    ],
    [
      for observability in module.observability : yamlencode({
        telemetry = { enabled = true, otlpEndpoint = observability.otlp_endpoint }
        networkPolicy = {
          telemetry = {
            to = [{
              namespaceSelector = { matchLabels = { "kubernetes.io/metadata.name" = observability.namespace } }
              podSelector       = { matchLabels = observability.selector }
            }]
            ports = [4318]
          }
        }
      })
    ]
  )
  # The migration jobs need the database, the services need Kafka and, when it is up, the observability container's
  # collector, and every pod needs its image.
  depends_on = [module.postgresql, module.kafka, kubernetes_secret_v1.examples, module.images, module.observability]
}
