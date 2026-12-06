# Where the environment's records are kept, each for as many days as it is told and encrypted with the key it is given: a
# bucket for the network's (every connection of the VPC) and the entrance's (every connection of the load balancer), and
# one CloudWatch log group for each of the others (the cluster's control plane, the database, Kafka), made here before
# the service that writes to it, which would make it with no key and no end. Only the service that delivers the logs
# writes to the bucket, and only for this account.

terraform {
  required_providers {
    aws = {
      source = "hashicorp/aws"
    }
  }
}

variable "name" {
  description = "The environment's name in the account."
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{2,30}$", var.name))
    error_message = "The environment's name has from 3 to 31 lowercase letters, digits and hyphens, and starts with a letter."
  }
}

variable "account_id" {
  description = "The account whose services write the logs."
  type        = string

  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "An account is twelve digits."
  }
}

variable "region" {
  description = "The region whose services write the logs."
  type        = string

  validation {
    condition     = can(regex("^[a-z]{2}-[a-z]+-[0-9]$", var.region))
    error_message = "A region is written as us-east-2."
  }
}

variable "groups" {
  description = "The CloudWatch log groups, by what writes to each."
  type        = map(string)

  validation {
    condition     = alltrue([for group in var.groups : can(regex("^/[A-Za-z0-9_./-]+$", group))])
    error_message = "A log group's name starts with a slash and has letters, digits, slashes, hyphens, dots and underscores."
  }
}

variable "key_arn" {
  description = "The key that encrypts the logs."
  type        = string

  validation {
    condition     = startswith(var.key_arn, "arn:aws:kms:")
    error_message = "The logs are encrypted with a key of AWS KMS."
  }
}

variable "days" {
  description = "How many days the logs are kept."
  type        = number

  validation {
    condition     = contains([7, 14, 30, 60, 90, 120, 150, 180, 365, 400, 545, 731], var.days)
    error_message = "CloudWatch keeps logs 7, 14, 30, 60, 90, 120, 150, 180, 365, 400, 545 or 731 days."
  }
}

variable "protected" {
  description = "Whether the bucket refuses to be deleted while it holds logs."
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
  # The bucket's folders: the service that delivers the logs writes under <folder>/AWSLogs/<account>/ in each.
  network  = "network"
  entrance = "entrance"
  source = {
    StringEquals = { "aws:SourceAccount" = var.account_id }
    ArnLike      = { "aws:SourceArn" = "arn:aws:logs:${var.region}:${var.account_id}:*" }
  }
}

resource "aws_cloudwatch_log_group" "groups" {
  for_each = var.groups

  name              = each.value
  retention_in_days = var.days
  kms_key_id        = var.key_arn
  tags              = var.tags
}

# Bucket names are the world's: the account's number makes it this account's.
resource "aws_s3_bucket" "logs" {
  bucket        = "${var.name}-logs-${var.account_id}"
  force_destroy = !var.protected
  tags          = var.tags
}

resource "aws_s3_bucket_public_access_block" "logs" {
  bucket                  = aws_s3_bucket.logs.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "logs" {
  bucket = aws_s3_bucket.logs.id

  rule {
    bucket_key_enabled = true
    apply_server_side_encryption_by_default {
      sse_algorithm     = "aws:kms"
      kms_master_key_id = var.key_arn
    }
  }
}

# A log deleted or written over is kept a week more.
resource "aws_s3_bucket_versioning" "logs" {
  bucket = aws_s3_bucket.logs.id

  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_lifecycle_configuration" "logs" {
  bucket = aws_s3_bucket.logs.id

  rule {
    id     = "expire"
    status = "Enabled"
    filter {}
    expiration {
      days = var.days
    }
    noncurrent_version_expiration {
      noncurrent_days = 7
    }
    abort_incomplete_multipart_upload {
      days_after_initiation = 7
    }
  }

  depends_on = [aws_s3_bucket_versioning.logs]
}

resource "aws_s3_bucket_policy" "logs" {
  bucket = aws_s3_bucket.logs.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "DeliveredLogs"
        Effect    = "Allow"
        Principal = { Service = "delivery.logs.amazonaws.com" }
        Action    = "s3:PutObject"
        Resource = [
          for folder in [local.network, local.entrance] : "${aws_s3_bucket.logs.arn}/${folder}/AWSLogs/${var.account_id}/*"
        ]
        Condition = merge(local.source, {
          StringEquals = merge(local.source.StringEquals, { "s3:x-amz-acl" = "bucket-owner-full-control" })
        })
      },
      {
        Sid       = "DeliveryReadsTheBucket"
        Effect    = "Allow"
        Principal = { Service = "delivery.logs.amazonaws.com" }
        Action    = "s3:GetBucketAcl"
        Resource  = aws_s3_bucket.logs.arn
        Condition = local.source
      },
      {
        Sid       = "OnlyOverTls"
        Effect    = "Deny"
        Principal = "*"
        Action    = "s3:*"
        Resource  = [aws_s3_bucket.logs.arn, "${aws_s3_bucket.logs.arn}/*"]
        Condition = { Bool = { "aws:SecureTransport" = "false" } }
      },
    ]
  })

  depends_on = [aws_s3_bucket_public_access_block.logs]
}

output "groups" {
  description = "Each log group's name, by what writes to it."
  value       = { for writer, group in aws_cloudwatch_log_group.groups : writer => group.name }
}

output "bucket" {
  description = "The bucket's name."
  value       = aws_s3_bucket.logs.id
  # Who delivers logs to it finds it ready: encrypted, closed to the public and open to that service.
  depends_on = [aws_s3_bucket_policy.logs, aws_s3_bucket_server_side_encryption_configuration.logs]
}

output "network" {
  description = "Where the network's records go, in the bucket."
  value       = "${aws_s3_bucket.logs.arn}/${local.network}"
  depends_on  = [aws_s3_bucket_policy.logs, aws_s3_bucket_server_side_encryption_configuration.logs]
}

output "entrance" {
  description = "The folder of the bucket for the entrance's records."
  value       = local.entrance
}
