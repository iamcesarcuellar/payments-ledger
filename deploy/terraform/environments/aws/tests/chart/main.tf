# The product's chart, drawn by Helm itself with the values an environment gives it and nothing else, without a cluster:
# what a test asks to know whether the environment gives the chart everything it asks for.

terraform {
  required_providers {
    helm = {
      source = "hashicorp/helm"
    }
  }
}

variable "chart" {
  description = "The chart's folder."
  type        = string
}

variable "namespace" {
  description = "The namespace the chart would be installed in."
  type        = string
}

variable "values" {
  description = "The values the environment gives the chart."
  type        = any
}

data "helm_template" "product" {
  name         = "payments-ledger"
  namespace    = var.namespace
  chart        = var.chart
  values       = [yamlencode(var.values)]
  kube_version = "1.37.0"
}

locals {
  drawn = data.helm_template.product.manifest
  # The ConfigMaps the chart makes itself.
  own = flatten(regexall("(?m)^kind: ConfigMap\\nmetadata:\\n(?:  .*\\n)*?  name: (\\S+)$", local.drawn))
}

output "secrets" {
  description = "Every value of a Secret the chart asks for: its Secret and its key."
  value       = distinct(regexall("secretKeyRef:\\s+name: \"?([^\\s\"]+)\"?\\s+key: \"?([^\\s\"]+)\"?", local.drawn))
}

output "config_maps" {
  description = "Every ConfigMap the chart mounts and does not make."
  value       = setsubtract(flatten(regexall("configMap:\\s+name: \"?([^\\s\"]+)\"?", local.drawn)), local.own)
}

output "digests" {
  description = "The digest of every image the chart runs."
  value       = distinct(flatten(regexall("image: \"?[^\\s\"]+@(sha256:[0-9a-f]{64})\"?", local.drawn)))
}
