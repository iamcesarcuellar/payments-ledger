# The local environment (ADR 197): Terraform at the version deploy/cluster/tools.env pins, which make cluster-tools
# downloads and checks; each provider at one exact version, its checksums in .terraform.lock.hcl, which terraform init
# only reads (-lockfile=readonly). The state stays on this machine, in a folder git ignores (ADR 198): terraform init
# gets its path (-backend-config=path=...).
terraform {
  required_version = ">= 1.10.0"

  required_providers {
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
    local = {
      source  = "hashicorp/local"
      version = "2.9.1"
    }
  }

  backend "local" {}
}
