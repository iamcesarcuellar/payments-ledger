# What the environment's commands give it (deploy/cluster/env.sh and deploy/cluster/up.sh, as TF_VAR_ variables).

variable "repository" {
  description = "The repository's root: its scripts, its chart, compose.yaml and the local values."
  type        = string
}

variable "cluster_dir" {
  description = "The folder of the cluster's working files (target/cluster): its kubeconfig and its authority's certificate."
  type        = string
}

variable "images_tag" {
  description = "The tag of the product's images in the node, as sh deploy/cluster/cluster.sh tag draws it."
  type        = string
}

variable "observability" {
  description = "Brings up the observability container and its Alertmanager in the cluster, and turns the services' telemetry on towards it."
  type        = bool
  default     = false
}

variable "blue_green" {
  description = "Installs Argo Rollouts' controller and the product in the blue-green form of the changes of version, analyzed against the observability's Prometheus (ADR 225, 226)."
  type        = bool
  default     = false

  validation {
    condition     = !var.blue_green || var.observability
    error_message = "The blue-green form needs the observability, whose Prometheus its analyses ask."
  }
}

variable "chart" {
  description = "The product's chart: the repository's own unless named. The rehearsal of the changes of version names a copy it changes, to show that each of its checks bites (make test-versions VERSIONS_BITE=..., ADR 233)."
  type        = string
  default     = null
}

variable "analysis" {
  description = "The analyses' windows: operating, or the rehearsal's shorter ones (make test-versions, ADR 228)."
  type        = string
  default     = "operating"

  validation {
    condition     = contains(["operating", "rehearsal"], var.analysis)
    error_message = "The analyses' windows are operating or rehearsal."
  }
}

variable "rollouts_chart" {
  description = "Argo Rollouts' chart, as make cluster-tools downloads and checks it (deploy/cluster/tools.env)."
  type        = string
  default     = ""
}

variable "nodes" {
  description = "The cluster's nodes: one, with a Kafka of one broker; or three, with a Kafka of three, one on each (ADR 262, 264)."
  type        = number
  default     = 1

  validation {
    condition     = contains([1, 3], var.nodes)
    error_message = "The cluster has one node or three."
  }
}

variable "strimzi_chart" {
  description = "The chart of Strimzi's operator, which runs the three brokers, as make cluster-tools downloads and checks it (deploy/cluster/tools.env)."
  type        = string
  default     = ""
}
