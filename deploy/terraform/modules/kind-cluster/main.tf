# A cluster on this machine's Docker (ADR 195, 197): kind's own program at its pinned version, through the repository's
# script (deploy/cluster/cluster.sh), which creates the cluster on a Docker network of its own and deletes both. No
# provider of a third party: the program that creates it is the one make cluster-tools checked, and the one every other
# command of the repository runs.

variable "repository" {
  description = "The repository's root, where deploy/cluster/cluster.sh is."
  type        = string
}

variable "kubeconfig" {
  description = "The kubeconfig kind writes the cluster's context into (the project's own, never ~/.kube/config)."
  type        = string
}

resource "terraform_data" "cluster" {
  input = {
    repository = var.repository
    kubeconfig = var.kubeconfig
    name       = "payments-ledger"
    context    = "kind-payments-ledger"
  }

  provisioner "local-exec" {
    command     = "sh deploy/cluster/cluster.sh create"
    working_dir = self.input.repository
  }

  # Deleting the cluster deletes everything inside it: its data dies with it.
  provisioner "local-exec" {
    when        = destroy
    command     = "sh deploy/cluster/cluster.sh delete"
    working_dir = self.input.repository
  }
}

output "id" {
  description = "Changes when the cluster is created again."
  value       = terraform_data.cluster.id
}

output "name" {
  value = terraform_data.cluster.output.name
}

output "kubeconfig" {
  value = terraform_data.cluster.output.kubeconfig
}

output "context" {
  value = terraform_data.cluster.output.context
}
