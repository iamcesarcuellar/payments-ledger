# The environment's secrets (ADR 245), each in a secret of its own of AWS Secrets Manager. AWS draws the passwords and
# the token, and Terraform writes each once and reads it back when it needs it, without keeping it: the values are
# ephemeral and the arguments that take them are write-only, so that no secret is in the code, in a plan or in the state.
# A value is drawn again when its revision goes up.
#
# The sealing keys are the exception: a new one in place of the old would leave unreadable every secret the product has
# sealed (ADR 173). Each set is drawn once; a new key is written by hand beside the old one, and its revision only has
# it read again (docs/operations/cloud-deployment.md).

terraform {
  required_providers {
    aws = {
      source = "hashicorp/aws"
    }
    tls = {
      source = "hashicorp/tls"
    }
  }
}

variable "name" {
  description = "The environment's name in the account, the folder of its secrets."
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{2,30}$", var.name))
    error_message = "The environment's name has from 3 to 31 lowercase letters, digits and hyphens, and starts with a letter."
  }
}

variable "key_arn" {
  description = "The key that encrypts the secrets. Kafka takes its users only from secrets with a key of the account's own."
  type        = string

  validation {
    condition     = startswith(var.key_arn, "arn:aws:kms:")
    error_message = "The secrets are encrypted with a key of AWS KMS."
  }
}

variable "revisions" {
  description = "How many times each value has changed, by the key the chart reads it by; 1 for the ones left out."
  type        = map(number)

  validation {
    condition     = alltrue([for value, revision in var.revisions : contains(local.values, value) && revision >= 1 && floor(revision) == revision])
    error_message = "A revision is a whole number from 1 up, of one of the environment's secrets."
  }
}

variable "recovery_days" {
  description = "How many days a deleted secret can still be recovered: none (0), or from 7 to 30."
  type        = number

  validation {
    condition     = var.recovery_days == 0 || (var.recovery_days >= 7 && var.recovery_days <= 30)
    error_message = "A deleted secret goes at once (0) or waits from 7 to 30 days."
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
  # By the key the chart reads each by (secrets.* in deploy/chart/values.yaml).
  passwords = toset([
    "database-admin-password",
    "api-database-password",
    "worker-database-password",
    "simulator-database-password",
    "worker-operations-token",
  ])
  sealing = toset(["ledger-sealing-keys", "rail-sealing-keys"])
  # Kafka's users, one for each service that connects to it.
  kafka = {
    api-kafka-password    = "ledger-api"
    worker-kafka-password = "ledger-worker"
  }
  # The private key of the certificate the load balancer finds behind it (ADR 247).
  certificate = "entrance-private-key"

  values    = concat(tolist(local.passwords), tolist(local.sealing), keys(local.kafka), [local.certificate])
  revisions = { for value in local.values : value => lookup(var.revisions, value, 1) }

  # The name of the first sealing key of each set.
  first_key = "cloud-1"
}

# Letters and digits only: none of them means anything to a URL, a shell or a file of settings.
ephemeral "aws_secretsmanager_random_password" "drawn" {
  for_each = toset(concat(tolist(local.passwords), tolist(local.sealing), keys(local.kafka)))

  password_length            = 64
  exclude_punctuation        = true
  require_each_included_type = true
}

ephemeral "tls_private_key" "entrance" {
  algorithm   = "ECDSA"
  ecdsa_curve = "P256"
}

resource "aws_secretsmanager_secret" "values" {
  for_each = toset(concat(tolist(local.passwords), tolist(local.sealing), [local.certificate]))

  name                    = "${var.name}/${each.key}"
  kms_key_id              = var.key_arn
  recovery_window_in_days = var.recovery_days
  tags                    = var.tags
}

resource "aws_secretsmanager_secret_version" "passwords" {
  for_each = local.passwords

  secret_id                = aws_secretsmanager_secret.values[each.key].id
  secret_string_wo         = ephemeral.aws_secretsmanager_random_password.drawn[each.key].random_password
  secret_string_wo_version = local.revisions[each.key]
}

# The keys as the product reads them: a name, and 32 bytes in base 64, which are the SHA-256 of what AWS drew.
resource "aws_secretsmanager_secret_version" "sealing" {
  for_each = local.sealing

  secret_id                = aws_secretsmanager_secret.values[each.key].id
  secret_string_wo         = "${local.first_key}:${base64sha256(ephemeral.aws_secretsmanager_random_password.drawn[each.key].random_password)}"
  secret_string_wo_version = 1
}

resource "aws_secretsmanager_secret_version" "certificate" {
  secret_id                = aws_secretsmanager_secret.values[local.certificate].id
  secret_string_wo         = ephemeral.tls_private_key.entrance.private_key_pem
  secret_string_wo_version = local.revisions[local.certificate]
}

# Kafka's service reads its users from secrets whose names start as it asks, and only these, each by its own policy.
resource "aws_secretsmanager_secret" "kafka" {
  for_each = local.kafka

  name                    = "AmazonMSK_${var.name}/${each.key}"
  kms_key_id              = var.key_arn
  recovery_window_in_days = var.recovery_days
  tags                    = var.tags
}

resource "aws_secretsmanager_secret_version" "kafka" {
  for_each = local.kafka

  secret_id = aws_secretsmanager_secret.kafka[each.key].id
  secret_string_wo = jsonencode({
    username = each.value
    password = ephemeral.aws_secretsmanager_random_password.drawn[each.key].random_password
  })
  secret_string_wo_version = local.revisions[each.key]
}

resource "aws_secretsmanager_secret_policy" "kafka" {
  for_each = aws_secretsmanager_secret.kafka

  secret_arn = each.value.arn
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid       = "AWSKafkaResourcePolicy"
      Effect    = "Allow"
      Principal = { Service = "kafka.amazonaws.com" }
      Action    = "secretsmanager:GetSecretValue"
      Resource  = each.value.arn
    }]
  })
}

# What is in Secrets Manager, read when the plan or the apply needs it, after it was written.
ephemeral "aws_secretsmanager_secret_version" "values" {
  for_each = merge(
    aws_secretsmanager_secret_version.passwords,
    aws_secretsmanager_secret_version.sealing,
    { (local.certificate) = aws_secretsmanager_secret_version.certificate },
    aws_secretsmanager_secret_version.kafka,
  )

  secret_id = each.value.secret_id
}

output "values" {
  description = "Each secret's value, by the key the chart reads it by: never kept in a plan or in the state."
  ephemeral   = true
  sensitive   = true
  value = {
    for value, secret in ephemeral.aws_secretsmanager_secret_version.values :
    value => contains(keys(local.kafka), value) ? jsondecode(secret.secret_string).password : secret.secret_string
  }
}

output "product" {
  description = "The keys the chart reads the product's secrets by."
  value       = [for value in local.values : value if value != local.certificate]
}

output "certificate" {
  description = "The key of the private key of the entrance's certificate."
  value       = local.certificate
}

output "revisions" {
  description = "How many times each value has changed."
  value       = local.revisions
}

output "first_key" {
  description = "The name of the first sealing key of each set."
  value       = local.first_key
}

output "kafka_users" {
  description = "Kafka's users, by the key the chart reads each one's password by."
  value       = local.kafka
}

output "kafka_secrets" {
  description = "The secrets of Kafka's users, ready for its service to read them."
  value       = [for secret in aws_secretsmanager_secret.kafka : secret.arn]
  depends_on  = [aws_secretsmanager_secret_version.kafka, aws_secretsmanager_secret_policy.kafka]
}
