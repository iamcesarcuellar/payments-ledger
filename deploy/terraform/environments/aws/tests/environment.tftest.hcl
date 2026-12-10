# The whole environment, with each size's values: its two steps, what each size promises, and the chart, which gets from it
# everything it asks for.

mock_provider "aws" {
  source          = "./tests/mocks/aws"
  override_during = plan
}

mock_provider "kubernetes" {
  override_during = plan
}

mock_provider "helm" {
  override_during = plan
}

mock_provider "tls" {
  override_during = plan
}

# Helm itself, which draws the chart: it reaches no cluster and needs none.
provider "helm" {
  alias = "drawing"
}

variable "repository" {
  type = string
}

variables {
  database_authority = "tests/authority.pem"
  release = {
    version = "1.0.0"
    digests = {
      api       = "sha256:0000000000000000000000000000000000000000000000000000000000000001"
      worker    = "sha256:0000000000000000000000000000000000000000000000000000000000000002"
      simulator = "sha256:0000000000000000000000000000000000000000000000000000000000000003"
      web       = "sha256:0000000000000000000000000000000000000000000000000000000000000004"
    }
  }
}

run "the_first_step_has_only_what_lives_in_aws" {
  command = plan
  variables {
    release = null
  }

  assert {
    condition     = length(module.workloads) == 0 && output.chart_values == null
    error_message = "Something would run inside the cluster before its images are in the registry."
  }

  assert {
    condition = toset(keys(output.repositories)) == toset([
      "api", "worker", "simulator", "web", "web-server", "observability", "alertmanager", "rollouts", "curl",
    ])
    error_message = "An image the cluster runs has no repository to come from."
  }
}

run "the_second_step_has_the_product" {
  command = plan

  assert {
    condition     = length(module.workloads) == 1 && output.chart_values.environment == var.environment
    error_message = "The product would not run."
  }

  assert {
    condition     = output.url == "https://${var.host}"
    error_message = "The panel is not under the environment's host."
  }

  assert {
    condition = (
      output.chart_values.kafka.replicationFactor == var.kafka.replicas && output.chart_values.kafka.minInsyncReplicas == var.kafka.in_sync_replicas
      && output.chart_values.api.replicas == var.services.api && output.chart_values.worker.replicas == var.services.worker
      && output.chart_values.web.replicas == var.services.web
    )
    error_message = "The chart does not get the size's values."
  }

  assert {
    condition = (
      [for peer in output.chart_values.networkPolicy.database.to : peer.ipBlock.cidr] == module.network.data_cidrs
      && [for peer in output.chart_values.networkPolicy.kafka.to : peer.ipBlock.cidr] == module.network.data_cidrs
    )
    error_message = "The pods do not reach the data subnets, where the database and Kafka are."
  }
}

# The chart drawn with the environment's values and nothing else: Helm refuses a value that is missing, misspelled or of
# another type, as the chart's schema says, and every Secret the chart reads must be one the environment writes. The
# checks of a change of version are the exception: the first change makes their Secret, through the API (ADR 228).
run "the_chart_gets_everything_it_asks_for" {
  command = plan
  module {
    source = "./tests/chart"
  }
  providers = {
    helm = helm.drawing
  }
  variables {
    chart     = "${var.repository}/deploy/chart"
    namespace = run.the_second_step_has_the_product.chart_objects.namespace
    values    = run.the_second_step_has_the_product.chart_values
  }

  assert {
    condition = length(setsubtract(
      [for reference in output.secrets : "${reference[0]}/${reference[1]}" if reference[0] != "payments-ledger-version-checks"],
      flatten([for name, keys in run.the_second_step_has_the_product.chart_objects.secrets : [for key in keys : "${name}/${key}"]]),
    )) == 0
    error_message = "The chart reads a Secret the environment does not write: ${jsonencode(output.secrets)}."
  }

  assert {
    condition = length(setsubtract(
      flatten([for name, keys in run.the_second_step_has_the_product.chart_objects.secrets : [for key in keys : "${name}/${key}"]]),
      [for reference in output.secrets : "${reference[0]}/${reference[1]}"],
    )) == 0
    error_message = "The environment writes a Secret the chart does not read: ${jsonencode(output.secrets)}."
  }

  assert {
    condition     = toset(output.config_maps) == toset(keys(run.the_second_step_has_the_product.chart_objects.config_maps))
    error_message = "The chart mounts a ConfigMap that neither it nor the environment makes: ${jsonencode(output.config_maps)}."
  }

  assert {
    condition     = toset(output.digests) == toset(values(var.release.digests))
    error_message = "The chart does not run the release's images, each by its digest: ${jsonencode(output.digests)}."
  }
}

run "the_production_size_is_spread_and_protected" {
  command = plan

  assert {
    condition = var.environment != "production" || (
      length(var.zones) == 3 && var.network.nat_gateways == 3 && var.cluster.nodes.count >= 3 && var.kafka.brokers >= 3
      && var.database.multi_zone && alltrue([for count in values(var.services) : count >= 3])
    )
    error_message = "The production size is not spread across three zones."
  }

  assert {
    condition     = var.environment != "production" || (var.protected && var.database.backup_days == 35 && var.secrets.recovery_days == 30 && var.log_days >= 90)
    error_message = "The production size can be deleted by mistake, or keeps fewer copies and logs than it says."
  }

  assert {
    condition     = contains(["demo", "production"], var.environment)
    error_message = "There is a size these tests do not know."
  }
}

run "a_protected_environment_without_copies_is_refused" {
  command = plan
  variables {
    protected = true
    zones     = ["us-east-2a", "us-east-2b"]
    network   = { cidr = "10.40.0.0/16", nat_gateways = 1 }
    database  = { version = "18.7", class = "db.t4g.small", storage_gib = 20, multi_zone = false, backup_days = 7 }
    kafka     = { version = "4.2.x.kraft", broker_type = "kafka.t3.small", brokers = 2, storage_gib = 10, replicas = 2, in_sync_replicas = 1 }
    secrets   = { revisions = {}, ledger_key = "cloud-1", rail_key = "cloud-1", recovery_days = 0 }
  }
  expect_failures = [var.database, var.kafka, var.secrets]
}

run "operators_of_another_account_are_refused" {
  command = plan
  variables {
    operators = { roles = ["arn:aws:iam::111111111111:role/operator"], cidrs = ["203.0.113.0/24"] }
  }
  expect_failures = [var.operators]
}

run "an_environment_called_local_is_refused" {
  command = plan
  variables {
    environment = "local"
  }
  expect_failures = [var.environment]
}
