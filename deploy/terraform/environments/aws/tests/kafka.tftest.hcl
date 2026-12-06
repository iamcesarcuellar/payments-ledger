# Kafka (modules/aws-kafka), with each size's values: encrypted, reached from the cluster alone, over TLS and with a user,
# and losing no event when a broker goes away.

mock_provider "aws" {
  source          = "./tests/mocks/aws"
  override_during = plan
}

variable "zones" {
  type = list(string)
}

variable "protected" {
  type = bool
}

variables {
  name                      = "mock"
  vpc_id                    = "vpc-00000000000000000"
  subnets                   = [for zone in var.zones : "subnet-${zone}"]
  clients_security_group_id = "sg-00000000000000001"
  users                     = ["arn:aws:secretsmanager:us-east-2:000000000000:secret:AmazonMSK_mock-000000"]
  key_arn                   = "arn:aws:kms:us-east-2:000000000000:key/00000000-0000-0000-0000-000000000000"
  log_group                 = "/aws/msk/mock"
  tags                      = { Product = "payments-ledger", Environment = "mock" }
}

run "kafka_is_encrypted" {
  command = plan
  module {
    source = "../../modules/aws-kafka"
  }

  assert {
    condition     = one(aws_msk_cluster.kafka.encryption_info).encryption_at_rest_kms_key_arn == var.key_arn
    error_message = "The brokers' disks are not encrypted with the key they were given."
  }

  assert {
    condition = (
      one(one(aws_msk_cluster.kafka.encryption_info).encryption_in_transit).client_broker == "TLS"
      && one(one(aws_msk_cluster.kafka.encryption_info).encryption_in_transit).in_cluster
    )
    error_message = "The events travel in the clear, to the brokers or between them."
  }
}

run "kafka_asks_for_a_user" {
  command = plan
  module {
    source = "../../modules/aws-kafka"
  }

  assert {
    condition = (
      !one(aws_msk_cluster.kafka.client_authentication).unauthenticated
      && one(one(aws_msk_cluster.kafka.client_authentication).sasl).scram
      && !one(one(aws_msk_cluster.kafka.client_authentication).sasl).iam
    )
    error_message = "Kafka is entered without a user, or by another way than the product's users."
  }

  assert {
    condition     = toset(aws_msk_scram_secret_association.users.secret_arn_list) == toset(var.users)
    error_message = "Kafka's users are not the product's."
  }
}

run "kafka_is_reached_from_the_cluster_alone" {
  command = plan
  module {
    source = "../../modules/aws-kafka"
  }

  assert {
    condition     = one(one(one(aws_msk_cluster.kafka.broker_node_group_info).connectivity_info).public_access).type == "DISABLED"
    error_message = "The brokers have public addresses."
  }

  assert {
    condition = (
      toset(one(aws_msk_cluster.kafka.broker_node_group_info).client_subnets) == toset(var.subnets)
      && toset(one(aws_msk_cluster.kafka.broker_node_group_info).security_groups) == toset([aws_security_group.kafka.id])
    )
    error_message = "The brokers are not in the data subnets, or have a security group besides their own."
  }

  assert {
    condition = (
      aws_vpc_security_group_ingress_rule.kafka.referenced_security_group_id == var.clients_security_group_id
      && aws_vpc_security_group_ingress_rule.kafka.cidr_ipv4 == null
      && aws_vpc_security_group_ingress_rule.kafka.cidr_ipv6 == null
      && aws_vpc_security_group_ingress_rule.kafka.from_port == 9096
      && aws_vpc_security_group_ingress_rule.kafka.to_port == 9096
    )
    error_message = "Kafka is open to something besides the cluster's nodes, or on a port besides the one of the users."
  }
}

run "no_event_is_lost_when_a_broker_goes_away" {
  command = plan
  module {
    source = "../../modules/aws-kafka"
  }

  assert {
    condition = alltrue([
      for setting in [
        "auto.create.topics.enable=false",
        "unclean.leader.election.enable=false",
        "default.replication.factor=${var.kafka.replicas}",
        "min.insync.replicas=${var.kafka.in_sync_replicas}",
      ] : contains(split("\n", aws_msk_configuration.kafka.server_properties), setting)
    ])
    error_message = "Kafka could choose as leader a broker that fell behind, make a topic by itself, or keep fewer copies than it was told."
  }

  assert {
    condition     = !var.protected || (var.kafka.replicas >= 3 && var.kafka.in_sync_replicas >= 2 && var.kafka.brokers >= 3)
    error_message = "A protected environment keeps fewer than three copies of an event."
  }

  assert {
    condition     = one(aws_msk_cluster.kafka.configuration_info).arn == aws_msk_configuration.kafka.arn
    error_message = "The brokers do not run with these settings."
  }
}

run "what_the_brokers_do_is_logged" {
  command = plan
  module {
    source = "../../modules/aws-kafka"
  }

  assert {
    condition = (
      one(one(one(aws_msk_cluster.kafka.logging_info).broker_logs).cloudwatch_logs).enabled
      && one(one(one(aws_msk_cluster.kafka.logging_info).broker_logs).cloudwatch_logs).log_group == var.log_group
    )
    error_message = "The brokers' logs are not kept."
  }
}

run "one_copy_of_each_event_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-kafka"
  }
  variables {
    subnets = ["subnet-a", "subnet-b"]
    kafka   = { version = "4.2.x.kraft", broker_type = "kafka.t3.small", brokers = 2, storage_gib = 10, replicas = 1, in_sync_replicas = 1 }
  }
  expect_failures = [var.kafka]
}

run "writes_that_stop_with_one_broker_away_are_refused" {
  command = plan
  module {
    source = "../../modules/aws-kafka"
  }
  variables {
    subnets = ["subnet-a", "subnet-b"]
    kafka   = { version = "4.2.x.kraft", broker_type = "kafka.t3.small", brokers = 2, storage_gib = 10, replicas = 2, in_sync_replicas = 2 }
  }
  expect_failures = [var.kafka]
}

run "a_kafka_nobody_enters_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-kafka"
  }
  variables {
    users = []
  }
  expect_failures = [var.users]
}
