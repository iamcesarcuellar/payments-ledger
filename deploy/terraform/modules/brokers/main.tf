# Kafka with three brokers, for an environment that asks for them (ADR 262): the resources Strimzi's operator looks after
# (the module strimzi, ADR 263), from the chart beside this file. Three copies of each topic, a write acknowledged once
# two of them have it; over TLS, with a user of its own for each service that reaches it, as a managed Kafka asks (ADR
# 238, 244), and at the version the cloud offers. The certificate of the authority that signs the brokers' certificates is
# an output: a service trusts it alone for Kafka (ADR 265).

terraform {
  required_providers {
    helm = {
      source = "hashicorp/helm"
    }
    kubernetes = {
      source = "hashicorp/kubernetes"
    }
  }
}

variable "namespace" {
  description = "The namespace of the product, which the operator watches. The operator must run already: its chart brings the definitions of these resources."
  type        = string
}

variable "image" {
  description = "Strimzi's image of Kafka, by its tag, as compose.yaml pins it: it names the version, and the operator's chart has the same one."
  type        = string

  validation {
    condition     = can(regex("-kafka-[0-9]+\\.[0-9]+\\.[0-9]+$", var.image))
    error_message = "Name Strimzi's image of Kafka by its tag, which ends with Kafka's version."
  }
}

variable "clients" {
  description = "The pods that may connect, as label selectors (every other pod is refused, ADR 202)."
  type        = list(map(string))
}

variable "repository" {
  description = "The repository's root, where deploy/cluster/wait.sh is."
  type        = string
}

locals {
  name = "ledger"
}

resource "helm_release" "kafka" {
  name             = local.name
  namespace        = var.namespace
  create_namespace = false
  chart            = "${path.module}/chart"
  values = [yamlencode({
    version = regex("[0-9.]+$", var.image)
    clients = var.clients
    brokers = {
      # 1 GiB at most: with 768 MiB, the kernel killed a broker whose JVM had taken 374 MiB beside its heap.
      heap = "384m"
      resources = {
        requests = { cpu = "100m", memory = "768Mi" }
        limits   = { cpu = "1", memory = "1Gi" }
      }
    }
    controllers = {
      heap = "192m"
      resources = {
        requests = { cpu = "50m", memory = "512Mi" }
        limits   = { cpu = "1", memory = "512Mi" }
      }
    }
    userOperator = {
      heap = "128m"
      resources = {
        requests = { cpu = "25m", memory = "256Mi" }
        limits   = { cpu = "500m", memory = "256Mi" }
      }
    }
  })]
  wait    = true
  timeout = 300
}

# The operator makes the brokers and the users out of those resources: until they are ready, nothing of the product starts.
resource "terraform_data" "ready" {
  triggers_replace = [helm_release.kafka.id]

  provisioner "local-exec" {
    command     = "sh deploy/cluster/wait.sh kafka ${local.name} ledger-api ledger-worker ledger-inspector"
    working_dir = var.repository
  }
}

# The authority Strimzi makes for this Kafka, and signs its brokers' certificates with.
data "kubernetes_secret_v1" "authority" {
  metadata {
    name      = "${local.name}-cluster-ca-cert"
    namespace = var.namespace
  }
  depends_on = [terraform_data.ready]
}

output "bootstrap_servers" {
  value = "${local.name}-kafka-bootstrap.${var.namespace}.svc:9093"
}

output "selector" {
  description = "The labels of the brokers' pods."
  value       = { "strimzi.io/cluster" = local.name, "strimzi.io/name" = "${local.name}-kafka" }
}

output "authority" {
  description = "The certificate of the authority that signs the brokers' certificates, in PEM: public, like any certificate."
  value       = nonsensitive(data.kubernetes_secret_v1.authority.data["ca.crt"])
}

output "users" {
  description = "Each service's user, whose password is in the Secret of its name, under the key password."
  value       = { api = "ledger-api", worker = "ledger-worker" }
}
