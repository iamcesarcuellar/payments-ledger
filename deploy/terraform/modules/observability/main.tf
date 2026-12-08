# The observability container inside a cluster (ADR 217): compose.yaml's observability service, the same all-in-one image
# with the same environment and the same settings, rules, windows and dashboards (deploy/observability, ADR 216) at the
# same paths, and Alertmanager beside it, as compose runs it. Both live in a namespace of their own: the image starts its
# programs as root and writes inside its own folders, which the product's namespace, restricted, refuses. Only the
# product's services reach the collector, and Grafana is reached only through kubectl port-forward. The local cluster
# brings it up when asked; the cloud's always, for the changes of version ask its Prometheus (ADR 248).

terraform {
  required_providers {
    kubernetes = {
      source = "hashicorp/kubernetes"
    }
  }
}

variable "repository" {
  description = "The repository's root, whose deploy/observability holds the settings, the rules and the dashboards."
  type        = string

  validation {
    condition     = fileexists("${var.repository}/deploy/observability/otelcol.yaml")
    error_message = "The observability's settings are not under that folder: name the repository's root."
  }
}

variable "image" {
  description = "The observability container's image, by its tag: as compose.yaml pins it, already in the node, or as the cluster's registry has it."
  type        = string

  validation {
    condition     = can(regex("^[^\\s@]+:[^\\s@:/]+$", var.image))
    error_message = "Name the image by its tag: registry/repository:tag."
  }
}

variable "alertmanager_image" {
  description = "Alertmanager's image, by its tag: as compose.yaml pins it, already in the node, or as the cluster's registry has it."
  type        = string

  validation {
    condition     = can(regex("^[^\\s@]+:[^\\s@:/]+$", var.alertmanager_image))
    error_message = "Name the image by its tag: registry/repository:tag."
  }
}

variable "pull_policy" {
  description = "When the nodes pull both images: never, as the local cluster's, which holds them, or if they do not have them."
  type        = string
  default     = "Never"

  validation {
    condition     = contains(["Never", "IfNotPresent"], var.pull_policy)
    error_message = "The images are pulled Never or IfNotPresent."
  }
}

variable "clients_namespace" {
  description = "The product's namespace, where the pods that send telemetry run."
  type        = string

  validation {
    condition     = length(var.clients_namespace) > 0
    error_message = "Name the namespace of the pods that send telemetry."
  }
}

variable "clients" {
  description = "The pods that send telemetry, as label selectors in their namespace (every other pod is refused, ADR 202)."
  type        = list(map(string))

  validation {
    condition     = length(var.clients) > 0
    error_message = "Name the pods that send telemetry: a rule that names none admits every address."
  }
}

variable "prometheus_readers" {
  description = "The pods that ask Prometheus, each by its namespace's name and its labels (the controller of the changes of version, ADR 228): Prometheus's port opens to them alone; none by default."
  type = list(object({
    namespace = string
    labels    = map(string)
  }))
  default = []

  validation {
    condition     = alltrue([for reader in var.prometheus_readers : length(reader.labels) > 0])
    error_message = "Name each pod that asks Prometheus by its labels: a rule that names none admits the whole namespace."
  }
}

variable "node_selector" {
  description = "The nodes its pods may run on, by their labels; any of them when empty (ADR 264)."
  type        = map(string)
  default     = {}

  validation {
    condition     = alltrue([for label in keys(var.node_selector) : length(label) > 0])
    error_message = "Name each label of the nodes."
  }
}

locals {
  namespace = "observability"
  # The repository's settings of the observability container: the files compose.yaml mounts into it.
  folder = "${var.repository}/deploy/observability"

  labels = {
    "app.kubernetes.io/name"       = "observability"
    "app.kubernetes.io/part-of"    = "payments-ledger"
    "app.kubernetes.io/managed-by" = "terraform"
  }
  selector = { "app.kubernetes.io/name" = "observability" }
  alertmanager_labels = {
    "app.kubernetes.io/name"       = "alertmanager"
    "app.kubernetes.io/part-of"    = "payments-ledger"
    "app.kubernetes.io/managed-by" = "terraform"
  }
  alertmanager_selector = { "app.kubernetes.io/name" = "alertmanager" }

  # The container's ports, by name: the collector's OTLP over HTTP and its receiver of Alertmanager's notifications
  # (deploy/observability/otelcol.yaml), Grafana, Prometheus, Tempo and Loki.
  ports = {
    otlp-http  = 4318
    alerts     = 8088
    grafana    = 3000
    prometheus = 9090
    tempo      = 3200
    loki       = 3100
  }

  # compose.yaml's &observability-environment, with the same values (ADR 211, 216), which a test compares: metrics kept
  # 30 days and never more than 1 GB, traces 3 days and logs 7 by their own settings; no program that reports its use;
  # Grafana to look and explore, which saves nothing and asks nothing of the internet.
  environment = {
    PROMETHEUS_EXTRA_ARGS                     = "--storage.tsdb.retention.time=30d --storage.tsdb.retention.size=1GB"
    PYROSCOPE_EXTRA_ARGS                      = "-usage-stats.enabled=false -self-profiling.disable-push=true"
    GF_AUTH_ANONYMOUS_ORG_ROLE                = "Viewer"
    GF_USERS_VIEWERS_CAN_EDIT                 = "true"
    GF_AUTH_DISABLE_LOGIN_FORM                = "true"
    GF_PLUGINS_PREINSTALL_DISABLED            = "true"
    GF_ANALYTICS_REPORTING_ENABLED            = "false"
    GF_ANALYTICS_CHECK_FOR_UPDATES            = "false"
    GF_ANALYTICS_CHECK_FOR_PLUGIN_UPDATES     = "false"
    GF_NEWS_NEWS_FEED_ENABLED                 = "false"
    GF_DASHBOARDS_DEFAULT_HOME_DASHBOARD_PATH = "/otel-lgtm/dashboards/ledger-overview.json"
  }

  # The files compose.yaml mounts one by one, each under the name it takes in the container's /otel-lgtm: the
  # collector's, Prometheus's, Tempo's and Loki's settings, and the operating windows of the objectives (ADR 213).
  files = {
    "otelcol-config.yaml" = file("${local.folder}/otelcol.yaml")
    "prometheus.yaml"     = file("${local.folder}/prometheus.yaml")
    "tempo-config.yaml"   = file("${local.folder}/tempo.yaml")
    "loki-config.yaml"    = file("${local.folder}/loki.yaml")
    "windows.yaml"        = file("${local.folder}/windows/operating.yaml")
  }

  # The folders compose.yaml mounts whole, each a ConfigMap at the same path: Prometheus's rules, Grafana's data sources
  # and its dashboards' provider, and the dashboards (ADR 211). A ConfigMap holds up to 1 MiB; the dashboards, the
  # largest, are about 130 KB.
  folders = {
    rules = {
      from    = "rules"
      pattern = "*.yaml"
      path    = "/otel-lgtm/rules"
    }
    datasources = {
      from    = "grafana/provisioning/datasources"
      pattern = "*.yaml"
      path    = "/otel-lgtm/grafana/conf/provisioning/datasources"
    }
    dashboard-providers = {
      from    = "grafana/provisioning/dashboards"
      pattern = "*.yaml"
      path    = "/otel-lgtm/grafana/conf/provisioning/dashboards"
    }
    dashboards = {
      from    = "grafana/dashboards"
      pattern = "*.json"
      path    = "/otel-lgtm/dashboards"
    }
  }
  contents = {
    for name, entry in local.folders : name => {
      for file_name in fileset("${local.folder}/${entry.from}", entry.pattern) :
      file_name => file("${local.folder}/${entry.from}/${file_name}")
    }
  }

  # Every file the container reads at its start: a change to one replaces the pod, since a file mounted on its own is
  # never refreshed and the programs read their settings when they start.
  checksum = sha256(jsonencode([local.files, local.contents]))

  # compose.yaml's own file: every notification goes to the collector's local test receiver (ADR 214).
  alertmanager_settings = file("${local.folder}/alertmanager.yaml")
}

# Pod Security Admission's baseline level, enforced, and the restricted level warned and audited: the observability
# container runs as root, as compose runs it (its image's defaults, ADR 177), which baseline admits and restricted does
# not; Alertmanager, beside it, keeps to restricted. The product's namespace keeps restricted, enforced.
resource "kubernetes_namespace_v1" "observability" {
  metadata {
    name = local.namespace
    labels = {
      "pod-security.kubernetes.io/enforce"         = "baseline"
      "pod-security.kubernetes.io/enforce-version" = "v1.37"
      "pod-security.kubernetes.io/warn"            = "restricted"
      "pod-security.kubernetes.io/audit"           = "restricted"
    }
  }
}

resource "kubernetes_config_map_v1" "files" {
  metadata {
    name      = "observability-files"
    namespace = kubernetes_namespace_v1.observability.metadata[0].name
    labels    = local.labels
  }
  data = local.files
}

resource "kubernetes_config_map_v1" "folders" {
  for_each = local.folders
  metadata {
    name      = "observability-${each.key}"
    namespace = kubernetes_namespace_v1.observability.metadata[0].name
    labels    = local.labels
  }
  data = local.contents[each.key]
}

resource "kubernetes_config_map_v1" "alertmanager" {
  metadata {
    name      = "alertmanager"
    namespace = kubernetes_namespace_v1.observability.metadata[0].name
    labels    = local.alertmanager_labels
  }
  data = {
    "alertmanager.yaml" = local.alertmanager_settings
  }
}

# Under the name compose gives the container: Alertmanager sends its notifications to observability:8088, as on
# compose's network. Grafana, Prometheus, Tempo and Loki are reached from this machine with kubectl port-forward.
resource "kubernetes_service_v1" "observability" {
  metadata {
    name      = "observability"
    namespace = kubernetes_namespace_v1.observability.metadata[0].name
    labels    = local.labels
  }
  spec {
    selector = local.selector
    dynamic "port" {
      for_each = local.ports
      content {
        name        = port.key
        port        = port.value
        target_port = port.key
      }
    }
  }
}

# Under the name Prometheus's settings and Grafana's data source give it (alertmanager:9093), as on compose's network.
resource "kubernetes_service_v1" "alertmanager" {
  metadata {
    name      = "alertmanager"
    namespace = kubernetes_namespace_v1.observability.metadata[0].name
    labels    = local.alertmanager_labels
  }
  spec {
    selector = local.alertmanager_selector
    port {
      name        = "alertmanager"
      port        = 9093
      target_port = "alertmanager"
    }
  }
}

# The collector admits the telemetry of the product's services only, on OTLP's port, Alertmanager's notifications on
# their own, and Prometheus's questions from the pods var.prometheus_readers names, on its port, when there are any;
# nothing else reaches the pod (kubectl port-forward, the way to Grafana and the others, crosses no network policy). It
# reaches the cluster's DNS and Alertmanager, and nothing outside the cluster.
resource "kubernetes_network_policy_v1" "observability" {
  metadata {
    name      = "observability"
    namespace = kubernetes_namespace_v1.observability.metadata[0].name
    labels    = local.labels
  }
  spec {
    pod_selector {
      match_labels = local.selector
    }
    policy_types = ["Ingress", "Egress"]
    ingress {
      dynamic "from" {
        for_each = var.clients
        content {
          namespace_selector {
            match_labels = { "kubernetes.io/metadata.name" = var.clients_namespace }
          }
          pod_selector {
            match_labels = from.value
          }
        }
      }
      ports {
        protocol = "TCP"
        port     = "4318"
      }
    }
    ingress {
      from {
        pod_selector {
          match_labels = local.alertmanager_selector
        }
      }
      ports {
        protocol = "TCP"
        port     = "8088"
      }
    }
    dynamic "ingress" {
      for_each = length(var.prometheus_readers) > 0 ? [var.prometheus_readers] : []
      content {
        dynamic "from" {
          for_each = ingress.value
          content {
            namespace_selector {
              match_labels = { "kubernetes.io/metadata.name" = from.value.namespace }
            }
            pod_selector {
              match_labels = from.value.labels
            }
          }
        }
        ports {
          protocol = "TCP"
          port     = tostring(local.ports.prometheus)
        }
      }
    }
    egress {
      to {
        pod_selector {
          match_labels = local.alertmanager_selector
        }
      }
      ports {
        protocol = "TCP"
        port     = "9093"
      }
    }
    egress {
      to {
        namespace_selector {
          match_labels = { "kubernetes.io/metadata.name" = "kube-system" }
        }
        pod_selector {
          match_labels = { "k8s-app" = "kube-dns" }
        }
      }
      ports {
        protocol = "UDP"
        port     = "53"
      }
      ports {
        protocol = "TCP"
        port     = "53"
      }
    }
  }
}

# Alertmanager admits Prometheus's alerts and Grafana's questions, from the observability container only; it reaches the
# cluster's DNS and the collector's receiver of its notifications, and nothing else.
resource "kubernetes_network_policy_v1" "alertmanager" {
  metadata {
    name      = "alertmanager"
    namespace = kubernetes_namespace_v1.observability.metadata[0].name
    labels    = local.alertmanager_labels
  }
  spec {
    pod_selector {
      match_labels = local.alertmanager_selector
    }
    policy_types = ["Ingress", "Egress"]
    ingress {
      from {
        pod_selector {
          match_labels = local.selector
        }
      }
      ports {
        protocol = "TCP"
        port     = "9093"
      }
    }
    egress {
      to {
        pod_selector {
          match_labels = local.selector
        }
      }
      ports {
        protocol = "TCP"
        port     = "8088"
      }
    }
    egress {
      to {
        namespace_selector {
          match_labels = { "kubernetes.io/metadata.name" = "kube-system" }
        }
        pod_selector {
          match_labels = { "k8s-app" = "kube-dns" }
        }
      }
      ports {
        protocol = "UDP"
        port     = "53"
      }
      ports {
        protocol = "TCP"
        port     = "53"
      }
    }
  }
}

# One pod, the old one stopped before the next starts (Recreate): never two of 2 GiB on the node, nor two Prometheus
# evaluating the same alerts. A Deployment, not a StatefulSet like PostgreSQL's: its data are the pod's own and go with
# it, so there is no volume to keep and no stable name to give.
resource "kubernetes_deployment_v1" "observability" {
  metadata {
    name      = "observability"
    namespace = kubernetes_namespace_v1.observability.metadata[0].name
    labels    = local.labels
  }
  spec {
    replicas = 1
    strategy {
      type = "Recreate"
    }
    selector {
      match_labels = local.selector
    }
    template {
      metadata {
        labels = local.labels
        annotations = {
          "checksum/settings" = local.checksum
        }
      }
      spec {
        automount_service_account_token  = false
        enable_service_links             = false
        termination_grace_period_seconds = 30
        node_selector                    = var.node_selector
        # The image's own user, root, as compose runs it (ADR 177), under the runtime's profile of system calls.
        security_context {
          seccomp_profile {
            type = "RuntimeDefault"
          }
        }
        container {
          name              = "observability"
          image             = var.image
          image_pull_policy = var.pull_policy
          dynamic "port" {
            for_each = local.ports
            content {
              name           = port.key
              container_port = port.value
            }
          }
          # The collector's health check (deploy/observability/otelcol.yaml), which the readiness asks.
          port {
            name           = "otelcol-health"
            container_port = 13133
          }
          dynamic "env" {
            for_each = local.environment
            content {
              name  = env.key
              value = env.value
            }
          }
          # compose's mem_limit.
          resources {
            requests = {
              cpu    = "100m"
              memory = "2Gi"
            }
            limits = {
              cpu    = "1"
              memory = "2Gi"
            }
          }
          # As far as baseline goes with a root image: nothing privileged, no privilege gained, no capability (every
          # program listens on a port above 1024). The root file system stays writable: the programs write inside the
          # image's own folders.
          security_context {
            run_as_non_root            = false
            allow_privilege_escalation = false
            privileged                 = false
            read_only_root_filesystem  = false
            capabilities {
              drop = ["ALL"]
            }
          }
          # Its start: up to 180 seconds for Grafana to answer (compose gives the container 120 before its health counts,
          # and a margin). Ready while the collector is, which is what the product and Alertmanager reach through the
          # Service; alive while Grafana answers.
          startup_probe {
            http_get {
              path = "/api/health"
              port = "grafana"
            }
            period_seconds    = 2
            timeout_seconds   = 3
            failure_threshold = 90
          }
          readiness_probe {
            http_get {
              path = "/ready"
              port = "otelcol-health"
            }
            period_seconds    = 10
            timeout_seconds   = 3
            failure_threshold = 3
          }
          liveness_probe {
            http_get {
              path = "/api/health"
              port = "grafana"
            }
            period_seconds    = 10
            timeout_seconds   = 3
            failure_threshold = 6
          }
          dynamic "volume_mount" {
            for_each = local.files
            content {
              name       = "files"
              mount_path = "/otel-lgtm/${volume_mount.key}"
              sub_path   = volume_mount.key
              read_only  = true
            }
          }
          dynamic "volume_mount" {
            for_each = local.folders
            content {
              name       = volume_mount.key
              mount_path = volume_mount.value.path
              read_only  = true
            }
          }
          volume_mount {
            name       = "data"
            mount_path = "/data"
          }
        }
        volume {
          name = "files"
          config_map {
            name = kubernetes_config_map_v1.files.metadata[0].name
          }
        }
        dynamic "volume" {
          for_each = kubernetes_config_map_v1.folders
          content {
            name = volume.key
            config_map {
              name = volume.value.metadata[0].name
            }
          }
        }
        # Every program's data (compose's volume observability-data), in the pod: bounded by each program's retention
        # and by this limit, past which the pod is evicted and another starts, empty.
        volume {
          name = "data"
          empty_dir {
            size_limit = "2Gi"
          }
        }
      }
    }
  }
  wait_for_rollout = true
  timeouts {
    create = "5m"
    update = "5m"
  }
}

# Alertmanager as compose runs it: as nobody, on a read-only root, without capabilities, what it silenced and sent kept
# in memory only. One pod, the old one stopped before the next starts, as the observability container's.
resource "kubernetes_deployment_v1" "alertmanager" {
  metadata {
    name      = "alertmanager"
    namespace = kubernetes_namespace_v1.observability.metadata[0].name
    labels    = local.alertmanager_labels
  }
  spec {
    replicas = 1
    strategy {
      type = "Recreate"
    }
    selector {
      match_labels = local.alertmanager_selector
    }
    template {
      metadata {
        labels = local.alertmanager_labels
        annotations = {
          "checksum/settings" = sha256(local.alertmanager_settings)
        }
      }
      spec {
        automount_service_account_token  = false
        enable_service_links             = false
        termination_grace_period_seconds = 10
        node_selector                    = var.node_selector
        # compose's user: "65534:65534".
        security_context {
          run_as_non_root = true
          run_as_user     = 65534
          run_as_group    = 65534
          fs_group        = 65534
          seccomp_profile {
            type = "RuntimeDefault"
          }
        }
        container {
          name              = "alertmanager"
          image             = var.alertmanager_image
          image_pull_policy = var.pull_policy
          # compose's command: its settings, its state in the folder below, and a single instance, with no cluster to
          # gossip with.
          args = [
            "--config.file=/etc/alertmanager/alertmanager.yaml",
            "--storage.path=/alertmanager",
            "--cluster.listen-address=",
          ]
          port {
            name           = "alertmanager"
            container_port = 9093
          }
          resources {
            requests = {
              cpu    = "25m"
              memory = "64Mi"
            }
            limits = {
              cpu    = "250m"
              memory = "64Mi"
            }
          }
          # Said again for the container: the provider sends what is left unsaid as false.
          security_context {
            run_as_non_root            = true
            allow_privilege_escalation = false
            read_only_root_filesystem  = true
            capabilities {
              drop = ["ALL"]
            }
          }
          readiness_probe {
            http_get {
              path = "/-/ready"
              port = "alertmanager"
            }
            period_seconds  = 5
            timeout_seconds = 2
          }
          liveness_probe {
            http_get {
              path = "/-/healthy"
              port = "alertmanager"
            }
            period_seconds    = 10
            timeout_seconds   = 2
            failure_threshold = 3
          }
          volume_mount {
            name       = "settings"
            mount_path = "/etc/alertmanager/alertmanager.yaml"
            sub_path   = "alertmanager.yaml"
            read_only  = true
          }
          volume_mount {
            name       = "state"
            mount_path = "/alertmanager"
          }
        }
        volume {
          name = "settings"
          config_map {
            name = kubernetes_config_map_v1.alertmanager.metadata[0].name
          }
        }
        # compose's tmpfs: what it silenced and what it sent, in memory.
        volume {
          name = "state"
          empty_dir {
            medium     = "Memory"
            size_limit = "16Mi"
          }
        }
      }
    }
  }
  wait_for_rollout = true
  timeouts {
    create = "5m"
    update = "5m"
  }
}

output "namespace" {
  description = "The namespace of the observability container and its Alertmanager."
  value       = kubernetes_namespace_v1.observability.metadata[0].name
}

output "service" {
  description = "The Service of the collector, Grafana, Prometheus, Tempo and Loki."
  value       = kubernetes_service_v1.observability.metadata[0].name
}

output "otlp_endpoint" {
  description = "Where the product's services send their telemetry: the collector's OTLP over HTTP."
  value       = "http://${kubernetes_service_v1.observability.metadata[0].name}.${kubernetes_namespace_v1.observability.metadata[0].name}.svc.cluster.local:4318"
}

output "selector" {
  description = "The observability container's pod labels, by which the product's network policies name the collector."
  value       = local.selector
}

output "prometheus_url" {
  description = "Prometheus's address inside the cluster, for the pods var.prometheus_readers names."
  value       = "http://${kubernetes_service_v1.observability.metadata[0].name}.${kubernetes_namespace_v1.observability.metadata[0].name}.svc.cluster.local:${local.ports.prometheus}"
}
