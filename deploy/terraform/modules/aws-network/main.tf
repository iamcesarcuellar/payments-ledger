# The environment's network (ADR 242): a VPC with three subnets in each zone. The public ones hold the load balancer's
# addresses and the way out, and nothing else; the private ones hold the cluster's nodes and pods, which reach the
# internet through a NAT gateway and are reached by no one from it; the data ones hold the database and Kafka, with no
# route out of the VPC at all. Nothing gets a public address by itself. Every connection is recorded. The images' layers,
# which the registry keeps in S3, come through an endpoint of the VPC's own, which costs nothing, not through the NAT.

terraform {
  required_providers {
    aws = {
      source = "hashicorp/aws"
    }
  }
}

variable "name" {
  description = "The environment's name in the account."
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{2,30}$", var.name))
    error_message = "The environment's name has from 3 to 31 lowercase letters, digits and hyphens, and starts with a letter."
  }
}

variable "region" {
  description = "The region of the zones."
  type        = string

  validation {
    condition     = can(regex("^[a-z]{2}-[a-z]+-[0-9]$", var.region))
    error_message = "A region is written as us-east-2."
  }
}

variable "cidr" {
  description = "The VPC's addresses: a private block of 65,536 (a /16), from which each subnet takes its own."
  type        = string

  validation {
    condition     = can(regex("^10\\.[0-9]{1,3}\\.0\\.0/16$", var.cidr)) && can(cidrhost(var.cidr, 0))
    error_message = "The VPC's addresses are a block of 10.0.0.0/8 that ends in .0.0/16."
  }
}

variable "zones" {
  description = "The zones the environment is spread across, two or three."
  type        = list(string)

  validation {
    condition     = contains([2, 3], length(distinct(var.zones))) && length(distinct(var.zones)) == length(var.zones)
    error_message = "The environment is spread across two or three zones, each named once."
  }
}

variable "nat_gateways" {
  description = "How many NAT gateways the nodes reach the internet through: one for every zone, or one for each."
  type        = number

  validation {
    condition     = var.nat_gateways == 1 || var.nat_gateways == length(var.zones)
    error_message = "The way out is one NAT gateway for every zone, or one for each."
  }
}

variable "records" {
  description = "Where the records of every connection go: a folder of a bucket, by its ARN."
  type        = string

  validation {
    condition     = startswith(var.records, "arn:aws:s3:::")
    error_message = "The connections are recorded in a bucket."
  }
}

variable "tags" {
  description = "The tags of every resource: the product's and the environment's at least."
  type        = map(string)

  validation {
    condition     = alltrue([for key in ["Product", "Environment"] : try(length(var.tags[key]), 0) > 0])
    error_message = "Every resource says its Product and its Environment."
  }
}

locals {
  # 10.x.0.0/24 and so on for the public subnets, 10.x.8.0/24 and so on for the data's, and 4,096 addresses each for the
  # private ones (10.x.16.0/20 and so on): every pod has an address of the VPC.
  public  = { for index, zone in var.zones : zone => cidrsubnet(var.cidr, 8, index) }
  data    = { for index, zone in var.zones : zone => cidrsubnet(var.cidr, 8, 8 + index) }
  private = { for index, zone in var.zones : zone => cidrsubnet(var.cidr, 4, 1 + index) }

  # The zones that hold a NAT gateway, and the one each zone's nodes go out through.
  nat     = slice(var.zones, 0, var.nat_gateways)
  way_out = { for index, zone in var.zones : zone => local.nat[index % var.nat_gateways] }
}

resource "aws_vpc" "network" {
  cidr_block           = var.cidr
  enable_dns_support   = true
  enable_dns_hostnames = true
  tags                 = merge(var.tags, { Name = var.name })
}

# The group a resource with no group of its own would fall into: no rule, so nothing in and nothing out.
resource "aws_default_security_group" "closed" {
  vpc_id  = aws_vpc.network.id
  ingress = []
  egress  = []
  tags    = merge(var.tags, { Name = "${var.name}-default-closed" })
}

resource "aws_flow_log" "network" {
  vpc_id                   = aws_vpc.network.id
  traffic_type             = "ALL"
  log_destination_type     = "s3"
  log_destination          = var.records
  max_aggregation_interval = 600
  tags                     = merge(var.tags, { Name = var.name })
}

resource "aws_subnet" "public" {
  for_each = local.public

  vpc_id                  = aws_vpc.network.id
  availability_zone       = each.key
  cidr_block              = each.value
  map_public_ip_on_launch = false
  tags                    = merge(var.tags, { Name = "${var.name}-public-${each.key}" })
}

resource "aws_subnet" "private" {
  for_each = local.private

  vpc_id                  = aws_vpc.network.id
  availability_zone       = each.key
  cidr_block              = each.value
  map_public_ip_on_launch = false
  tags                    = merge(var.tags, { Name = "${var.name}-private-${each.key}" })
}

resource "aws_subnet" "data" {
  for_each = local.data

  vpc_id                  = aws_vpc.network.id
  availability_zone       = each.key
  cidr_block              = each.value
  map_public_ip_on_launch = false
  tags                    = merge(var.tags, { Name = "${var.name}-data-${each.key}" })
}

resource "aws_internet_gateway" "network" {
  vpc_id = aws_vpc.network.id
  tags   = merge(var.tags, { Name = var.name })
}

resource "aws_eip" "nat" {
  for_each = toset(local.nat)

  domain = "vpc"
  tags   = merge(var.tags, { Name = "${var.name}-nat-${each.key}" })
}

resource "aws_nat_gateway" "nat" {
  for_each = toset(local.nat)

  allocation_id = aws_eip.nat[each.key].id
  subnet_id     = aws_subnet.public[each.key].id
  tags          = merge(var.tags, { Name = "${var.name}-${each.key}" })
  depends_on    = [aws_internet_gateway.network]
}

resource "aws_route_table" "public" {
  vpc_id = aws_vpc.network.id
  tags   = merge(var.tags, { Name = "${var.name}-public" })
}

resource "aws_route" "public" {
  route_table_id         = aws_route_table.public.id
  destination_cidr_block = "0.0.0.0/0"
  gateway_id             = aws_internet_gateway.network.id
}

resource "aws_route_table_association" "public" {
  for_each = aws_subnet.public

  route_table_id = aws_route_table.public.id
  subnet_id      = each.value.id
}

resource "aws_route_table" "private" {
  for_each = local.private

  vpc_id = aws_vpc.network.id
  tags   = merge(var.tags, { Name = "${var.name}-private-${each.key}" })
}

resource "aws_route" "private" {
  for_each = local.way_out

  route_table_id         = aws_route_table.private[each.key].id
  destination_cidr_block = "0.0.0.0/0"
  nat_gateway_id         = aws_nat_gateway.nat[each.value].id
}

resource "aws_route_table_association" "private" {
  for_each = aws_subnet.private

  route_table_id = aws_route_table.private[each.key].id
  subnet_id      = each.value.id
}

# The data's route table has no route of its own: only the VPC's, which every table has.
resource "aws_route_table" "data" {
  vpc_id = aws_vpc.network.id
  tags   = merge(var.tags, { Name = "${var.name}-data" })
}

resource "aws_route_table_association" "data" {
  for_each = aws_subnet.data

  route_table_id = aws_route_table.data.id
  subnet_id      = each.value.id
}

resource "aws_vpc_endpoint" "storage" {
  vpc_id            = aws_vpc.network.id
  service_name      = "com.amazonaws.${var.region}.s3"
  vpc_endpoint_type = "Gateway"
  route_table_ids   = [for table in aws_route_table.private : table.id]
  tags              = merge(var.tags, { Name = "${var.name}-s3" })
}

output "vpc_id" {
  description = "The VPC."
  value       = aws_vpc.network.id
}

output "public_subnets" {
  description = "The public subnets, by zone: the load balancer's."
  value       = { for zone, subnet in aws_subnet.public : zone => subnet.id }
}

output "private_subnets" {
  description = "The private subnets, by zone: the nodes' and the pods'."
  value       = { for zone, subnet in aws_subnet.private : zone => subnet.id }
}

output "data_subnets" {
  description = "The data subnets, by zone: the database's and Kafka's."
  value       = { for zone, subnet in aws_subnet.data : zone => subnet.id }
}

output "data_cidrs" {
  description = "The addresses of the data subnets, for the rules of who reaches the database and Kafka."
  value       = values(local.data)
}
