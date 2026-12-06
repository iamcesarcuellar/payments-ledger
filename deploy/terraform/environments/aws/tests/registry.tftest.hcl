# The images (modules/aws-registry), with each size's values: a tag is written once, what arrives is scanned, and all of it
# is encrypted.

mock_provider "aws" {
  source          = "./tests/mocks/aws"
  override_during = plan
}

variables {
  name    = "mock"
  images  = ["api", "web"]
  key_arn = "arn:aws:kms:us-east-2:000000000000:key/00000000-0000-0000-0000-000000000000"
  tags    = { Product = "payments-ledger", Environment = "mock" }
}

run "a_tag_is_written_once" {
  command = plan
  module {
    source = "../../modules/aws-registry"
  }

  assert {
    condition     = length(aws_ecr_repository.images) == 2 && alltrue([for image in aws_ecr_repository.images : image.image_tag_mutability == "IMMUTABLE"])
    error_message = "An image's tag could be written again with another image."
  }

  assert {
    condition     = output.repositories == { api = "mock/api", web = "mock/web" }
    error_message = "The images are not where the cluster looks for them."
  }
}

run "the_images_are_scanned_and_encrypted" {
  command = plan
  module {
    source = "../../modules/aws-registry"
  }

  assert {
    condition     = alltrue([for image in aws_ecr_repository.images : one(image.image_scanning_configuration).scan_on_push])
    error_message = "An image arrives without being scanned."
  }

  assert {
    condition = alltrue([
      for image in aws_ecr_repository.images :
      one(image.encryption_configuration).encryption_type == "KMS" && one(image.encryption_configuration).kms_key == var.key_arn
    ])
    error_message = "An image is not encrypted with the key it was given."
  }
}

run "protected_images_are_not_deleted_by_mistake" {
  command = plan
  module {
    source = "../../modules/aws-registry"
  }

  assert {
    condition     = alltrue([for image in aws_ecr_repository.images : image.force_delete == !var.protected])
    error_message = "A protected repository can be deleted with its images, or one that is not cannot."
  }

  assert {
    condition = alltrue([
      for policy in aws_ecr_lifecycle_policy.images : alltrue([for rule in jsondecode(policy.policy).rules : rule.selection.tagStatus == "untagged"])
    ])
    error_message = "An image with a tag, which a version may be running, expires."
  }
}
