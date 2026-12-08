# One PostgreSQL for an environment that has no database of its own to name (ADR 199): a single instance, no replica, no
# backup, its data on a volume of the cluster that dies with it. The same image and settings as compose.yaml's
# postgres, but for the connections the cluster's replicas open. A dependency of the environment, never of the chart.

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
  description = "The image, as compose.yaml pins it, already in the node."
  type        = string
}

variable "database" {
  description = "The database and its administrator, as compose.yaml names them."
  type        = string
  default     = "ledger"
}

variable "admin_password" {
  description = "The Secret and key holding the administrator's password."
  type = object({
    name = string
    key  = string
  })
}

variable "clients" {
  description = "The pods that may connect, as label selectors (every other pod is refused, ADR 202)."
  type        = list(map(string))
}

variable "max_connections" {
  description = "compose's 60 is enough for one replica of each service; the cluster runs more."
  type        = number
  default     = 150
}

variable "node_selector" {
  description = "The node it runs on, by its labels; any of them when empty (ADR 264). Its volume stays on the first one."
  type        = map(string)
  default     = {}
}

locals {
  labels = {
    "app.kubernetes.io/name"       = "postgresql"
    "app.kubernetes.io/part-of"    = "payments-ledger"
    "app.kubernetes.io/managed-by" = "terraform"
  }
  selector = { "app.kubernetes.io/name" = "postgresql" }
}

resource "kubernetes_service_v1" "postgresql" {
  metadata {
    name      = "postgres"
    namespace = var.namespace
    labels    = local.labels
  }
  spec {
    selector = local.selector
    port {
      name        = "postgresql"
      port        = 5432
      target_port = "postgresql"
    }
  }
}

# Only the product's pods that need the database reach it; it reaches nothing.
resource "kubernetes_network_policy_v1" "postgresql" {
  metadata {
    name      = "postgresql"
    namespace = var.namespace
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
          pod_selector {
            match_labels = from.value
          }
        }
      }
      ports {
        protocol = "TCP"
        port     = "5432"
      }
    }
  }
}

resource "kubernetes_stateful_set_v1" "postgresql" {
  metadata {
    name      = "postgresql"
    namespace = var.namespace
    labels    = local.labels
  }
  spec {
    service_name = kubernetes_service_v1.postgresql.metadata[0].name
    replicas     = 1
    selector {
      match_labels = local.selector
    }
    persistent_volume_claim_retention_policy {
      when_deleted = "Delete"
      when_scaled  = "Delete"
    }
    template {
      metadata {
        labels = local.labels
      }
      spec {
        automount_service_account_token  = false
        enable_service_links             = false
        termination_grace_period_seconds = 30
        node_selector                    = var.node_selector
        # The image's own postgres user, which owns the data (compose's user: "70:70").
        security_context {
          run_as_non_root = true
          run_as_user     = 70
          run_as_group    = 70
          fs_group        = 70
          seccomp_profile {
            type = "RuntimeDefault"
          }
        }
        container {
          name              = "postgresql"
          image             = var.image
          image_pull_policy = "Never"
          # compose.yaml's command: errors without their detail or statement (ADR 179).
          args = [
            "postgres", "-c", "timezone=UTC", "-c", "log_timezone=UTC", "-c", "shared_buffers=128MB",
            "-c", "max_connections=${var.max_connections}", "-c", "log_error_verbosity=terse",
            "-c", "log_min_error_statement=panic",
          ]
          port {
            name           = "postgresql"
            container_port = 5432
          }
          env {
            name  = "POSTGRES_DB"
            value = var.database
          }
          env {
            name  = "POSTGRES_USER"
            value = var.database
          }
          env {
            name = "POSTGRES_PASSWORD"
            value_from {
              secret_key_ref {
                name = var.admin_password.name
                key  = var.admin_password.key
              }
            }
          }
          env {
            name  = "TZ"
            value = "UTC"
          }
          env {
            name  = "PGTZ"
            value = "UTC"
          }
          resources {
            requests = {
              cpu    = "100m"
              memory = "1Gi"
            }
            limits = {
              cpu    = "1"
              memory = "1Gi"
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
          startup_probe {
            exec {
              command = ["pg_isready", "-U", var.database, "-d", var.database]
            }
            period_seconds    = 1
            timeout_seconds   = 3
            failure_threshold = 120
          }
          readiness_probe {
            exec {
              command = ["pg_isready", "-U", var.database, "-d", var.database]
            }
            period_seconds    = 10
            timeout_seconds   = 3
            failure_threshold = 3
          }
          liveness_probe {
            exec {
              command = ["pg_isready", "-U", var.database, "-d", var.database]
            }
            period_seconds    = 10
            timeout_seconds   = 3
            failure_threshold = 6
          }
          volume_mount {
            name       = "data"
            mount_path = "/var/lib/postgresql"
          }
          volume_mount {
            name       = "run"
            mount_path = "/var/run/postgresql"
          }
          volume_mount {
            name       = "tmp"
            mount_path = "/tmp"
          }
          volume_mount {
            name       = "shm"
            mount_path = "/dev/shm"
          }
        }
        volume {
          name = "run"
          empty_dir {
            medium     = "Memory"
            size_limit = "16Mi"
          }
        }
        volume {
          name = "tmp"
          empty_dir {
            medium     = "Memory"
            size_limit = "64Mi"
          }
        }
        # compose's shm_size: parallel queries share memory through /dev/shm.
        volume {
          name = "shm"
          empty_dir {
            medium     = "Memory"
            size_limit = "256Mi"
          }
        }
      }
    }
    volume_claim_template {
      metadata {
        name = "data"
      }
      spec {
        access_modes       = ["ReadWriteOnce"]
        storage_class_name = "standard"
        resources {
          requests = {
            storage = "2Gi"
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

output "host" {
  value = kubernetes_service_v1.postgresql.metadata[0].name
}

output "selector" {
  value = local.selector
}

output "ready" {
  description = "Known once the database answers."
  value       = kubernetes_stateful_set_v1.postgresql.id
}
