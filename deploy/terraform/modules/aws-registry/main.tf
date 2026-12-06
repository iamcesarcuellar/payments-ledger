# The environment's images (ADR 246): one private repository of Amazon ECR for each, the product's and the ones of its
# tools, so that the cluster pulls every image from the account and from nowhere else. A tag is written once and never
# again, every image is scanned when it arrives, and what is left without a tag goes after a week.

terraform {
  required_providers {
    aws = {
      source = "hashicorp/aws"
    }
  }
}

variable "name" {
  description = "The environment's name in the account, the folder of its repositories."
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{2,30}$", var.name))
    error_message = "The environment's name has from 3 to 31 lowercase letters, digits and hyphens, and starts with a letter."
  }
}

variable "images" {
  description = "The images, each a repository."
  type        = set(string)

  validation {
    condition     = length(var.images) > 0 && alltrue([for image in var.images : can(regex("^[a-z][a-z0-9-]*$", image))])
    error_message = "Each image is named with lowercase letters, digits and hyphens."
  }
}

variable "key_arn" {
  description = "The key that encrypts the images."
  type        = string

  validation {
    condition     = startswith(var.key_arn, "arn:aws:kms:")
    error_message = "The images are encrypted with a key of AWS KMS."
  }
}

variable "protected" {
  description = "Whether a repository refuses to be deleted while it holds images."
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

resource "aws_ecr_repository" "images" {
  for_each = var.images

  name                 = "${var.name}/${each.key}"
  image_tag_mutability = "IMMUTABLE"
  force_delete         = !var.protected
  tags                 = var.tags

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "KMS"
    kms_key         = var.key_arn
  }
}

resource "aws_ecr_lifecycle_policy" "images" {
  for_each = aws_ecr_repository.images

  repository = each.value.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Images left without a tag, after a week"
      selection = {
        tagStatus   = "untagged"
        countType   = "sinceImagePushed"
        countUnit   = "days"
        countNumber = 7
      }
      action = { type = "expire" }
    }]
  })
}

output "repositories" {
  description = "Each image's repository, by the image's name, without the registry's address."
  value       = { for image, repository in aws_ecr_repository.images : image => repository.name }
}
