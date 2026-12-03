# The images the local cluster runs, loaded into its node from this machine's Docker (ADR 200): the product's four, the
# ones make up and make test-stack build, under a tag made of their identifiers, and the environment's PostgreSQL,
# Kafka and web server under the references compose.yaml pins. Nothing is pulled from a registry: every workload of the
# environment asks for its image with the pull policy Never, and an image the node lacks is named before anything runs.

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

resource "terraform_data" "images" {
  triggers_replace = [var.cluster_id, var.tag]
  input            = var.tag

  provisioner "local-exec" {
    command     = "sh deploy/cluster/cluster.sh load ${var.tag}"
    working_dir = var.repository
  }
}

output "tag" {
  description = "The product's images' tag, once they are in the node."
  value       = terraform_data.images.output
}
