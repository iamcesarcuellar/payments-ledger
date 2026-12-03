# One Kafka node for an environment that has no Kafka of its own to name (ADR 199): KRaft, broker and controller in one
# process, no replica, its data on a volume of the cluster that dies with it. The same image, settings and logging as
# compose.yaml's kafka. A dependency of the environment, never of the chart.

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

variable "settings" {
  description = "compose.yaml's x-kafka-environment, as it is there."
  type        = map(string)
}

variable "logging" {
  description = "The broker's log4j2 configuration (deploy/kafka/log4j2.yaml), the console only."
  type        = string
}

variable "clients" {
  description = "The pods that may connect, as label selectors (every other pod is refused, ADR 202)."
  type        = list(map(string))
}

locals {
  labels = {
    "app.kubernetes.io/name"       = "kafka"
    "app.kubernetes.io/part-of"    = "payments-ledger"
    "app.kubernetes.io/managed-by" = "terraform"
  }
  selector = { "app.kubernetes.io/name" = "kafka" }
}

resource "kubernetes_config_map_v1" "logging" {
  metadata {
    name      = "kafka-logging"
    namespace = var.namespace
    labels    = local.labels
  }
  data = {
    "log4j2.yaml" = var.logging
  }
}

# The name the broker advertises (kafka:9092), as on compose's network.
resource "kubernetes_service_v1" "kafka" {
  metadata {
    name      = "kafka"
    namespace = var.namespace
    labels    = local.labels
  }
  spec {
    selector = local.selector
    port {
      name        = "kafka"
      port        = 9092
      target_port = "kafka"
    }
  }
}

# Only the services that produce or consume reach the broker; it reaches nothing but itself.
resource "kubernetes_network_policy_v1" "kafka" {
  metadata {
    name      = "kafka"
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
        port     = "9092"
      }
    }
  }
}

resource "kubernetes_stateful_set_v1" "kafka" {
  metadata {
    name      = "kafka"
    namespace = var.namespace
    labels    = local.labels
  }
  spec {
    service_name = kubernetes_service_v1.kafka.metadata[0].name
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
        annotations = {
          "checksum/logging" = sha256(var.logging)
        }
      }
      spec {
        automount_service_account_token = false
        # The image turns every variable that starts with KAFKA_ into a setting of the broker: the variables a Service
        # named kafka would add (KAFKA_PORT and the others) must not reach it.
        enable_service_links             = false
        termination_grace_period_seconds = 60
        # The image's own user (compose's user: "1000:1000").
        security_context {
          run_as_non_root = true
          run_as_user     = 1000
          run_as_group    = 1000
          fs_group        = 1000
          seccomp_profile {
            type = "RuntimeDefault"
          }
        }
        container {
          name              = "kafka"
          image             = var.image
          image_pull_policy = "Never"
          port {
            name           = "kafka"
            container_port = 9092
          }
          dynamic "env" {
            for_each = var.settings
            content {
              name  = env.key
              value = env.value
            }
          }
          resources {
            requests = {
              cpu    = "100m"
              memory = "768Mi"
            }
            limits = {
              cpu    = "1"
              memory = "768Mi"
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
          # compose's health check: the broker's port is open.
          startup_probe {
            tcp_socket {
              port = "kafka"
            }
            period_seconds    = 1
            failure_threshold = 120
          }
          readiness_probe {
            tcp_socket {
              port = "kafka"
            }
            period_seconds    = 10
            timeout_seconds   = 3
            failure_threshold = 3
          }
          liveness_probe {
            tcp_socket {
              port = "kafka"
            }
            period_seconds    = 10
            timeout_seconds   = 3
            failure_threshold = 6
          }
          volume_mount {
            name       = "data"
            mount_path = "/var/lib/kafka/data"
          }
          # Where the image writes its final configuration at each start, and its logs' folder: temporary space.
          volume_mount {
            name       = "config"
            mount_path = "/opt/kafka/config"
          }
          volume_mount {
            name       = "tmp"
            mount_path = "/tmp"
          }
          volume_mount {
            name       = "logging"
            mount_path = "/etc/kafka/docker/log4j2.yaml"
            sub_path   = "log4j2.yaml"
            read_only  = true
          }
        }
        volume {
          name = "config"
          empty_dir {
            medium     = "Memory"
            size_limit = "8Mi"
          }
        }
        volume {
          name = "tmp"
          empty_dir {
            medium     = "Memory"
            size_limit = "64Mi"
          }
        }
        volume {
          name = "logging"
          config_map {
            name = kubernetes_config_map_v1.logging.metadata[0].name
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
            storage = "4Gi"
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

output "bootstrap_servers" {
  value = "${kubernetes_service_v1.kafka.metadata[0].name}:9092"
}

output "selector" {
  value = local.selector
}

output "ready" {
  description = "Known once the broker's port is open."
  value       = kubernetes_stateful_set_v1.kafka.id
}
