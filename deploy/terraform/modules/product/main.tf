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
  description = "The namespace the product runs in, which holds the Secrets its chart reads."
  type        = string

  validation {
    condition     = length(var.namespace) > 0
    error_message = "Name the namespace the product runs in."
  }
}

variable "chart" {
  description = "The chart's folder."
  type        = string

  validation {
    condition     = fileexists("${var.chart}/Chart.yaml")
    error_message = "There is no chart in that folder."
  }
}

variable "values" {
  description = "The values' documents, in order: the environment's file first, then what the environment computes."
  type        = list(string)

  validation {
    condition     = length(var.values) > 0
    error_message = "The chart has no value for what an environment must say: give it the environment's."
  }
}

variable "environment" {
  description = "The environment the services run as (LEDGER_ENVIRONMENT, ADR 160)."
  type        = string

  validation {
    condition     = length(var.environment) > 0
    error_message = "Say which environment the services run as."
  }
}

variable "timeout" {
  description = "How long the install may take, in seconds, the migration jobs included."
  type        = number
  default     = 900

  validation {
    condition     = var.timeout > 0
    error_message = "The install takes some time."
  }
}

variable "secrets_revision" {
  description = "A number that goes up when a Secret the chart reads changes, for an environment whose secrets change on their own: the release is upgraded then, and its migration jobs give the database the new passwords. Null where they do not."
  type        = number
  default     = null

  validation {
    condition     = var.secrets_revision == null || try(var.secrets_revision >= 1, false)
    error_message = "A revision is a whole number from 1 up."
  }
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
  description = join(", ", compact([
    "chart ${substr(local.chart_checksum, 0, 12)}",
    var.secrets_revision == null ? "" : "secrets ${var.secrets_revision}",
  ]))
  values = var.values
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
