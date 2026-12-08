# The entrance of the panel and the API over HTTPS (ADR 201): a web server that ends TLS with the certificate it is
# given, and forwards the API's paths to the API and every other path to the panel, saying how the request arrived
# (X-Forwarded-Proto: https) and from where (X-Forwarded-For: the address that reached it, and only it). The API and
# the panel trust it as the proxy in front of them (ADR 161). Published on a port of the cluster's nodes: the local
# cluster's only one, or, in the cloud, the ones a load balancer sends to (ADR 247).

terraform {
  required_providers {
    kubernetes = {
      source = "hashicorp/kubernetes"
    }
  }
}

variable "namespace" {
  description = "The namespace the entrance runs in: the product's."
  type        = string

  validation {
    condition     = length(var.namespace) > 0
    error_message = "Name the namespace the entrance runs in."
  }
}

variable "image" {
  description = "The web server's image, by its tag: as compose.yaml pins it, already in the node, or as the cluster's registry has it."
  type        = string

  validation {
    condition     = can(regex("^[^\\s@]+:[^\\s@:/]+$", var.image))
    error_message = "Name the image by its tag: registry/repository:tag."
  }
}

variable "pull_policy" {
  description = "When the nodes pull the image: never, as the local cluster's, which holds it, or if they do not have it."
  type        = string
  default     = "Never"

  validation {
    condition     = contains(["Never", "IfNotPresent"], var.pull_policy)
    error_message = "The image is pulled Never or IfNotPresent."
  }
}

variable "replicas" {
  description = "How many pods of the entrance run: one on a cluster of one node; more, each on a node of its own."
  type        = number
  default     = 1

  validation {
    condition     = var.replicas >= 1 && floor(var.replicas) == var.replicas
    error_message = "The entrance has one pod at least."
  }
}

variable "host" {
  description = "The name the entrance answers to, which its certificate carries."
  type        = string

  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9.-]*[a-z0-9]$", var.host))
    error_message = "The entrance's name is a host's, in lowercase."
  }
}

variable "certificate" {
  description = "The certificate (PEM, with its chain) and its private key (PEM), for the Secret the module makes; null with a Secret made elsewhere."
  type = object({
    certificate = string
    private_key = string
  })
  sensitive = true
  default   = null

  validation {
    condition     = try(strcontains(var.certificate.certificate, "-----BEGIN CERTIFICATE-----"), true)
    error_message = "The entrance's certificate is in PEM."
  }
}

variable "certificate_secret" {
  description = "A Secret of type kubernetes.io/tls made elsewhere, which holds the certificate and its key, and the checksum of its certificate, which replaces the pods when it changes; null with a certificate of one's own."
  type = object({
    name     = string
    checksum = string
  })
  default = null

  validation {
    condition     = (var.certificate_secret == null) != (nonsensitive(var.certificate == null))
    error_message = "Give the entrance its certificate and key, or the Secret that holds them: one of the two."
  }
}

variable "node_port" {
  description = "The port of the cluster's nodes the entrance is published on."
  type        = number

  validation {
    condition     = var.node_port >= 30000 && var.node_port <= 32767
    error_message = "A port of the nodes is from 30000 to 32767."
  }
}

variable "panel" {
  description = "The panel's Service, by its full name, and its port."
  type        = string

  validation {
    condition     = can(regex("^[a-z0-9.-]+:[0-9]+$", var.panel))
    error_message = "Name the panel's Service and its port: name:port."
  }
}

variable "api" {
  description = "The API's Service, by its full name, and its port."
  type        = string

  validation {
    condition     = can(regex("^[a-z0-9.-]+:[0-9]+$", var.api))
    error_message = "Name the API's Service and its port: name:port."
  }
}

variable "backends" {
  description = "The pods the entrance forwards to, as label selectors, for its network policy."
  type        = list(map(string))

  validation {
    condition     = length(var.backends) > 0 && alltrue([for labels in var.backends : length(labels) > 0])
    error_message = "Name the pods the entrance forwards to: a rule that names none lets it reach every address."
  }
}

variable "resolver" {
  description = "The cluster's DNS service, asked for the Services' addresses at each request."
  type        = string
  default     = "kube-dns.kube-system.svc.cluster.local"

  validation {
    condition     = can(regex("^[a-z0-9.-]+$", var.resolver))
    error_message = "Name the cluster's DNS service by its full name."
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
  labels = {
    "app.kubernetes.io/name"       = "entrance"
    "app.kubernetes.io/part-of"    = "payments-ledger"
    "app.kubernetes.io/managed-by" = "terraform"
  }
  selector = { "app.kubernetes.io/name" = "entrance" }
  configuration = templatefile("${path.module}/nginx.conf", {
    host     = var.host
    resolver = var.resolver
    panel    = var.panel
    api      = var.api
  })
}

resource "kubernetes_secret_v1" "certificate" {
  count = var.certificate_secret == null ? 1 : 0

  metadata {
    name      = "entrance-certificate"
    namespace = var.namespace
    labels    = local.labels
  }
  type = "kubernetes.io/tls"
  data = {
    "tls.crt" = var.certificate.certificate
    "tls.key" = var.certificate.private_key
  }
}

resource "kubernetes_config_map_v1" "configuration" {
  metadata {
    name      = "entrance"
    namespace = var.namespace
    labels    = local.labels
  }
  data = {
    "nginx.conf" = local.configuration
  }
}

# Anyone may reach the entrance; it reaches the panel, the API and the cluster's DNS only.
resource "kubernetes_network_policy_v1" "entrance" {
  metadata {
    name      = "entrance"
    namespace = var.namespace
    labels    = local.labels
  }
  spec {
    pod_selector {
      match_labels = local.selector
    }
    policy_types = ["Ingress", "Egress"]
    ingress {
      ports {
        protocol = "TCP"
        port     = "8443"
      }
    }
    egress {
      dynamic "to" {
        for_each = var.backends
        content {
          pod_selector {
            match_labels = to.value
          }
        }
      }
      ports {
        protocol = "TCP"
        port     = "8080"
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

resource "kubernetes_deployment_v1" "entrance" {
  metadata {
    name      = "entrance"
    namespace = var.namespace
    labels    = local.labels
  }
  spec {
    replicas = var.replicas
    selector {
      match_labels = local.selector
    }
    template {
      metadata {
        labels = local.labels
        annotations = {
          "checksum/configuration" = sha256(local.configuration)
          "checksum/certificate"   = var.certificate_secret == null ? sha256(var.certificate.certificate) : var.certificate_secret.checksum
        }
      }
      spec {
        automount_service_account_token  = false
        enable_service_links             = false
        termination_grace_period_seconds = 10
        node_selector                    = var.node_selector
        # Several pods: one on each node, which answers by itself for what reaches it; the new pods of an update are
        # spread among themselves, whatever the old ones' places.
        dynamic "topology_spread_constraint" {
          for_each = var.replicas > 1 ? [1] : []
          content {
            max_skew           = 1
            topology_key       = "kubernetes.io/hostname"
            when_unsatisfiable = "DoNotSchedule"
            match_label_keys   = ["pod-template-hash"]
            label_selector {
              match_labels = local.selector
            }
          }
        }
        # The image's own unprivileged nginx user; the server listens on a port above 1024.
        security_context {
          run_as_non_root = true
          run_as_user     = 101
          run_as_group    = 101
          seccomp_profile {
            type = "RuntimeDefault"
          }
        }
        container {
          name              = "entrance"
          image             = var.image
          image_pull_policy = var.pull_policy
          # The server alone: the image's start-up scripts would rewrite its configuration, which is read-only here.
          command = ["nginx", "-g", "daemon off;"]
          port {
            name           = "https"
            container_port = 8443
          }
          resources {
            requests = {
              cpu    = "25m"
              memory = "32Mi"
            }
            limits = {
              cpu    = "250m"
              memory = "32Mi"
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
              path   = "/healthz"
              port   = "https"
              scheme = "HTTPS"
            }
            period_seconds  = 5
            timeout_seconds = 2
          }
          liveness_probe {
            http_get {
              path   = "/healthz"
              port   = "https"
              scheme = "HTTPS"
            }
            period_seconds    = 10
            timeout_seconds   = 2
            failure_threshold = 3
          }
          volume_mount {
            name       = "configuration"
            mount_path = "/etc/nginx/nginx.conf"
            sub_path   = "nginx.conf"
            read_only  = true
          }
          volume_mount {
            name       = "certificate"
            mount_path = "/etc/nginx/tls"
            read_only  = true
          }
          volume_mount {
            name       = "tmp"
            mount_path = "/tmp"
          }
        }
        volume {
          name = "configuration"
          config_map {
            name = kubernetes_config_map_v1.configuration.metadata[0].name
          }
        }
        volume {
          name = "certificate"
          secret {
            secret_name = var.certificate_secret == null ? kubernetes_secret_v1.certificate[0].metadata[0].name : var.certificate_secret.name
          }
        }
        volume {
          name = "tmp"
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
    create = "3m"
    update = "3m"
  }
}

# While the nodes are replaced, one after another, only one pod of several is away at a time.
resource "kubernetes_pod_disruption_budget_v1" "entrance" {
  count = var.replicas > 1 ? 1 : 0

  metadata {
    name      = "entrance"
    namespace = var.namespace
    labels    = local.labels
  }
  spec {
    max_unavailable = "1"
    selector {
      match_labels = local.selector
    }
  }
}

# Published on the node's port as it reaches the node: the API sees the address of whoever connected (the machine, for
# a browser on it), not the node's.
resource "kubernetes_service_v1" "entrance" {
  metadata {
    name      = "entrance"
    namespace = var.namespace
    labels    = local.labels
  }
  spec {
    type                    = "NodePort"
    external_traffic_policy = "Local"
    selector                = local.selector
    port {
      name        = "https"
      port        = 8443
      target_port = "https"
      node_port   = var.node_port
    }
  }
}

output "selector" {
  value = local.selector
}
