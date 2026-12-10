# The way in from outside (ADR 247): a network load balancer with an address in each public subnet, which takes HTTPS on
# port 443 from whoever is allowed, with a certificate AWS issues and renews for the environment's host, and nothing on
# any other port. It sends each connection, over TLS again, to the port of the nodes where the cluster's entrance listens
# (deploy/terraform/modules/entrance, the one the local cluster has), with the address of whoever connected, which the
# API's limits and its audit read (ADR 161). Every connection is recorded. The host is a record of a zone of Route 53 that
# exists before: the domain is the account's, not the product's.

terraform {
  required_providers {
    aws = {
      source = "hashicorp/aws"
    }
  }
}

variable "name" {
  description = "The environment's name in the account, and the load balancer's."
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{2,30}$", var.name))
    error_message = "The environment's name has from 3 to 31 lowercase letters, digits and hyphens, and starts with a letter."
  }
}

variable "host" {
  description = "The name people reach the panel and the API by."
  type        = string

  validation {
    condition     = can(regex("^([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}$", var.host))
    error_message = "The name is a host of a domain, in lowercase: ledger.example.com."
  }
}

variable "zone_id" {
  description = "The zone of Route 53 the name's record goes in, which exists before."
  type        = string

  validation {
    condition     = can(regex("^Z[A-Z0-9]{5,31}$", var.zone_id))
    error_message = "Name the zone of Route 53 by its id, which starts with Z."
  }
}

variable "clients" {
  description = "The addresses the panel and the API are reached from; 0.0.0.0/0 for everyone."
  type        = list(string)

  validation {
    condition     = length(var.clients) > 0 && alltrue([for cidr in var.clients : can(cidrhost(cidr, 0))])
    error_message = "Name the addresses the panel and the API are reached from, as blocks."
  }
}

variable "vpc_id" {
  description = "The VPC of the subnets."
  type        = string

  validation {
    condition     = startswith(var.vpc_id, "vpc-")
    error_message = "Name the VPC by its id."
  }
}

variable "subnets" {
  description = "The public subnets, one in each zone."
  type        = list(string)

  validation {
    condition     = length(var.subnets) >= 2
    error_message = "The load balancer is in two zones at least."
  }
}

variable "nodes" {
  description = "The cluster's nodes: their security group, the group of machines they are in, and the port of theirs the cluster's entrance listens on."
  type = object({
    security_group_id = string
    autoscaling_group = string
    port              = number
  })

  validation {
    condition     = var.nodes.port >= 30000 && var.nodes.port <= 32767
    error_message = "The port of a node is from 30000 to 32767."
  }
}

variable "records" {
  description = "Where the records of every connection go: the bucket, and a folder of it."
  type = object({
    bucket = string
    folder = string
  })

  validation {
    condition     = length(var.records.bucket) > 0 && length(var.records.folder) > 0
    error_message = "The entrance's connections are recorded: name the bucket and its folder."
  }
}

variable "protected" {
  description = "Whether the load balancer refuses to be deleted."
  type        = bool
  nullable    = false
}

variable "tags" {
  description = "The tags of every resource: the product's and the environment's at least."
  type        = map(string)

  validation {
    condition     = alltrue([for key in ["Product", "Environment"] : try(length(var.tags[key]), 0) > 0])
    error_message = "Every resource says its Product and its Environment."
  }
}

resource "aws_acm_certificate" "entrance" {
  domain_name       = var.host
  validation_method = "DNS"
  tags              = var.tags

  lifecycle {
    create_before_destroy = true
  }
}

# The record by which AWS knows, now and at each renewal, that the name is the account's.
resource "aws_route53_record" "certificate" {
  zone_id         = var.zone_id
  name            = one(aws_acm_certificate.entrance.domain_validation_options).resource_record_name
  type            = one(aws_acm_certificate.entrance.domain_validation_options).resource_record_type
  records         = [one(aws_acm_certificate.entrance.domain_validation_options).resource_record_value]
  ttl             = 300
  allow_overwrite = true
}

resource "aws_acm_certificate_validation" "entrance" {
  certificate_arn         = aws_acm_certificate.entrance.arn
  validation_record_fqdns = [aws_route53_record.certificate.fqdn]
}

resource "aws_security_group" "entrance" {
  name        = "${var.name}-entrance"
  description = "The load balancer, reached over HTTPS"
  vpc_id      = var.vpc_id
  tags        = merge(var.tags, { Name = "${var.name}-entrance" })
}

resource "aws_vpc_security_group_ingress_rule" "clients" {
  for_each = toset(var.clients)

  security_group_id = aws_security_group.entrance.id
  description       = "HTTPS from whoever is allowed"
  cidr_ipv4         = each.key
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
  tags              = var.tags
}

resource "aws_vpc_security_group_egress_rule" "nodes" {
  security_group_id            = aws_security_group.entrance.id
  description                  = "The entrance of the cluster, on the nodes"
  referenced_security_group_id = var.nodes.security_group_id
  ip_protocol                  = "tcp"
  from_port                    = var.nodes.port
  to_port                      = var.nodes.port
  tags                         = var.tags
}

resource "aws_vpc_security_group_ingress_rule" "nodes" {
  security_group_id            = var.nodes.security_group_id
  description                  = "The entrance of the cluster, from the load balancer"
  referenced_security_group_id = aws_security_group.entrance.id
  ip_protocol                  = "tcp"
  from_port                    = var.nodes.port
  to_port                      = var.nodes.port
  tags                         = var.tags
}

resource "aws_lb" "entrance" {
  name                       = var.name
  load_balancer_type         = "network"
  internal                   = false
  subnets                    = var.subnets
  security_groups            = [aws_security_group.entrance.id]
  enable_deletion_protection = var.protected
  tags                       = var.tags

  # Each of its addresses sends to the nodes of every zone: a node that is replaced takes no address with it.
  enable_cross_zone_load_balancing = true

  access_logs {
    enabled = true
    bucket  = var.records.bucket
    prefix  = var.records.folder
  }
}

# A node answers for itself: only the one with a pod of the entrance is sent anything.
resource "aws_lb_target_group" "entrance" {
  name               = var.name
  vpc_id             = var.vpc_id
  target_type        = "instance"
  protocol           = "TLS"
  port               = var.nodes.port
  preserve_client_ip = true
  tags               = var.tags

  # A node that leaves finishes what it had begun: the longest request may take a minute (the entrance's own limit).
  deregistration_delay = 60

  health_check {
    protocol            = "HTTPS"
    port                = "traffic-port"
    path                = "/healthz"
    matcher             = "200"
    interval            = 10
    timeout             = 5
    healthy_threshold   = 2
    unhealthy_threshold = 2
  }
}

resource "aws_autoscaling_attachment" "nodes" {
  autoscaling_group_name = var.nodes.autoscaling_group
  lb_target_group_arn    = aws_lb_target_group.entrance.arn
}

resource "aws_lb_listener" "entrance" {
  load_balancer_arn = aws_lb.entrance.arn
  protocol          = "TLS"
  port              = 443
  # TLS 1.3, or 1.2 with its strongest ciphers.
  ssl_policy      = "ELBSecurityPolicy-TLS13-1-2-Res-PQ-2025-09"
  certificate_arn = aws_acm_certificate_validation.entrance.certificate_arn
  tags            = var.tags

  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.entrance.arn
  }
}

resource "aws_route53_record" "entrance" {
  zone_id = var.zone_id
  name    = var.host
  type    = "A"

  alias {
    name                   = aws_lb.entrance.dns_name
    zone_id                = aws_lb.entrance.zone_id
    evaluate_target_health = false
  }
}

output "url" {
  description = "Where people reach the panel."
  value       = "https://${var.host}"
}

output "address" {
  description = "The load balancer's own name, which the environment's host points to."
  value       = aws_lb.entrance.dns_name
}
