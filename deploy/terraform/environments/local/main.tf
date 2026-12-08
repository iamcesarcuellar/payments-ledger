# The local environment (docs/operations/cluster.md, ADR 195 to 203): a kind cluster on this machine's Docker, the
# images of this machine loaded into it, a namespace that admits only restricted pods, one PostgreSQL and one Kafka of
# its own, the Secrets the chart names with the local stack's example values, an entrance over HTTPS with a certificate
# of its own, and the product from its chart; when asked (var.observability), the observability container and its
# Alertmanager in a namespace of their own, and the product's telemetry towards them (ADR 217); when asked
# (var.blue_green), Argo Rollouts' controller and the product in the blue-green form of the changes of version, analysed
# against that Prometheus (ADR 225, 226, 228); and when asked (var.nodes), three nodes instead of one, and instead of that
# Kafka one of three brokers, one on each node, run by Strimzi's operator, which the product reaches over TLS and with a
# user for each service (ADR 262 to 265). Everything lives inside the cluster and dies with it. It is the only environment
# that declares itself local (ADR 160).
#
# Another environment is another folder beside this one, with the same product, entrance, observability and rollouts
# modules and its own cluster, database, Kafka, Secrets and certificate: the cloud's (environments/aws), described and
# never applied.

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
    for name in ["postgres", "kafka", "web-server", "observability", "alertmanager", "rollouts", "curl", "strimzi-kafka"] :
    name => split("@", regex("(?m)^  ${name}: &${name}-image (\\S+)$", local.compose)[0])[0]
  }

  # On three nodes (ADR 264), what there is one of stays on the control plane's: the database, whose volume could not
  # follow it, the entrance, whose port is that node's, the observability and the two operators. Emptying another node takes
  # away a broker and pods of the product, and nothing else.
  several    = var.nodes > 1
  first_node = { for label in local.several ? ["node-role.kubernetes.io/control-plane"] : [] : label => "" }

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

  # In the blue-green form, one instance of each service, the worker's consumers all in one (ADR 225): two versions run
  # at once during a change, and their peak stays within the node's 12 GB, below the default form's own. On three nodes,
  # two of the API and two of the panel: a node emptied in the middle of a change leaves one of each version (ADR 264).
  values_blue_green = merge(local.values, {
    api    = merge(local.values.api, { replicas = local.several ? 2 : 1 })
    web    = merge(try(local.values.web, {}), { replicas = local.several ? 2 : 1 })
    worker = merge(local.values.worker, { replicas = 1, consumers = [], groups = {} })
  })
  # The analyses' windows (ADR 228): the chart's own, or the rehearsal's shorter ones (make test-versions), with the same
  # indicators and thresholds, as the alerts' rehearsal windows are (ADR 213).
  analysis_windows = {
    operating = {}
    rehearsal = { beforeSeconds = 60, after = { intervalSeconds = 15, windowSeconds = 60, count = 6 } }
  }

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
  # The pod the chaos experiments read Kafka from (deploy/chaos, ADR 266): only they make it.
  kafka_inspector = { "app.kubernetes.io/name" = "kafka-inspector" }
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
  blue_green    = var.blue_green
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
  node_selector  = local.first_node
  depends_on     = [module.images]
}

# One broker, or three with the operator that runs them.
module "kafka" {
  source     = "../../modules/kafka"
  count      = local.several ? 0 : 1
  namespace  = kubernetes_namespace_v1.environment.metadata[0].name
  image      = local.pinned["kafka"]
  settings   = local.kafka_settings
  logging    = file("${var.repository}/deploy/kafka/log4j2.yaml")
  clients    = concat(local.kafka_clients, [local.kafka_inspector])
  depends_on = [module.images]
}

module "strimzi" {
  source        = "../../modules/strimzi"
  count         = local.several ? 1 : 0
  chart         = var.strimzi_chart
  watched       = kubernetes_namespace_v1.environment.metadata[0].name
  node_selector = local.first_node
  depends_on    = [module.images]
}

module "brokers" {
  source     = "../../modules/brokers"
  count      = local.several ? 1 : 0
  repository = var.repository
  namespace  = kubernetes_namespace_v1.environment.metadata[0].name
  image      = local.pinned["strimzi-kafka"]
  clients    = concat(local.kafka_clients, [local.kafka_inspector])
  depends_on = [module.strimzi]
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
  # Argo Rollouts' controller asks Prometheus the analyses' indicators (ADR 228): it alone, on Prometheus's port.
  prometheus_readers = [for rollouts in module.rollouts : { namespace = rollouts.namespace, labels = rollouts.selector }]
  node_selector      = local.first_node
  depends_on         = [module.images]
}

# The controller of the changes of version, in the blue-green form (ADR 226).
module "rollouts" {
  source        = "../../modules/rollouts"
  count         = var.blue_green ? 1 : 0
  chart         = var.rollouts_chart
  image         = local.pinned["rollouts"]
  node_selector = local.first_node
  depends_on    = [module.images]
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
  node_selector = local.first_node
  depends_on    = [module.images]
}

module "product" {
  source      = "../../modules/product"
  namespace   = kubernetes_namespace_v1.environment.metadata[0].name
  chart       = coalesce(var.chart, "${var.repository}/deploy/chart")
  environment = "local"
  # With the observability container up, the services export their telemetry to its collector, which the chart's
  # network policies name as the only peer it leaves towards. In the blue-green form, the services are Rollouts whose
  # API is analysed before and after it takes the traffic, against the observability's Prometheus (ADR 225, 228). With
  # three brokers, Kafka's address is theirs, with the user of each service and the authority they trust for it (ADR 265),
  # and its topics keep three copies, two of them at least with each event acknowledged (ADR 262). On their three nodes the
  # pods reserve what they take, and not all they may: two nodes hold both versions of a change while the third is emptied
  # (ADR 264).
  values = concat(
    [
      var.blue_green ? yamlencode(local.values_blue_green) : file(local.values_file),
      yamlencode({ images = { tag = module.images.tag } }),
    ],
    [
      for brokers in module.brokers : yamlencode({
        kafka = {
          bootstrapServers  = brokers.bootstrap_servers
          replicationFactor = 3
          minInsyncReplicas = 2
          protocol          = "SASL_SSL"
          apiUser           = brokers.users.api
          workerUser        = brokers.users.worker
        }
        secrets = {
          apiKafkaPassword    = { name = brokers.users.api, key = "password" }
          workerKafkaPassword = { name = brokers.users.worker, key = "password" }
        }
        api = {
          environment = { LEDGER_KAFKA_AUTHORITY = brokers.authority }
          resources   = { requests = { memory = "512Mi" } }
        }
        worker = {
          environment = { LEDGER_KAFKA_AUTHORITY = brokers.authority }
          resources   = { requests = { memory = "512Mi" } }
        }
        simulator     = { resources = { requests = { memory = "384Mi" } } }
        networkPolicy = { kafka = { to = [{ podSelector = { matchLabels = brokers.selector } }], ports = [9093] } }
      })
    ],
    [
      # The checks' test traffic runs with the curl image compose.yaml pins and the node holds, never the chart's default.
      for observability in module.observability : yamlencode({
        versionChange = {
          strategy = "blueGreen"
          blueGreen = merge(
            { prometheus = observability.prometheus_url, checks = { image = local.pinned["curl"] } },
            local.analysis_windows[var.analysis],
          )
        }
      }) if var.blue_green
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
  # collector, every pod needs its image, and a Rollout needs the controller's definitions.
  depends_on = [
    module.postgresql, module.kafka, module.brokers, kubernetes_secret_v1.examples, module.images, module.observability,
    module.rollouts,
  ]
}
