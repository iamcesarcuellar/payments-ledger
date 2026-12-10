# What runs inside the cluster (modules/aws-workloads), with each size's values: the product restricted, over TLS to the
# database and to Kafka, from the account's own images, and its secrets out of the state.

mock_provider "kubernetes" {
  override_during = plan
}

mock_provider "helm" {
  override_during = plan
}

mock_provider "tls" {
  override_during = plan
  mock_resource "tls_self_signed_cert" {
    defaults = {
      cert_pem = "a certificate the tests made up"
    }
  }
}

variables {
  release = {
    version = "1.0.0"
    digests = {
      api       = "sha256:0000000000000000000000000000000000000000000000000000000000000001"
      worker    = "sha256:0000000000000000000000000000000000000000000000000000000000000002"
      simulator = "sha256:0000000000000000000000000000000000000000000000000000000000000003"
      web       = "sha256:0000000000000000000000000000000000000000000000000000000000000004"
    }
  }
  images = {
    registry = "000000000000.dkr.ecr.us-east-2.amazonaws.com"
    repositories = {
      api           = "mock/api"
      worker        = "mock/worker"
      simulator     = "mock/simulator"
      web           = "mock/web"
      web-server    = "mock/web-server"
      observability = "mock/observability"
      alertmanager  = "mock/alertmanager"
      rollouts      = "mock/rollouts"
      curl          = "mock/curl"
    }
  }
  entrance = { host = "ledger.example.com", node_port = 30704, replicas = 2 }
  database = {
    address    = "mock-database.example.com"
    port       = 5432
    name       = "ledger"
    admin_user = "ledger_admin"
    authority  = "-----BEGIN CERTIFICATE-----"
    cidrs      = ["10.40.8.0/24", "10.40.9.0/24"]
  }
  kafka = {
    brokers          = "mock-1.example.com:9096,mock-2.example.com:9096"
    port             = 9096
    cidrs            = ["10.40.8.0/24", "10.40.9.0/24"]
    api_user         = "ledger-api"
    worker_user      = "ledger-worker"
    replicas         = 2
    in_sync_replicas = 1
  }
  vpc_cidr    = "10.40.0.0/16"
  active_keys = { ledger = "cloud-1", rail = "cloud-1" }
  secrets = {
    product     = ["database-admin-password", "api-database-password"]
    certificate = "entrance-private-key"
    revisions   = { database-admin-password = 1, api-database-password = 2, entrance-private-key = 5 }
  }
  secret_values = {
    database-admin-password = "a-password-the-tests-made-up-and-nothing-uses"
    api-database-password   = "another-password-the-tests-made-up-for-nothing"
    entrance-private-key    = "a-private-key-the-tests-made-up-and-nothing-uses"
  }
}

run "the_product_runs_restricted" {
  command = plan
  module {
    source = "../../modules/aws-workloads"
  }

  assert {
    condition     = one(kubernetes_namespace_v1.environment.metadata).labels["pod-security.kubernetes.io/enforce"] == "restricted"
    error_message = "The product's namespace admits a pod that is not restricted (ADR 195)."
  }

  assert {
    condition     = output.chart_values.environment == var.environment && !contains(["local", "test"], output.chart_values.environment)
    error_message = "The services run as a local environment, which allows the repository's example secrets (ADR 160)."
  }
}

run "everything_it_reaches_is_over_tls" {
  command = plan
  module {
    source = "../../modules/aws-workloads"
  }

  assert {
    condition = (
      endswith(output.chart_values.database.url, "?sslmode=verify-full&sslrootcert=/etc/payments-ledger/database/${output.chart_values.database.authority.key}")
      && contains(output.chart_objects.config_maps[output.chart_values.database.authority.configMap], output.chart_values.database.authority.key)
    )
    error_message = "The services reach the database without TLS, or without checking that it is the database."
  }

  assert {
    condition     = output.chart_values.kafka.protocol == "SASL_SSL" && output.chart_values.kafka.apiUser != output.chart_values.kafka.workerUser
    error_message = "The services reach Kafka without TLS, or with the same user."
  }

  assert {
    condition     = output.chart_values.api.secureCookies
    error_message = "The session's cookies travel without TLS."
  }
}

run "the_images_are_the_accounts_own" {
  command = plan
  module {
    source = "../../modules/aws-workloads"
  }

  assert {
    condition = output.chart_values.images.registry == var.images.registry && alltrue([
      for image in ["api", "worker", "simulator", "web"] :
      output.chart_values.images[image] == { repository = var.images.repositories[image], digest = var.release.digests[image] }
    ])
    error_message = "One of the product's images is not the account's own, pinned by its digest."
  }

  assert {
    condition = alltrue([
      for image in values(local.beside) : can(regex("^${var.images.registry}/mock/[a-z-]+:[^:@]+$", image))
    ])
    error_message = "An image of what runs beside the product is not the account's own, at the tag compose.yaml pins."
  }
}

run "the_pods_reach_what_they_use_alone" {
  command = plan
  module {
    source = "../../modules/aws-workloads"
  }

  assert {
    condition = alltrue([
      for destination, told in { database = var.database, kafka = var.kafka } :
      jsonencode(output.chart_values.networkPolicy[destination]) == jsonencode({
        ports = [told.port], to = [for cidr in told.cidrs : { ipBlock = { cidr = cidr } }]
      })
    ])
    error_message = "The pods reach more than the database and Kafka, on their ports."
  }

  assert {
    condition     = alltrue([for peers in [output.chart_values.networkPolicy.webFrom, output.chart_values.networkPolicy.apiFrom, output.chart_values.networkPolicy.telemetry.to] : length(peers) == 1])
    error_message = "The panel or the API are reached by something besides the entrance, or the telemetry leaves to something besides the collector."
  }

  assert {
    condition     = output.chart_values.api.trustedProxies == "10\\.40\\.\\d{1,3}\\.\\d{1,3}"
    error_message = "The API believes the address a proxy outside the VPC forwards (ADR 161)."
  }
}

run "its_versions_change_as_on_the_local_cluster" {
  command = plan
  module {
    source = "../../modules/aws-workloads"
  }

  assert {
    condition = (
      output.chart_values.versionChange.strategy == "blueGreen"
      && output.chart_values.versionChange.blueGreen.prometheus == module.observability.prometheus_url
      && output.chart_values.telemetry == { enabled = true, otlpEndpoint = module.observability.otlp_endpoint }
    )
    error_message = "A new version would take the traffic without being measured (ADR 225)."
  }
}

run "a_secret_that_changes_is_read_again" {
  command = plan
  module {
    source = "../../modules/aws-workloads"
  }

  assert {
    condition     = kubernetes_secret_v1.product.data_wo_revision == 3
    error_message = "The cluster's Secret would not be written again when one of the product's secrets changes."
  }

  assert {
    condition     = tls_self_signed_cert.entrance.private_key_pem_wo_version == 5
    error_message = "The entrance's certificate would not be made again when its key changes."
  }
}

run "the_repositorys_example_secrets_are_refused" {
  command = plan
  module {
    source = "../../modules/aws-workloads"
  }
  variables {
    environment = "local"
  }
  expect_failures = [var.environment]
}

run "an_image_without_its_digest_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-workloads"
  }
  variables {
    release = { version = "1.0.0", digests = { api = "sha256:0000000000000000000000000000000000000000000000000000000000000001" } }
  }
  expect_failures = [var.release]
}

run "a_database_nobody_vouches_for_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-workloads"
  }
  variables {
    database = {
      address    = "mock-database.example.com"
      port       = 5432
      name       = "ledger"
      admin_user = "ledger_admin"
      authority  = "no certificate"
      cidrs      = ["10.40.8.0/24"]
    }
  }
  expect_failures = [var.database]
}

run "the_workers_may_be_stopped_while_the_database_is_restored" {
  command = plan
  module {
    source = "../../modules/aws-workloads"
  }
  variables {
    services = { api = 2, worker = 0, web = 2 }
  }

  assert {
    condition     = output.chart_values.worker.replicas == 0 && output.chart_values.api.replicas == 2
    error_message = "A release without workers, which restoring the database asks for first (docs/operations/cloud-deployment.md), cannot be applied."
  }
}

run "an_api_without_instances_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-workloads"
  }
  variables {
    services = { api = 0, worker = 1, web = 2 }
  }
  expect_failures = [var.services]
}
