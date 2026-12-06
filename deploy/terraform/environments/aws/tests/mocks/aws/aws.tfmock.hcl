# What AWS would answer, made up (ADR 253): the names, the numbers and the addresses the modules read from one resource to
# write another, in the shape AWS gives them. Where the shape does not matter the simulated provider makes one up by
# itself, another for each resource (the blocks with nothing in them).

mock_resource "aws_route_table" {
  defaults = {}
}

mock_resource "aws_subnet" {
  defaults = {}
}

mock_resource "aws_nat_gateway" {
  defaults = {}
}

mock_resource "aws_msk_configuration" {
  defaults = {
    arn = "arn:aws:kafka:us-east-2:000000000000:configuration/mock/00000000-0000-0000-0000-000000000000-0"
  }
}

mock_resource "aws_kms_key" {
  defaults = {
    arn    = "arn:aws:kms:us-east-2:000000000000:key/00000000-0000-0000-0000-000000000000"
    key_id = "00000000-0000-0000-0000-000000000000"
  }
}

mock_resource "aws_s3_bucket" {
  defaults = {
    id  = "mock-bucket"
    arn = "arn:aws:s3:::mock-bucket"
  }
}

mock_resource "aws_vpc" {
  defaults = {
    id = "vpc-00000000000000000"
  }
}

mock_resource "aws_security_group" {
  defaults = {
    id = "sg-00000000000000000"
  }
}

mock_resource "aws_iam_role" {
  defaults = {
    arn = "arn:aws:iam::000000000000:role/mock"
  }
}

mock_resource "aws_eks_cluster" {
  defaults = {
    arn      = "arn:aws:eks:us-east-2:000000000000:cluster/mock"
    endpoint = "https://mock.eks.example.com"
    certificate_authority = [{
      data = "bW9jaw=="
    }]
  }
}

mock_resource "aws_eks_node_group" {
  defaults = {
    resources = [{
      autoscaling_groups              = [{ name = "mock-nodes" }]
      remote_access_security_group_id = null
    }]
  }
}

mock_resource "aws_db_instance" {
  defaults = {
    address = "mock-database.example.com"
  }
}

mock_resource "aws_msk_cluster" {
  defaults = {
    arn                          = "arn:aws:kafka:us-east-2:000000000000:cluster/mock/00000000-0000-0000-0000-000000000000-0"
    bootstrap_brokers_sasl_scram = "mock-1.example.com:9096,mock-2.example.com:9096"
  }
}

mock_resource "aws_secretsmanager_secret" {
  defaults = {
    id  = "arn:aws:secretsmanager:us-east-2:000000000000:secret:mock-000000"
    arn = "arn:aws:secretsmanager:us-east-2:000000000000:secret:mock-000000"
  }
}

mock_resource "aws_acm_certificate" {
  defaults = {
    arn = "arn:aws:acm:us-east-2:000000000000:certificate/00000000-0000-0000-0000-000000000000"
    domain_validation_options = [{
      domain_name           = "ledger.example.com"
      resource_record_name  = "_mock.ledger.example.com."
      resource_record_type  = "CNAME"
      resource_record_value = "_mock.acm-validations.example.com."
    }]
  }
}

mock_resource "aws_lb" {
  defaults = {
    arn      = "arn:aws:elasticloadbalancing:us-east-2:000000000000:loadbalancer/net/mock/0000000000000000"
    dns_name = "mock-load-balancer.example.com"
    zone_id  = "Z00000000000000000000"
  }
}

mock_resource "aws_lb_target_group" {
  defaults = {
    arn = "arn:aws:elasticloadbalancing:us-east-2:000000000000:targetgroup/mock/0000000000000000"
  }
}

# A secret as Kafka's are kept; the others' values are read whole, and this one is long enough to pass for any.
mock_ephemeral "aws_secretsmanager_secret_version" {
  defaults = {
    secret_string = "{\"username\":\"mock\",\"password\":\"the-value-of-a-secret-that-no-plan-may-hold\"}"
  }
}
