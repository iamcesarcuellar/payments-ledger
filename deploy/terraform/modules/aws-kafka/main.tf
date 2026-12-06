# The managed Kafka (ADR 244), in the data subnets: no public address, reached only from the cluster's nodes, over TLS and
# with a user and a password (ADR 238); encrypted with the key it is given. The topics are the services' to declare: no
# topic is made by asking for one, and a replica that fell behind never becomes the leader, which would lose events.

terraform {
  required_providers {
    aws = {
      source = "hashicorp/aws"
    }
  }
}

variable "name" {
  description = "The environment's name in the account, and Kafka's."
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{2,30}$", var.name))
    error_message = "The environment's name has from 3 to 31 lowercase letters, digits and hyphens, and starts with a letter."
  }
}

variable "vpc_id" {
  description = "The VPC of the subnets."
  type        = string

  validation {
    condition     = startswith(var.vpc_id, "vpc-")
    error_message = "Name the VPC by its id."
  }
}

variable "subnets" {
  description = "The data subnets, one in each of two or three zones."
  type        = list(string)

  validation {
    condition     = contains([2, 3], length(var.subnets))
    error_message = "Kafka's brokers are in two or three zones."
  }
}

variable "clients_security_group_id" {
  description = "The group of the machines that reach Kafka: the cluster's nodes."
  type        = string

  validation {
    condition     = startswith(var.clients_security_group_id, "sg-")
    error_message = "Name the group of Kafka's clients by its id."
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
    condition     = can(regex("^[0-9]+\\.[0-9]+\\.x(\\.kraft)?$", var.kafka.version))
    error_message = "A version of Kafka is written as the service names it: 4.2.x.kraft."
  }

  validation {
    condition     = can(regex("^kafka\\.[a-z0-9]+\\.[a-z0-9]+$", var.kafka.broker_type))
    error_message = "The type of a broker is written as kafka.t3.small."
  }

  validation {
    condition     = var.kafka.brokers >= 2 && var.kafka.brokers % length(var.subnets) == 0
    error_message = "Every zone has the same number of brokers, one at least."
  }

  validation {
    condition     = var.kafka.storage_gib >= 1 && var.kafka.storage_gib <= 16384
    error_message = "A broker's disk has from 1 to 16,384 GiB."
  }

  validation {
    condition     = var.kafka.replicas >= 2 && var.kafka.replicas <= var.kafka.brokers && var.kafka.in_sync_replicas >= 1 && var.kafka.in_sync_replicas < var.kafka.replicas
    error_message = "Every event has two replicas at least, on different brokers, and one broker can be away without stopping the writes."
  }
}

variable "users" {
  description = "The secrets that hold Kafka's users, by their ARNs."
  type        = list(string)

  validation {
    condition     = length(var.users) > 0 && alltrue([for user in var.users : startswith(user, "arn:aws:secretsmanager:")])
    error_message = "Kafka's users come from secrets of AWS Secrets Manager: with none, nobody could connect."
  }
}

variable "key_arn" {
  description = "The key that encrypts the brokers' disks."
  type        = string

  validation {
    condition     = startswith(var.key_arn, "arn:aws:kms:")
    error_message = "Kafka's disks are encrypted with a key of AWS KMS."
  }
}

variable "log_group" {
  description = "The log group of the brokers."
  type        = string

  validation {
    condition     = length(var.log_group) > 0
    error_message = "Name the brokers' log group."
  }
}

variable "tags" {
  description = "The tags of every resource: the product's and the environment's at least."
  type        = map(string)

  validation {
    condition     = alltrue([for key in ["Product", "Environment"] : try(length(var.tags[key]), 0) > 0])
    error_message = "Every resource says its Product and its Environment."
  }
}

locals {
  # The port of the clients that come over TLS with a user and a password.
  port = 9096
}

resource "aws_security_group" "kafka" {
  name        = "${var.name}-kafka"
  description = "Kafka, reached from the nodes of the cluster"
  vpc_id      = var.vpc_id
  tags        = merge(var.tags, { Name = "${var.name}-kafka" })
}

resource "aws_vpc_security_group_ingress_rule" "kafka" {
  security_group_id            = aws_security_group.kafka.id
  description                  = "Kafka over TLS with a user, from the nodes of the cluster"
  referenced_security_group_id = var.clients_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = local.port
  to_port                      = local.port
  tags                         = var.tags
}

# Whoever has a user may do everything until somebody writes who may do what (docs/operations/cloud-deployment.md): with
# the last setting false before that, nobody could write it.
resource "aws_msk_configuration" "kafka" {
  name           = var.name
  description    = "Kafka as the product uses it"
  kafka_versions = [var.kafka.version]

  server_properties = <<-PROPERTIES
    auto.create.topics.enable=false
    unclean.leader.election.enable=false
    default.replication.factor=${var.kafka.replicas}
    min.insync.replicas=${var.kafka.in_sync_replicas}
    allow.everyone.if.no.acl.found=true
  PROPERTIES

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_msk_cluster" "kafka" {
  cluster_name           = var.name
  kafka_version          = var.kafka.version
  number_of_broker_nodes = var.kafka.brokers
  enhanced_monitoring    = "DEFAULT"
  tags                   = var.tags

  broker_node_group_info {
    instance_type   = var.kafka.broker_type
    client_subnets  = var.subnets
    security_groups = [aws_security_group.kafka.id]

    storage_info {
      ebs_storage_info {
        volume_size = var.kafka.storage_gib
      }
    }

    connectivity_info {
      public_access {
        type = "DISABLED"
      }
    }
  }

  configuration_info {
    arn      = aws_msk_configuration.kafka.arn
    revision = aws_msk_configuration.kafka.latest_revision
  }

  client_authentication {
    unauthenticated = false
    sasl {
      scram = true
      iam   = false
    }
  }

  encryption_info {
    encryption_at_rest_kms_key_arn = var.key_arn
    encryption_in_transit {
      client_broker = "TLS"
      in_cluster    = true
    }
  }

  logging_info {
    broker_logs {
      cloudwatch_logs {
        enabled   = true
        log_group = var.log_group
      }
    }
  }
}

resource "aws_msk_scram_secret_association" "users" {
  cluster_arn     = aws_msk_cluster.kafka.arn
  secret_arn_list = var.users
}

output "brokers" {
  description = "Where the brokers are, for the clients that come over TLS with a user and a password."
  value       = aws_msk_cluster.kafka.bootstrap_brokers_sasl_scram
  # A client that connects finds its user.
  depends_on = [aws_msk_scram_secret_association.users]
}

output "port" {
  description = "The brokers' port."
  value       = local.port
}
