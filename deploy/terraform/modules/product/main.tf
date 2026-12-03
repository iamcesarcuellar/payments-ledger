# The product, installed from its chart (deploy/chart, ADR 190) with the values an environment gives it: the migration
# jobs first, as hooks the install waits for, then the API, the worker, the panel and, when asked, the simulator. A
# failed migration stops the install, and no service of the new version starts. The chart reads its Secrets by
# reference; the environment creates them.

terraform {
  required_providers {
    helm = {
      source = "hashicorp/helm"
    }
  }
}

variable "namespace" {
  type = string
}

variable "chart" {
  description = "The chart's folder."
  type        = string
}

variable "values" {
  description = "The values' documents, in order: the environment's file first, then what the environment computes."
  type        = list(string)
}

variable "environment" {
  description = "The environment the services run as (LEDGER_ENVIRONMENT, ADR 160)."
  type        = string
}

variable "timeout" {
  description = "How long the install may take, in seconds, the migration jobs included."
  type        = number
  default     = 900
}

locals {
  # A local chart is installed again when one of its files changes, not only its values: its checksum is the release's
  # description, which an upgrade rewrites.
  chart_files    = sort(fileset(var.chart, "**"))
  chart_checksum = sha256(join("", [for file in local.chart_files : filesha256("${var.chart}/${file}")]))
}

resource "helm_release" "product" {
  name             = "payments-ledger"
  namespace        = var.namespace
  create_namespace = false
  chart            = var.chart
  description      = "chart ${substr(local.chart_checksum, 0, 12)}"
  values           = var.values
  set = [
    {
      name  = "environment"
      value = var.environment
    },
  ]
  # The install waits for the migration jobs, which are hooks; the environment's commands wait for the workloads, and
  # name the first that fails (deploy/cluster/wait.sh).
  wait          = false
  wait_for_jobs = false
  timeout       = var.timeout
  max_history   = 5
}

output "name" {
  value = helm_release.product.name
}

output "revision" {
  value = helm_release.product.metadata.revision
}
