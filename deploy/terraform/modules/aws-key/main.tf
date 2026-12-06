# One encryption key of the environment in AWS KMS (ADR 245), which AWS rotates every year. Its policy names every action
# one by one: the account's administrators keep it and use it as their own permissions say, and a service of AWS uses it
# in its own name only when it is listed here, under a condition that ties it to this environment. In a key's policy,
# the resource "*" is the key itself.

terraform {
  required_providers {
    aws = {
      source = "hashicorp/aws"
    }
  }
}

variable "name" {
  description = "The key's name in the account (its alias)."
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{2,60}$", var.name))
    error_message = "A key's name has from 3 to 61 lowercase letters, digits and hyphens, and starts with a letter."
  }
}

variable "description" {
  description = "What the key encrypts."
  type        = string

  validation {
    condition     = length(trimspace(var.description)) > 0
    error_message = "Say what the key encrypts."
  }
}

variable "account_id" {
  description = "The account the key belongs to."
  type        = string

  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "An account is twelve digits."
  }
}

variable "services" {
  description = "The services of AWS that use the key in their own name, by the name of their statement: each one's principal, and the condition that ties it to this environment."
  type = map(object({
    principal = string
    condition = map(map(list(string)))
  }))

  validation {
    condition     = alltrue([for service in var.services : endswith(service.principal, ".amazonaws.com") && length(service.condition) > 0])
    error_message = "A service uses the key only under a condition: without one, it could be asked to from another account."
  }
}

variable "deletion_days" {
  description = "How many days a deleted key can still be recovered, from 7 to 30."
  type        = number

  validation {
    condition     = var.deletion_days >= 7 && var.deletion_days <= 30
    error_message = "A deleted key waits from 7 to 30 days."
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
  use = [
    "kms:Decrypt",
    "kms:DescribeKey",
    "kms:Encrypt",
    "kms:GenerateDataKey",
    "kms:GenerateDataKeyWithoutPlaintext",
    "kms:ReEncryptFrom",
    "kms:ReEncryptTo",
  ]
  administration = [
    "kms:CancelKeyDeletion",
    "kms:CreateAlias",
    "kms:CreateGrant",
    "kms:DeleteAlias",
    "kms:DisableKey",
    "kms:DisableKeyRotation",
    "kms:EnableKey",
    "kms:EnableKeyRotation",
    "kms:GetKeyPolicy",
    "kms:GetKeyRotationStatus",
    "kms:ListGrants",
    "kms:ListKeyPolicies",
    "kms:ListKeyRotations",
    "kms:ListResourceTags",
    "kms:PutKeyPolicy",
    "kms:RetireGrant",
    "kms:RevokeGrant",
    "kms:RotateKeyOnDemand",
    "kms:ScheduleKeyDeletion",
    "kms:TagResource",
    "kms:UntagResource",
    "kms:UpdateAlias",
    "kms:UpdateKeyDescription",
  ]
}

resource "aws_kms_key" "key" {
  description             = var.description
  enable_key_rotation     = true
  rotation_period_in_days = 365
  deletion_window_in_days = var.deletion_days

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = concat(
      [{
        Sid       = "Account"
        Effect    = "Allow"
        Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }
        Action    = concat(local.administration, local.use)
        Resource  = "*"
      }],
      [for name, service in var.services : {
        Sid       = name
        Effect    = "Allow"
        Principal = { Service = service.principal }
        Action    = local.use
        Resource  = "*"
        Condition = service.condition
      }],
    )
  })

  tags = merge(var.tags, { Name = var.name })
}

resource "aws_kms_alias" "key" {
  name          = "alias/${var.name}"
  target_key_id = aws_kms_key.key.key_id
}

output "arn" {
  description = "The key."
  value       = aws_kms_key.key.arn
}
