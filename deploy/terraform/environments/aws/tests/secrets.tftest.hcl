# The secrets (modules/aws-secrets), with each size's values: encrypted, drawn once, and never kept in a plan or in the
# state.

mock_provider "aws" {
  source          = "./tests/mocks/aws"
  override_during = plan
}

mock_provider "tls" {
  override_during = plan
}

variable "secrets" {
  type = object({
    revisions     = map(number)
    ledger_key    = string
    rail_key      = string
    recovery_days = number
  })
}

variables {
  name          = "mock"
  revisions     = var.secrets.revisions
  recovery_days = var.secrets.recovery_days
  key_arn       = "arn:aws:kms:us-east-2:000000000000:key/00000000-0000-0000-0000-000000000000"
  tags          = { Product = "payments-ledger", Environment = "mock" }
}

run "the_secrets_are_encrypted" {
  command = plan
  module {
    source = "../../modules/aws-secrets"
  }

  assert {
    condition = alltrue([
      for secret in concat(values(aws_secretsmanager_secret.values), values(aws_secretsmanager_secret.kafka)) : secret.kms_key_id == var.key_arn
    ])
    error_message = "A secret is not encrypted with the key it was given."
  }

  assert {
    condition     = var.recovery_days == 0 || alltrue([for secret in concat(values(aws_secretsmanager_secret.values), values(aws_secretsmanager_secret.kafka)) : secret.recovery_window_in_days >= 7])
    error_message = "A secret deleted by mistake cannot be recovered."
  }
}

run "no_secret_is_kept_in_the_state" {
  command = plan
  module {
    source = "../../modules/aws-secrets"
  }

  assert {
    condition = alltrue([
      for version in concat(
        values(aws_secretsmanager_secret_version.passwords), values(aws_secretsmanager_secret_version.sealing),
        values(aws_secretsmanager_secret_version.kafka), [aws_secretsmanager_secret_version.certificate],
      ) : version.secret_string_wo_version != null
    ])
    error_message = "A secret's value would be kept in the state."
  }
}

run "every_secret_is_there" {
  command = plan
  module {
    source = "../../modules/aws-secrets"
  }

  assert {
    condition = toset(output.product) == toset([
      "database-admin-password", "api-database-password", "worker-database-password", "simulator-database-password",
      "worker-operations-token", "ledger-sealing-keys", "rail-sealing-keys", "api-kafka-password", "worker-kafka-password",
    ])
    error_message = "A secret the product asks for is not drawn, or one that nothing asks for is."
  }

  assert {
    condition = toset(concat(
      [for secret in aws_secretsmanager_secret.values : secret.name], [for secret in aws_secretsmanager_secret.kafka : secret.name],
      )) == toset(concat(
      [for value in output.product : startswith(value, "api-kafka") || startswith(value, "worker-kafka") ? "AmazonMSK_mock/${value}" : "mock/${value}"],
      ["mock/${output.certificate}"],
    ))
    error_message = "A secret is not under the name its service looks for."
  }
}

run "kafka_reads_its_users_and_nothing_else" {
  command = plan
  module {
    source = "../../modules/aws-secrets"
  }

  assert {
    condition     = toset(keys(aws_secretsmanager_secret_policy.kafka)) == toset(["api-kafka-password", "worker-kafka-password"])
    error_message = "A secret that is not one of Kafka's users is open to a service of AWS."
  }

  assert {
    condition = alltrue(flatten([
      for policy in aws_secretsmanager_secret_policy.kafka : [
        for statement in jsondecode(policy.policy).Statement :
        statement.Effect == "Allow" && statement.Principal == { Service = "kafka.amazonaws.com" }
        && statement.Action == "secretsmanager:GetSecretValue" && statement.Resource == policy.secret_arn
      ]
    ]))
    error_message = "Somebody besides Kafka's service reads its users' secrets, or it may do more than read them."
  }
}

run "a_sealing_key_is_drawn_once" {
  command = plan
  module {
    source = "../../modules/aws-secrets"
  }
  variables {
    revisions = { ledger-sealing-keys = 3 }
  }

  assert {
    condition     = aws_secretsmanager_secret_version.sealing["ledger-sealing-keys"].secret_string_wo_version == 1
    error_message = "A new sealing key would take the place of the old one: what it sealed could not be read again."
  }

  assert {
    condition     = output.revisions["ledger-sealing-keys"] == 3
    error_message = "A sealing key written by hand would not be read again."
  }
}

run "a_new_password_is_drawn_when_its_revision_goes_up" {
  command = plan
  module {
    source = "../../modules/aws-secrets"
  }
  variables {
    revisions = { api-database-password = 2, worker-kafka-password = 4 }
  }

  assert {
    condition = (
      aws_secretsmanager_secret_version.passwords["api-database-password"].secret_string_wo_version == 2
      && aws_secretsmanager_secret_version.kafka["worker-kafka-password"].secret_string_wo_version == 4
      && aws_secretsmanager_secret_version.passwords["worker-database-password"].secret_string_wo_version == 1
    )
    error_message = "A password does not change with its revision, or changes with another's."
  }
}

run "a_revision_of_no_secret_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-secrets"
  }
  variables {
    revisions = { some-password = 2 }
  }
  expect_failures = [var.revisions]
}
