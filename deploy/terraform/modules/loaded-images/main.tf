# The images the local cluster runs, loaded into its nodes from this machine's Docker (ADR 200): the product's four, the
# ones make up and make test-stack build, under a tag made of their identifiers, and the environment's PostgreSQL,
# Kafka (Strimzi's operator and its Kafka, with three nodes, ADR 263) and web server, with the observability container's
# and Alertmanager's when the environment brings them up (ADR 217), and Argo Rollouts' and curl's in the blue-green form
# (ADR 226, 228), under the references compose.yaml pins. Nothing is pulled from a registry: every workload of the
# environment asks for its image with the pull policy Never, and an image a node lacks is named before anything runs.

variable "repository" {
  description = "The repository's root, where deploy/cluster/cluster.sh is."
  type        = string
}

variable "cluster_id" {
  description = "The cluster's identifier: a cluster created again gets the images again."
  type        = string
}

variable "tag" {
  description = "The tag of the product's images, as deploy/cluster/cluster.sh tag draws it."
  type        = string

  validation {
    condition     = can(regex("^local-[0-9a-f]{12}$", var.tag))
    error_message = "The images' tag is drawn by sh deploy/cluster/cluster.sh tag (local- and twelve hexadecimal digits)."
  }
}

variable "observability" {
  description = "Whether the observability container's and its Alertmanager's images are loaded as well."
  type        = bool
  default     = false
}

variable "blue_green" {
  description = "Whether the images of the blue-green form are loaded as well: Argo Rollouts' controller and the version checks' curl (ADR 226, 228), with the observability's."
  type        = bool
  default     = false
}

locals {
  with = var.blue_green ? " blue-green" : var.observability ? " observability" : ""
}

resource "terraform_data" "images" {
  triggers_replace = [var.cluster_id, var.tag, var.observability, var.blue_green]
  input            = var.tag

  provisioner "local-exec" {
    command     = "sh deploy/cluster/cluster.sh load ${var.tag}${local.with}"
    working_dir = var.repository
  }
}

output "tag" {
  description = "The product's images' tag, once they are in the node."
  value       = terraform_data.images.output
}
