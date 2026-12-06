# Where the records are kept (modules/aws-logs), with each size's values: encrypted, closed to everybody but the service
# that writes them, and gone when their time is up.

mock_provider "aws" {
  source          = "./tests/mocks/aws"
  override_during = plan
}

variables {
  name    = "mock"
  days    = 30
  key_arn = "arn:aws:kms:us-east-2:000000000000:key/00000000-0000-0000-0000-000000000000"
  tags    = { Product = "payments-ledger", Environment = "mock" }
  groups = {
    cluster = "/aws/eks/mock/cluster"
    kafka   = "/aws/msk/mock"
  }
}

run "the_records_are_encrypted_and_end" {
  command = plan
  module {
    source = "../../modules/aws-logs"
  }

  assert {
    condition = length(aws_cloudwatch_log_group.groups) == 2 && alltrue([
      for group in aws_cloudwatch_log_group.groups : group.kms_key_id == var.key_arn && group.retention_in_days == var.days
    ])
    error_message = "A log group is not encrypted with the key it was given, or keeps its logs for ever."
  }

  assert {
    condition = alltrue([
      for encryption in one(aws_s3_bucket_server_side_encryption_configuration.logs.rule).apply_server_side_encryption_by_default :
      encryption.sse_algorithm == "aws:kms" && encryption.kms_master_key_id == var.key_arn
    ])
    error_message = "The bucket of the records is not encrypted with the key it was given."
  }

  assert {
    condition = anytrue([
      for rule in aws_s3_bucket_lifecycle_configuration.logs.rule : rule.status == "Enabled" && one(rule.expiration).days == var.days
    ])
    error_message = "The bucket keeps the records for ever."
  }
}

run "the_records_are_closed_to_the_public" {
  command = plan
  module {
    source = "../../modules/aws-logs"
  }

  assert {
    condition = (
      aws_s3_bucket_public_access_block.logs.block_public_acls && aws_s3_bucket_public_access_block.logs.block_public_policy
      && aws_s3_bucket_public_access_block.logs.ignore_public_acls && aws_s3_bucket_public_access_block.logs.restrict_public_buckets
    )
    error_message = "The bucket of the records could be opened to the public."
  }

  assert {
    condition = alltrue([
      for statement in jsondecode(aws_s3_bucket_policy.logs.policy).Statement :
      try(statement.Principal.Service, "") == "delivery.logs.amazonaws.com" && statement.Condition.StringEquals["aws:SourceAccount"] == var.account_id
      if statement.Effect == "Allow"
    ])
    error_message = "Somebody besides the service that writes the records for this account reaches the bucket."
  }

  assert {
    condition = alltrue([
      for statement in jsondecode(aws_s3_bucket_policy.logs.policy).Statement : contains(["s3:PutObject", "s3:GetBucketAcl"], statement.Action)
      if statement.Effect == "Allow"
    ])
    error_message = "The service that writes the records may do more than write them."
  }

  assert {
    condition = anytrue([
      for statement in jsondecode(aws_s3_bucket_policy.logs.policy).Statement :
      statement.Effect == "Deny" && statement.Principal == "*" && try(statement.Condition.Bool["aws:SecureTransport"], "") == "false"
    ])
    error_message = "The bucket answers without TLS."
  }
}

run "protected_records_are_not_deleted_by_mistake" {
  command = plan
  module {
    source = "../../modules/aws-logs"
  }

  assert {
    condition     = aws_s3_bucket.logs.force_destroy == !var.protected
    error_message = "A protected bucket can be deleted with its records, or one that is not cannot."
  }

  assert {
    condition     = one(aws_s3_bucket_versioning.logs.versioning_configuration).status == "Enabled"
    error_message = "A record written over is lost."
  }
}

run "records_kept_for_ever_are_refused" {
  command = plan
  module {
    source = "../../modules/aws-logs"
  }
  variables {
    days = 0
  }
  expect_failures = [var.days]
}
