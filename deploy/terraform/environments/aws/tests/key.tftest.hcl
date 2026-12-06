# The encryption keys (modules/aws-key): each rotates, can be recovered for days after it is deleted, and gives nobody more
# than its policy says.

mock_provider "aws" {
  source          = "./tests/mocks/aws"
  override_during = plan
}

variables {
  name          = "mock"
  description   = "What the tests would encrypt"
  deletion_days = 7
  tags          = { Product = "payments-ledger", Environment = "mock" }
  services = {
    LogGroups = {
      principal = "logs.us-east-2.amazonaws.com"
      condition = { ArnEquals = { "kms:EncryptionContext:aws:logs:arn" = ["arn:aws:logs:us-east-2:000000000000:log-group:/mock"] } }
    }
  }
}

run "a_key_rotates_and_can_be_recovered" {
  command = plan
  module {
    source = "../../modules/aws-key"
  }

  assert {
    condition     = aws_kms_key.key.enable_key_rotation && aws_kms_key.key.rotation_period_in_days <= 365
    error_message = "The key does not rotate every year."
  }

  assert {
    condition     = aws_kms_key.key.deletion_window_in_days >= 7
    error_message = "The key goes at once when it is deleted."
  }
}

run "a_key_gives_nobody_more_than_it_says" {
  command = plan
  module {
    source = "../../modules/aws-key"
  }

  assert {
    condition     = alltrue([for statement in jsondecode(aws_kms_key.key.policy).Statement : !strcontains(jsonencode(statement.Action), "*")])
    error_message = "The key's policy has a wildcard among its actions."
  }

  assert {
    condition = toset([for statement in jsondecode(aws_kms_key.key.policy).Statement : jsonencode(statement.Principal)]) == toset([
      jsonencode({ AWS = "arn:aws:iam::000000000000:root" }), jsonencode({ Service = "logs.us-east-2.amazonaws.com" }),
    ])
    error_message = "The key's policy lets in somebody besides the account and the services it was told."
  }

  assert {
    condition = alltrue([
      for statement in jsondecode(aws_kms_key.key.policy).Statement : length(statement.Condition) > 0 && !strcontains(jsonencode(statement.Action), "kms:CreateGrant")
      if can(statement.Principal.Service)
    ])
    error_message = "A service uses the key without a condition, or could give its use to another."
  }
}

run "a_service_without_a_condition_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-key"
  }
  variables {
    services = { Anyone = { principal = "logs.us-east-2.amazonaws.com", condition = {} } }
  }
  expect_failures = [var.services]
}

run "a_key_that_goes_at_once_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-key"
  }
  variables {
    deletion_days = 0
  }
  expect_failures = [var.deletion_days]
}

run "a_key_without_its_tags_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-key"
  }
  variables {
    tags = { Product = "payments-ledger" }
  }
  expect_failures = [var.tags]
}
