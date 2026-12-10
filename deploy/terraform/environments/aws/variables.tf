# What an environment in the cloud is told. Nothing has a default: what costs money is written, every time, in the file of
# its size (examples/small.tfvars, examples/production.tfvars), and the two sizes differ in these values alone (ADR 251).
# The first two come from the repository's own commands (deploy/cluster/env.sh, as TF_VAR_ variables).

variable "repository" {
  description = "The repository's root: the chart, compose.yaml's pinned versions and the observability's settings."
  type        = string

  validation {
    condition     = fileexists("${var.repository}/deploy/chart/Chart.yaml")
    error_message = "The product's chart is not under that folder: name the repository's root."
  }
}

variable "rollouts_chart" {
  description = "Argo Rollouts' chart: the archive make cluster-tools downloads and checks."
  type        = string

  validation {
    condition     = fileexists(var.rollouts_chart)
    error_message = "Argo Rollouts' chart is not there: run make cluster-tools."
  }
}

variable "account_id" {
  description = "The account of AWS the environment is in: Terraform refuses to work in any other."
  type        = string

  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "An account is twelve digits."
  }
}

variable "environment" {
  description = "The environment's name: in the name and the tags of every resource, and what the services run as."
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{1,13}[a-z0-9]$", var.environment)) && !contains(["local", "test"], var.environment)
    error_message = "The environment's name has from 3 to 15 lowercase letters, digits and hyphens, starts with a letter, and is neither local nor test, which allow the repository's example secrets."
  }
}

variable "region" {
  description = "The region of AWS the environment is in (ADR 241)."
  type        = string

  validation {
    condition     = can(regex("^[a-z]{2}-[a-z]+-[0-9]$", var.region))
    error_message = "A region is written as us-east-2."
  }
}

variable "zones" {
  description = "The zones of the region the environment is spread across: two, or three."
  type        = list(string)

  validation {
    condition     = alltrue([for zone in var.zones : can(regex("^${var.region}[a-z]$", zone))])
    error_message = "Every zone is one of the region's, as us-east-2a is of us-east-2."
  }
}

variable "network" {
  description = "The network: the VPC's addresses, and how many NAT gateways the nodes reach the internet through: one, or one for each zone."
  type = object({
    cidr         = string
    nat_gateways = number
  })

  validation {
    condition     = can(regex("^10\\.[0-9]{1,3}\\.0\\.0/16$", var.network.cidr))
    error_message = "The VPC's addresses are a block of 10.0.0.0/8 that ends in .0.0/16."
  }
}

variable "host" {
  description = "The name people reach the panel and the API by."
  type        = string

  validation {
    condition     = can(regex("^([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}$", var.host))
    error_message = "The name is a host of a domain, in lowercase: ledger.example.com."
  }
}

variable "dns_zone_id" {
  description = "The zone of Route 53 of that name's domain, which exists before: the domain is the account's."
  type        = string

  validation {
    condition     = can(regex("^Z[A-Z0-9]{5,31}$", var.dns_zone_id))
    error_message = "Name the zone of Route 53 by its id, which starts with Z."
  }
}

variable "clients" {
  description = "The addresses the panel and the API are reached from, as blocks; 0.0.0.0/0 for everyone."
  type        = list(string)

  validation {
    condition     = length(var.clients) > 0 && alltrue([for cidr in var.clients : can(cidrhost(cidr, 0))])
    error_message = "Name the addresses the panel and the API are reached from, as blocks."
  }
}

variable "operators" {
  description = "Who operates the cluster: the roles of the account that administer it, whoever runs Terraform among them, and the addresses they reach its control plane from."
  type = object({
    roles = list(string)
    cidrs = list(string)
  })

  validation {
    condition     = alltrue([for role in var.operators.roles : startswith(role, "arn:aws:iam::${var.account_id}:role/")])
    error_message = "The roles that operate the cluster are the account's own."
  }
}

variable "cluster" {
  description = "The cluster: its version of Kubernetes, and its nodes (the type of machine, how many, the disk of each in GiB, and, for a machine whose processor is shared, whether it may use more than its share, which is billed: unlimited, or standard; null for the others)."
  type = object({
    version = string
    nodes = object({
      type        = string
      count       = number
      disk_gib    = number
      cpu_credits = string
    })
  })

  validation {
    condition     = var.cluster.nodes.count >= length(var.zones)
    error_message = "There is a node in every zone at least."
  }
}

variable "database" {
  description = "The database: PostgreSQL's version, the class of its machine, its disk in GiB, whether a second machine in another zone stands by, and how many days its copies go back."
  type = object({
    version     = string
    class       = string
    storage_gib = number
    multi_zone  = bool
    backup_days = number
  })

  validation {
    condition     = !var.protected || (var.database.multi_zone && var.database.backup_days >= 30)
    error_message = "A protected environment has a database in two zones and a month of copies."
  }
}

variable "database_authority" {
  description = "The file with the authorities that sign the databases' certificates in the region, which AWS publishes (docs/operations/cloud-deployment.md)."
  type        = string

  validation {
    condition     = fileexists(var.database_authority)
    error_message = "The file of the authorities of the databases' certificates is not there: download it first (docs/operations/cloud-deployment.md)."
  }
}

variable "kafka" {
  description = "Kafka: its version, the type of its brokers, how many, the disk of each in GiB, and how many replicas each topic has and how many must have each write."
  type = object({
    version          = string
    broker_type      = string
    brokers          = number
    storage_gib      = number
    replicas         = number
    in_sync_replicas = number
  })

  validation {
    condition     = !var.protected || (var.kafka.replicas >= 3 && var.kafka.in_sync_replicas >= 2)
    error_message = "A protected environment keeps three replicas of every event, and two have each write."
  }
}

variable "services" {
  description = "How many instances each service has: the API, the worker and the panel's web server. The simulator has one. The worker may have none, while the database is restored."
  type = object({
    api    = number
    worker = number
    web    = number
  })

  validation {
    condition     = alltrue([for count in values(var.services) : count >= 0 && floor(count) == count]) && var.services.api >= 1 && var.services.web >= 1
    error_message = "The API and the panel's web server have one instance at least, and the worker none or more."
  }
}

variable "log_days" {
  description = "How many days every log is kept."
  type        = number

  validation {
    condition     = contains([7, 14, 30, 60, 90, 120, 150, 180, 365, 400, 545, 731], var.log_days)
    error_message = "CloudWatch keeps logs 7, 14, 30, 60, 90, 120, 150, 180, 365, 400, 545 or 731 days."
  }
}

variable "protected" {
  description = "Whether the environment refuses to be deleted: the cluster, the database, the load balancer, the images and the logs."
  type        = bool
  nullable    = false
}

variable "secrets" {
  description = "The secrets: how many times each value has changed (1 for the ones left out), the sealing key in use of the ledger's and of the simulated rail's, and how many days a deleted secret can still be recovered."
  type = object({
    revisions     = map(number)
    ledger_key    = string
    rail_key      = string
    recovery_days = number
  })

  validation {
    condition     = !var.protected || var.secrets.recovery_days >= 7
    error_message = "In a protected environment a deleted secret can be recovered, for a week at least."
  }
}

variable "release" {
  description = "The version of the product, once its images are in the registry: their tag, and each one's digest. Null before: then only what lives in AWS is there, and nothing runs inside the cluster."
  type = object({
    version = string
    digests = map(string)
  })

  validation {
    condition     = var.release == null || can(regex("^[0-9]+\\.[0-9]+\\.[0-9]+$", var.release.version))
    error_message = "A version of the product is written as 1.0.0."
  }
}
