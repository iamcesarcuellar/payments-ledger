# The entrance of the panel and the API over HTTPS (ADR 201): a web server that ends TLS with the certificate it is
# given, and forwards the API's paths to the API and every other path to the panel, saying how the request arrived
# (X-Forwarded-Proto: https) and from where (X-Forwarded-For: the address that reached it, and only it). The API and
# the panel trust it as the proxy in front of them (ADR 161). Published on a port of the cluster's node.

terraform {
  required_providers {
    kubernetes = {
      source = "hashicorp/kubernetes"
    }
  }
}

variable "namespace" {
  type = string
}

variable "image" {
  description = "The web server's image, as compose.yaml pins it, already in the node."
  type        = string
}

variable "host" {
  description = "The name the entrance answers to, which its certificate carries."
  type        = string
}

variable "certificate" {
  description = "The certificate (PEM, with its chain) and its private key (PEM)."
  type = object({
    certificate = string
    private_key = string
  })
  sensitive = true
}

variable "node_port" {
  description = "The port of the cluster's node the entrance is published on."
  type        = number
}

variable "panel" {
  description = "The panel's Service, by its full name, and its port."
  type        = string
}

variable "api" {
  description = "The API's Service, by its full name, and its port."
  type        = string
}

variable "backends" {
  description = "The pods the entrance forwards to, as label selectors, for its network policy."
  type        = list(map(string))
}

variable "resolver" {
  description = "The cluster's DNS service, asked for the Services' addresses at each request."
  type        = string
  default     = "kube-dns.kube-system.svc.cluster.local"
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
    replicas = 1
    selector {
      match_labels = local.selector
    }
    template {
      metadata {
        labels = local.labels
        annotations = {
          "checksum/configuration" = sha256(local.configuration)
          "checksum/certificate"   = sha256(var.certificate.certificate)
        }
      }
      spec {
        automount_service_account_token  = false
        enable_service_links             = false
        termination_grace_period_seconds = 10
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
          image_pull_policy = "Never"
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
            secret_name = kubernetes_secret_v1.certificate.metadata[0].name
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
