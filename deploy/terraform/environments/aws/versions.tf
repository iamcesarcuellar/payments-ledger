# The cloud environment (docs/operations/cloud.md): described, validated, tested and costed, never applied. Terraform at
# the version deploy/cluster/tools.env pins (1.11 at least, for the write-only arguments that keep the secrets out of the
# state, ADR 245), each provider at one exact version, its checksums in .terraform.lock.hcl. The state would be in a
# bucket of the account, locked there while somebody applies (ADR 249): terraform init would get where from a file like
# examples/backend.hcl. Every check runs without it (terraform init -backend=false).
terraform {
  required_version = ">= 1.11.0"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "6.75.0"
    }
    kubernetes = {
      source  = "hashicorp/kubernetes"
      version = "3.6.0"
    }
    helm = {
      source  = "hashicorp/helm"
      version = "3.3.0"
    }
    tls = {
      source  = "hashicorp/tls"
      version = "4.4.2"
    }
  }

  backend "s3" {}
}
