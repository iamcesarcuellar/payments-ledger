# The database (modules/aws-database), with each size's values: encrypted, reached from the cluster alone and over TLS,
# copied every night, and kept when the environment is protected.

mock_provider "aws" {
  source          = "./tests/mocks/aws"
  override_during = plan
}

variables {
  name                      = "mock"
  vpc_id                    = "vpc-00000000000000000"
  subnets                   = ["subnet-00000000000000000", "subnet-00000000000000001"]
  clients_security_group_id = "sg-00000000000000001"
  admin_password            = "a-password-the-tests-made-up-and-nothing-uses"
  admin_password_revision   = 1
  key_arn                   = "arn:aws:kms:us-east-2:000000000000:key/00000000-0000-0000-0000-000000000000"
  tags                      = { Product = "payments-ledger", Environment = "mock" }
}

run "the_database_is_encrypted" {
  command = plan
  module {
    source = "../../modules/aws-database"
  }

  assert {
    condition     = aws_db_instance.database.storage_encrypted && aws_db_instance.database.kms_key_id == var.key_arn
    error_message = "The database, or its copies, are not encrypted with the key they were given."
  }

  assert {
    condition     = aws_db_instance.database.performance_insights_kms_key_id == var.key_arn
    error_message = "What the database keeps of its queries is not encrypted with the key it was given."
  }

  assert {
    condition     = one([for parameter in aws_db_parameter_group.database.parameter : parameter.value if parameter.name == "rds.force_ssl"]) == "1"
    error_message = "The database takes connections without TLS."
  }
}

run "the_database_is_reached_from_the_cluster_alone" {
  command = plan
  module {
    source = "../../modules/aws-database"
  }

  assert {
    condition     = !aws_db_instance.database.publicly_accessible
    error_message = "The database has a public address."
  }

  assert {
    condition     = toset(aws_db_subnet_group.database.subnet_ids) == toset(var.subnets)
    error_message = "The database is not in the data subnets."
  }

  assert {
    condition     = toset(aws_db_instance.database.vpc_security_group_ids) == toset([aws_security_group.database.id])
    error_message = "The database has a security group besides its own."
  }

  assert {
    condition = (
      aws_vpc_security_group_ingress_rule.database.referenced_security_group_id == var.clients_security_group_id
      && aws_vpc_security_group_ingress_rule.database.cidr_ipv4 == null
      && aws_vpc_security_group_ingress_rule.database.cidr_ipv6 == null
      && aws_vpc_security_group_ingress_rule.database.from_port == 5432
      && aws_vpc_security_group_ingress_rule.database.to_port == 5432
    )
    error_message = "The database's port is open to something besides the cluster's nodes."
  }
}

run "the_database_is_copied_every_night" {
  command = plan
  module {
    source = "../../modules/aws-database"
  }

  assert {
    condition     = aws_db_instance.database.backup_retention_period == var.database.backup_days && aws_db_instance.database.backup_retention_period >= 7
    error_message = "The database's copies do not go back a week."
  }

  assert {
    condition     = aws_db_instance.database.copy_tags_to_snapshot
    error_message = "The database's copies do not say whose they are."
  }
}

run "a_protected_database_is_not_deleted_by_mistake" {
  command = plan
  module {
    source = "../../modules/aws-database"
  }

  assert {
    condition     = aws_db_instance.database.deletion_protection == var.protected
    error_message = "A protected database can be deleted, or one that is not cannot."
  }

  assert {
    condition = !var.protected || (
      !aws_db_instance.database.skip_final_snapshot && aws_db_instance.database.final_snapshot_identifier != null
      && !aws_db_instance.database.delete_automated_backups
    )
    error_message = "A protected database that is deleted leaves no copy behind."
  }

  assert {
    condition     = !var.protected || (aws_db_instance.database.multi_az && aws_db_instance.database.backup_retention_period >= 30)
    error_message = "A protected database has no second machine in another zone, or less than a month of copies."
  }
}

run "the_database_keeps_no_secret_where_it_could_be_read" {
  command = plan
  module {
    source = "../../modules/aws-database"
  }

  assert {
    condition     = aws_db_instance.database.password == null && aws_db_instance.database.password_wo_version == var.admin_password_revision
    error_message = "The administrator's password would be kept in the state."
  }

  assert {
    condition = { for parameter in aws_db_parameter_group.database.parameter : parameter.name => parameter.value if startswith(parameter.name, "log_") } == {
      log_connections         = "1"
      log_disconnections      = "1"
      log_error_verbosity     = "terse"
      log_min_error_statement = "panic"
    }
    error_message = "The database's log does not say who connects, or says the values of a statement that failed (ADR 179)."
  }

  assert {
    condition     = toset(aws_db_instance.database.enabled_cloudwatch_logs_exports) == toset(["postgresql", "upgrade"])
    error_message = "The database's log is not kept."
  }
}

run "the_database_changes_version_when_the_code_says" {
  command = plan
  module {
    source = "../../modules/aws-database"
  }

  assert {
    condition = (
      !aws_db_instance.database.auto_minor_version_upgrade && !aws_db_instance.database.allow_major_version_upgrade
      && aws_db_instance.database.engine_version == var.database.version
    )
    error_message = "The database changes version by itself."
  }

  assert {
    condition     = aws_db_instance.database.max_allocated_storage == null && aws_db_instance.database.engine_lifecycle_support == "open-source-rds-extended-support-disabled"
    error_message = "The database costs more by itself: its disk grows, or its support is extended."
  }
}

run "a_database_without_copies_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-database"
  }
  variables {
    database = { version = "18.7", class = "db.t4g.small", storage_gib = 20, multi_zone = false, backup_days = 0 }
  }
  expect_failures = [var.database]
}

run "a_database_of_another_version_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-database"
  }
  variables {
    database = { version = "17.9", class = "db.t4g.small", storage_gib = 20, multi_zone = false, backup_days = 7 }
  }
  expect_failures = [var.database]
}

run "a_short_password_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-database"
  }
  variables {
    admin_password = "short"
  }
  expect_failures = [var.admin_password]
}
