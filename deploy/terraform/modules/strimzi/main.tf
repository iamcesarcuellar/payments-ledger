# The operator of Kafka with three brokers (ADR 263): Strimzi, installed from the chart its project publishes, as make
# cluster-tools downloads it and checks it against its published digest (deploy/cluster/tools.env), with its definitions
# (Kafka, KafkaNodePool, KafkaUser and the others), in a namespace of its own that admits only restricted pods. It
# watches the product's namespace alone, where the brokers live, and gives its own pods and the brokers' the restricted
# profile that namespace asks for. One replica, its image the one compose.yaml pins; no dashboard, no Kafka Connect,
# bridge or mirror maker, which no environment uses.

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

variable "chart" {
  description = "Strimzi's chart: the archive make cluster-tools downloaded and checked."
  type        = string

  validation {
    condition     = can(regex("strimzi-kafka-operator-helm-3-chart-[0-9.]+\\.tgz$", var.chart)) && fileexists(var.chart)
    error_message = "Strimzi's chart is not there: run make cluster-tools."
  }
}

variable "watched" {
  description = "The namespace whose Kafka resources the operator looks after: the product's, which must exist."
  type        = string
}

variable "node_selector" {
  description = "The node the operator's pod runs on, by its labels; any node when empty."
  type        = map(string)
  default     = {}
}

locals {
  namespace = "strimzi"
}

resource "kubernetes_namespace_v1" "strimzi" {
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

resource "helm_release" "operator" {
  name             = "strimzi"
  namespace        = kubernetes_namespace_v1.strimzi.metadata[0].name
  create_namespace = false
  chart            = var.chart
  values = [yamlencode({
    watchNamespaces = [var.watched]
    # Its images, and those of the brokers it creates, are the ones loaded into the nodes: never pulled (ADR 200).
    image        = { imagePullPolicy = "Never" }
    nodeSelector = var.node_selector
    # The brokers' pods in the restricted profile their namespace enforces.
    extraEnvs  = [{ name = "STRIMZI_POD_SECURITY_PROVIDER_CLASS", value = "restricted" }]
    resources  = { requests = { cpu = "50m", memory = "384Mi" }, limits = { cpu = "1", memory = "384Mi" } }
    dashboards = { enabled = false }
  })]
  wait    = true
  timeout = 300
}

output "namespace" {
  value = kubernetes_namespace_v1.strimzi.metadata[0].name
}

output "ready" {
  description = "Known once the operator runs: its definitions exist and it watches the product's namespace."
  value       = helm_release.operator.id
}
