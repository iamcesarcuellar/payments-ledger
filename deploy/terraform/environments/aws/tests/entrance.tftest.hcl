# The way in (modules/aws-entrance), with each size's values: HTTPS alone, from whoever is allowed, encrypted as far as the
# nodes, and recorded.

mock_provider "aws" {
  source          = "./tests/mocks/aws"
  override_during = plan
}

variable "dns_zone_id" {
  type = string
}

variables {
  name    = "mock"
  zone_id = var.dns_zone_id
  vpc_id  = "vpc-00000000000000000"
  subnets = ["subnet-00000000000000000", "subnet-00000000000000001"]
  nodes   = { security_group_id = "sg-00000000000000001", autoscaling_group = "mock-nodes", port = 30704 }
  records = { bucket = "mock-bucket", folder = "entrance" }
  tags    = { Product = "payments-ledger", Environment = "mock" }
}

run "the_way_in_is_https_alone" {
  command = plan
  module {
    source = "../../modules/aws-entrance"
  }

  assert {
    condition = (
      aws_lb_listener.entrance.protocol == "TLS" && aws_lb_listener.entrance.port == 443
      && aws_lb_listener.entrance.certificate_arn == aws_acm_certificate_validation.entrance.certificate_arn
    )
    error_message = "The load balancer takes something besides HTTPS with the environment's certificate."
  }

  assert {
    condition     = startswith(aws_lb_listener.entrance.ssl_policy, "ELBSecurityPolicy-TLS13-1-2-Res-")
    error_message = "The load balancer takes a version of TLS before 1.2, or a weak cipher."
  }

  assert {
    condition     = aws_acm_certificate.entrance.domain_name == var.host && aws_acm_certificate.entrance.validation_method == "DNS"
    error_message = "The certificate is not the environment's name's, or AWS cannot renew it by itself."
  }
}

run "it_is_encrypted_as_far_as_the_nodes" {
  command = plan
  module {
    source = "../../modules/aws-entrance"
  }

  assert {
    condition     = aws_lb_target_group.entrance.protocol == "TLS" && one(aws_lb_target_group.entrance.health_check).protocol == "HTTPS"
    error_message = "What the load balancer sends the nodes travels in the clear."
  }

  assert {
    condition     = tobool(aws_lb_target_group.entrance.preserve_client_ip)
    error_message = "The API would not know the address of whoever calls it (ADR 161)."
  }
}

run "it_opens_to_whoever_is_allowed" {
  command = plan
  module {
    source = "../../modules/aws-entrance"
  }

  assert {
    condition = (
      toset([for rule in aws_vpc_security_group_ingress_rule.clients : rule.cidr_ipv4]) == toset(var.clients)
      && alltrue([for rule in aws_vpc_security_group_ingress_rule.clients : rule.from_port == 443 && rule.to_port == 443])
    )
    error_message = "The load balancer is open to somebody who was not allowed, or on a port besides 443."
  }

  assert {
    condition     = toset(aws_lb.entrance.security_groups) == toset([aws_security_group.entrance.id])
    error_message = "The load balancer has a security group besides its own."
  }
}

run "it_reaches_the_nodes_entrance_and_nothing_else" {
  command = plan
  module {
    source = "../../modules/aws-entrance"
  }

  assert {
    condition = (
      aws_vpc_security_group_egress_rule.nodes.referenced_security_group_id == var.nodes.security_group_id
      && aws_vpc_security_group_egress_rule.nodes.from_port == var.nodes.port && aws_vpc_security_group_egress_rule.nodes.to_port == var.nodes.port
      && aws_vpc_security_group_egress_rule.nodes.cidr_ipv4 == null
    )
    error_message = "The load balancer reaches more than the entrance of the cluster."
  }

  assert {
    condition = (
      aws_vpc_security_group_ingress_rule.nodes.security_group_id == var.nodes.security_group_id
      && aws_vpc_security_group_ingress_rule.nodes.referenced_security_group_id == aws_security_group.entrance.id
      && aws_vpc_security_group_ingress_rule.nodes.from_port == var.nodes.port && aws_vpc_security_group_ingress_rule.nodes.to_port == var.nodes.port
      && aws_vpc_security_group_ingress_rule.nodes.cidr_ipv4 == null
    )
    error_message = "The nodes are reached by something besides the load balancer, or on a port besides the entrance's."
  }
}

run "every_connection_is_recorded" {
  command = plan
  module {
    source = "../../modules/aws-entrance"
  }

  assert {
    condition     = one(aws_lb.entrance.access_logs).enabled && one(aws_lb.entrance.access_logs).bucket == var.records.bucket
    error_message = "The connections of the load balancer are not recorded."
  }
}

run "a_protected_entrance_is_not_deleted_by_mistake" {
  command = plan
  module {
    source = "../../modules/aws-entrance"
  }

  assert {
    condition     = aws_lb.entrance.enable_deletion_protection == var.protected
    error_message = "A protected load balancer can be deleted, or one that is not cannot."
  }
}

run "a_name_that_is_not_a_hosts_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-entrance"
  }
  variables {
    host = "https://ledger.example.com"
  }
  expect_failures = [var.host]
}

run "an_entrance_for_nobody_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-entrance"
  }
  variables {
    clients = []
  }
  expect_failures = [var.clients]
}
