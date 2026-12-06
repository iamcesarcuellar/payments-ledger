# The managed PostgreSQL (ADR 243), in the data subnets: no public address, reached only from the cluster's nodes and only
# over TLS, encrypted with the key it is given, its copies too. Its administrator is not a superuser, as no managed
# database's is (ADR 239): it creates the product's roles and migrates as their owner (ADR 176). Its version changes when
# the code says so, never by itself, and its disk does not grow, or cost more, by itself.

terraform {
  required_providers {
    aws = {
      source = "hashicorp/aws"
    }
  }
}

variable "name" {
  description = "The environment's name in the account, and the database's."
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
  description = "The data subnets, in two zones at least."
  type        = list(string)

  validation {
    condition     = length(var.subnets) >= 2
    error_message = "The database needs subnets in two zones at least."
  }
}

variable "clients_security_group_id" {
  description = "The group of the machines that reach the database: the cluster's nodes."
  type        = string

  validation {
    condition     = startswith(var.clients_security_group_id, "sg-")
    error_message = "Name the group of the database's clients by its id."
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
    condition     = can(regex("^18\\.[0-9]+$", var.database.version))
    error_message = "The product runs on PostgreSQL 18, in one of its minor versions (18.7)."
  }

  validation {
    condition     = can(regex("^db\\.[a-z0-9]+\\.[a-z0-9]+$", var.database.class))
    error_message = "The class of a database's machine is written as db.t4g.small."
  }

  validation {
    condition     = var.database.storage_gib >= 20 && var.database.storage_gib <= 4096
    error_message = "The database's disk has from 20 to 4,096 GiB."
  }

  validation {
    condition     = var.database.backup_days >= 1 && var.database.backup_days <= 35
    error_message = "The database's copies go back from 1 to 35 days: a ledger is never without them."
  }
}

variable "admin_password" {
  description = "The administrator's password: never kept in a plan or in the state."
  type        = string
  ephemeral   = true
  sensitive   = true

  validation {
    condition     = length(var.admin_password) >= 32
    error_message = "The administrator's password has 32 characters at least."
  }
}

variable "admin_password_revision" {
  description = "How many times the administrator's password has changed: the database takes it again when it goes up."
  type        = number

  validation {
    condition     = var.admin_password_revision >= 1
    error_message = "A revision is a whole number from 1 up."
  }
}

variable "key_arn" {
  description = "The key that encrypts the database and its copies."
  type        = string

  validation {
    condition     = startswith(var.key_arn, "arn:aws:kms:")
    error_message = "The database is encrypted with a key of AWS KMS."
  }
}

variable "protected" {
  description = "Whether the database refuses to be deleted, and leaves its copies and a last one when it is."
  type        = bool
  nullable    = false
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
  port       = 5432
  database   = "ledger"
  admin_user = "ledger_admin"
}

resource "aws_security_group" "database" {
  name        = "${var.name}-database"
  description = "The database, reached from the nodes of the cluster"
  vpc_id      = var.vpc_id
  tags        = merge(var.tags, { Name = "${var.name}-database" })
}

resource "aws_vpc_security_group_ingress_rule" "database" {
  security_group_id            = aws_security_group.database.id
  description                  = "PostgreSQL from the nodes of the cluster"
  referenced_security_group_id = var.clients_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = local.port
  to_port                      = local.port
  tags                         = var.tags
}

resource "aws_db_subnet_group" "database" {
  name        = "${var.name}-database"
  description = "The data subnets"
  subnet_ids  = var.subnets
  tags        = var.tags
}

resource "aws_db_parameter_group" "database" {
  name        = "${var.name}-postgres18"
  description = "PostgreSQL 18 as the product runs it"
  family      = "postgres18"
  tags        = var.tags

  # No connection without TLS.
  parameter {
    name  = "rds.force_ssl"
    value = "1"
  }

  # Who connects and who leaves.
  parameter {
    name  = "log_connections"
    value = "1"
  }

  parameter {
    name  = "log_disconnections"
    value = "1"
  }

  # As on the local stacks: an error without its detail, and without the statement that caused it, so that neither a
  # refused row's values nor a statement's literals reach the log (ADR 179).
  parameter {
    name  = "log_error_verbosity"
    value = "terse"
  }

  parameter {
    name  = "log_min_error_statement"
    value = "panic"
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_db_instance" "database" {
  identifier     = var.name
  engine         = "postgres"
  engine_version = var.database.version
  # When its version leaves the standard support, the database is upgraded; it never enters the extended one, which is
  # billed by the hour.
  engine_lifecycle_support    = "open-source-rds-extended-support-disabled"
  auto_minor_version_upgrade  = false
  allow_major_version_upgrade = false
  instance_class              = var.database.class
  multi_az                    = var.database.multi_zone

  storage_type      = "gp3"
  allocated_storage = var.database.storage_gib
  storage_encrypted = true
  kms_key_id        = var.key_arn

  db_name             = local.database
  username            = local.admin_user
  password_wo         = var.admin_password
  password_wo_version = var.admin_password_revision

  port                   = local.port
  publicly_accessible    = false
  db_subnet_group_name   = aws_db_subnet_group.database.name
  vpc_security_group_ids = [aws_security_group.database.id]
  ca_cert_identifier     = "rds-ca-rsa2048-g1"
  parameter_group_name   = aws_db_parameter_group.database.name

  # The copies every night, and every five minutes what changed since; at night in Colombia, which is the early morning
  # in UTC, and the maintenance after them, on Sundays.
  backup_retention_period  = var.database.backup_days
  backup_window            = "06:00-07:00"
  maintenance_window       = "sun:07:30-sun:08:30"
  copy_tags_to_snapshot    = true
  delete_automated_backups = !var.protected

  deletion_protection       = var.protected
  skip_final_snapshot       = !var.protected
  final_snapshot_identifier = var.protected ? "${var.name}-last" : null

  enabled_cloudwatch_logs_exports = ["postgresql", "upgrade"]

  # What the database spends its time on, a week back: the mode that costs nothing.
  database_insights_mode                = "standard"
  performance_insights_enabled          = true
  performance_insights_kms_key_id       = var.key_arn
  performance_insights_retention_period = 7

  tags = var.tags
}

output "address" {
  description = "The database's address inside the VPC."
  value       = aws_db_instance.database.address
}

output "port" {
  description = "The database's port."
  value       = local.port
}

output "database" {
  description = "The database's name."
  value       = local.database
}

output "admin_user" {
  description = "The administrator the migration jobs log in as."
  value       = local.admin_user
}
