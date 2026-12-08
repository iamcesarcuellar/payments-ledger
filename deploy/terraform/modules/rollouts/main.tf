# The controller of the changes of version (ADR 226): Argo Rollouts, installed from the chart its project publishes, as
# make cluster-tools downloads it and checks it against its published digest (deploy/cluster/tools.env), with its
# definitions (Rollout, AnalysisTemplate, AnalysisRun and the others), in a namespace of its own that admits only
# restricted pods. One replica, its image the one compose.yaml pins, its logs in JSON; no dashboard, no notification
# configured, and none of the roles its chart offers for traffic routers and for the cluster's own roles, which no
# environment uses.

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
  description = "Argo Rollouts' chart: the archive make cluster-tools downloaded and checked."
  type        = string

  validation {
    condition     = can(regex("argo-rollouts-[0-9.]+\\.tgz$", var.chart)) && fileexists(var.chart)
    error_message = "Argo Rollouts' chart is not there: run make cluster-tools."
  }
}

variable "image" {
  description = "The controller's image, by its tag: as compose.yaml pins it, already in the node, or as the cluster's registry has it."
  type        = string

  validation {
    condition     = can(regex("^[^\\s@:/]+/[^\\s@:]+:[^\\s@:/]+$", var.image))
    error_message = "Name the image by its registry and its tag: registry/repository:tag."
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

variable "node_selector" {
  description = "The nodes the controller may run on, by their labels; any of them when empty (ADR 264)."
  type        = map(string)
  default     = {}

  validation {
    condition     = alltrue([for label in keys(var.node_selector) : length(label) > 0])
    error_message = "Name each label of the nodes."
  }
}

locals {
  namespace  = "argo-rollouts"
  release    = "argo-rollouts"
  repository = split(":", var.image)[0]
  # The labels of the controller's pods, by which the observability's network policy admits it to Prometheus: the
  # controller of this release, no other pod of its namespace.
  selector = {
    "app.kubernetes.io/name"      = "argo-rollouts"
    "app.kubernetes.io/instance"  = local.release
    "app.kubernetes.io/component" = "rollouts-controller"
  }
}

resource "kubernetes_namespace_v1" "rollouts" {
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

resource "helm_release" "rollouts" {
  name             = local.release
  namespace        = kubernetes_namespace_v1.rollouts.metadata[0].name
  create_namespace = false
  chart            = var.chart
  values = [yamlencode({
    installCRDs                 = true
    keepCRDs                    = false
    createClusterAggregateRoles = false
    providerRBAC                = { enabled = false }
    dashboard                   = { enabled = false }
    controller = {
      replicas     = 1
      nodeSelector = var.node_selector
      image = {
        registry   = split("/", local.repository)[0]
        repository = join("/", slice(split("/", local.repository), 1, length(split("/", local.repository))))
        tag        = split(":", var.image)[1]
        pullPolicy = var.pull_policy
      }
      logging = { format = "json" }
      resources = {
        requests = { cpu = "25m", memory = "192Mi" }
        limits   = { cpu = "500m", memory = "192Mi" }
      }
      metrics = { enabled = false }
    }
  })]
  wait    = true
  timeout = 300
}

output "namespace" {
  value = kubernetes_namespace_v1.rollouts.metadata[0].name
}

output "selector" {
  description = "The labels of the controller's pods."
  value       = local.selector
}
