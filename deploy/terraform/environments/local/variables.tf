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
