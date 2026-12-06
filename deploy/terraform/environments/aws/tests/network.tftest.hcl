# The network (modules/aws-network), with each size's values: the nodes go out and nobody comes in to them, the data reach
# nothing outside the VPC, and every connection is recorded.

mock_provider "aws" {
  source          = "./tests/mocks/aws"
  override_during = plan
}

variable "network" {
  type = object({
    cidr         = string
    nat_gateways = number
  })
}

variables {
  name         = "mock"
  cidr         = var.network.cidr
  nat_gateways = var.network.nat_gateways
  records      = "arn:aws:s3:::mock-bucket/network"
  tags         = { Product = "payments-ledger", Environment = "mock" }
}

run "nothing_gets_a_public_address_by_itself" {
  command = plan
  module {
    source = "../../modules/aws-network"
  }

  assert {
    condition = !anytrue([
      for subnet in concat(values(aws_subnet.public), values(aws_subnet.private), values(aws_subnet.data)) : subnet.map_public_ip_on_launch
    ])
    error_message = "What is put in a subnet gets a public address."
  }

  assert {
    condition     = length(aws_eip.nat) == var.nat_gateways
    error_message = "There is a public address besides the ones of the way out."
  }
}

run "the_data_have_no_way_out" {
  command = plan
  module {
    source = "../../modules/aws-network"
  }

  assert {
    condition     = alltrue([for association in aws_route_table_association.data : association.route_table_id == aws_route_table.data.id])
    error_message = "A data subnet does not use the data's route table."
  }

  assert {
    condition = !contains(
      concat([aws_route.public.route_table_id], [for route in aws_route.private : route.route_table_id]), aws_route_table.data.id
    )
    error_message = "The data's route table has a route out of the VPC."
  }
}

run "the_nodes_go_out_and_nobody_comes_in" {
  command = plan
  module {
    source = "../../modules/aws-network"
  }

  assert {
    condition     = alltrue([for route in aws_route.private : route.gateway_id == null && contains([for nat in aws_nat_gateway.nat : nat.id], route.nat_gateway_id)])
    error_message = "The nodes' subnets are reached from the internet: their way out is not a NAT gateway."
  }

  assert {
    condition     = alltrue([for zone, nat in aws_nat_gateway.nat : nat.subnet_id == aws_subnet.public[zone].id])
    error_message = "A NAT gateway is not in a public subnet."
  }

  assert {
    condition     = var.nat_gateways == 1 || alltrue([for zone, route in aws_route.private : route.nat_gateway_id == aws_nat_gateway.nat[zone].id])
    error_message = "A zone goes out through another zone's NAT gateway though it has its own."
  }
}

run "every_connection_is_recorded" {
  command = plan
  module {
    source = "../../modules/aws-network"
  }

  assert {
    condition = (
      aws_flow_log.network.vpc_id == aws_vpc.network.id && aws_flow_log.network.traffic_type == "ALL"
      && aws_flow_log.network.log_destination == var.records
    )
    error_message = "The VPC's connections, or some of them, are not recorded."
  }
}

run "what_has_no_group_reaches_nothing" {
  command = plan
  module {
    source = "../../modules/aws-network"
  }

  assert {
    condition     = length(aws_default_security_group.closed.ingress) == 0 && length(aws_default_security_group.closed.egress) == 0
    error_message = "The VPC's default security group is open."
  }
}

run "every_zone_has_its_own_subnets" {
  command = plan
  module {
    source = "../../modules/aws-network"
  }

  assert {
    condition = alltrue([
      for subnets in [aws_subnet.public, aws_subnet.private, aws_subnet.data] :
      toset([for subnet in subnets : subnet.availability_zone]) == toset(var.zones) && length(subnets) == length(var.zones)
    ])
    error_message = "A zone lacks its public, its private or its data subnet."
  }

  assert {
    condition = length(distinct([
      for subnet in concat(values(aws_subnet.public), values(aws_subnet.private), values(aws_subnet.data)) : subnet.cidr_block
    ])) == 3 * length(var.zones)
    error_message = "Two subnets have the same addresses."
  }

  assert {
    condition     = toset(output.data_cidrs) == toset([for subnet in aws_subnet.data : subnet.cidr_block])
    error_message = "The addresses the pods may reach are not the data subnets'."
  }
}

run "one_zone_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-network"
  }
  variables {
    zones        = ["us-east-2a"]
    nat_gateways = 1
  }
  expect_failures = [var.zones]
}

run "a_way_out_for_some_zones_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-network"
  }
  variables {
    zones        = ["us-east-2a", "us-east-2b", "us-east-2c"]
    nat_gateways = 2
  }
  expect_failures = [var.nat_gateways]
}

run "public_addresses_for_the_network_are_refused" {
  command = plan
  module {
    source = "../../modules/aws-network"
  }
  variables {
    cidr = "8.8.0.0/16"
  }
  expect_failures = [var.cidr]
}
