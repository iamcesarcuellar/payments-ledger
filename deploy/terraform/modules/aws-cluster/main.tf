# The managed Kubernetes cluster (ADR 240) and its nodes, in the private subnets. Its control plane is reached from the
# VPC, and from outside it only at the addresses of the people who operate it; each enters with a role of the account
# that is named here, and nobody by having created it. What it keeps of the Secrets is encrypted with the key it is given,
# and everything its control plane does is logged.
#
# The identities (ADR 252): the cluster's and the nodes' roles have the policies of AWS that the service asks for, and the
# pods' network plugin one of its own, so that the nodes' role cannot change the network. The product's pods call no
# service of AWS and have no identity there: they cannot even ask the machine they run on for the node's.

terraform {
  required_providers {
    aws = {
      source = "hashicorp/aws"
    }
  }
}

variable "name" {
  description = "The environment's name in the account, and the cluster's."
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{2,30}$", var.name))
    error_message = "The environment's name has from 3 to 31 lowercase letters, digits and hyphens, and starts with a letter."
  }
}

variable "kubernetes_version" {
  description = "The cluster's version of Kubernetes."
  type        = string

  validation {
    condition     = can(regex("^1\\.[0-9]{2}$", var.kubernetes_version))
    error_message = "A version of Kubernetes is written as 1.37."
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
  description = "The private subnets the nodes and the control plane's own addresses are in, in two zones at least."
  type        = list(string)

  validation {
    condition     = length(var.subnets) >= 2
    error_message = "The cluster needs subnets in two zones at least."
  }
}

variable "nodes" {
  description = "The nodes: the type of machine, how many, the disk of each in GiB, and, for a machine whose processor is shared, whether it may use more than its share, which is billed (unlimited) or not (standard); null for the others."
  type = object({
    type        = string
    count       = number
    disk_gib    = number
    cpu_credits = string
  })

  validation {
    condition     = can(regex("^[a-z0-9-]+\\.[a-z0-9]+$", var.nodes.type)) && !can(regex("^[a-z]+[0-9]+g", var.nodes.type))
    error_message = "The nodes are machines of x86-64, as the images are."
  }

  validation {
    condition     = var.nodes.count >= 2 && floor(var.nodes.count) == var.nodes.count
    error_message = "The cluster has two nodes at least, in two zones."
  }

  validation {
    condition     = var.nodes.disk_gib >= 20 && var.nodes.disk_gib <= 500
    error_message = "A node's disk has from 20 to 500 GiB."
  }

  validation {
    condition     = startswith(var.nodes.type, "t") ? contains(["standard", "unlimited"], coalesce(var.nodes.cpu_credits, "none")) : var.nodes.cpu_credits == null
    error_message = "Say whether a machine whose processor is shared (a t type) may use more than its share: cpu_credits is standard or unlimited for those, and null for the others."
  }
}

variable "operators" {
  description = "Who operates the cluster: the roles of the account that administer it, whoever runs Terraform among them, and the addresses they reach its control plane from."
  type = object({
    roles = list(string)
    cidrs = list(string)
  })

  validation {
    condition     = length(var.operators.roles) > 0 && alltrue([for role in var.operators.roles : can(regex("^arn:aws:iam::[0-9]{12}:role/", role))])
    error_message = "Name the roles that operate the cluster by their ARNs: with none, nobody could."
  }

  validation {
    condition = length(var.operators.cidrs) > 0 && alltrue([
      for cidr in var.operators.cidrs : can(cidrhost(cidr, 0)) && try(tonumber(split("/", cidr)[1]) >= 16, false)
    ])
    error_message = "Name the addresses the cluster is operated from, in blocks of 65,536 (a /16) at most: the control plane is never open to the whole internet."
  }
}

variable "key_arn" {
  description = "The key that encrypts what the cluster keeps of its Secrets."
  type        = string

  validation {
    condition     = startswith(var.key_arn, "arn:aws:kms:")
    error_message = "The cluster's Secrets are encrypted with a key of AWS KMS."
  }
}

variable "protected" {
  description = "Whether the cluster refuses to be deleted."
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

resource "aws_iam_role" "cluster" {
  name        = "${var.name}-cluster"
  description = "The control plane of the cluster ${var.name}"
  tags        = var.tags

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "eks.amazonaws.com" }
      Action    = "sts:AssumeRole"
    }]
  })
}

resource "aws_iam_role_policy_attachment" "cluster" {
  role       = aws_iam_role.cluster.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonEKSClusterPolicy"
}

# Whoever creates the cluster grants it the use of the key of its Secrets: its role needs no permission on it.
resource "aws_eks_cluster" "cluster" {
  name                          = var.name
  role_arn                      = aws_iam_role.cluster.arn
  version                       = var.kubernetes_version
  bootstrap_self_managed_addons = false
  deletion_protection           = var.protected
  enabled_cluster_log_types     = ["api", "audit", "authenticator", "controllerManager", "scheduler"]
  tags                          = var.tags

  vpc_config {
    subnet_ids              = var.subnets
    endpoint_private_access = true
    endpoint_public_access  = true
    public_access_cidrs     = var.operators.cidrs
  }

  access_config {
    authentication_mode                         = "API"
    bootstrap_cluster_creator_admin_permissions = false
  }

  encryption_config {
    resources = ["secrets"]
    provider {
      key_arn = var.key_arn
    }
  }

  # When its version leaves the standard support, AWS upgrades the cluster; it never enters the extended one, which
  # costs six times as much.
  upgrade_policy {
    support_type = "STANDARD"
  }

  depends_on = [aws_iam_role_policy_attachment.cluster]
}

resource "aws_eks_access_entry" "operators" {
  for_each = toset(var.operators.roles)

  cluster_name  = aws_eks_cluster.cluster.name
  principal_arn = each.key
  type          = "STANDARD"
  tags          = var.tags
}

resource "aws_eks_access_policy_association" "operators" {
  for_each = aws_eks_access_entry.operators

  cluster_name  = aws_eks_cluster.cluster.name
  principal_arn = each.value.principal_arn
  policy_arn    = "arn:aws:eks::aws:cluster-access-policy/AmazonEKSClusterAdminPolicy"

  access_scope {
    type = "cluster"
  }
}

resource "aws_iam_role" "nodes" {
  name        = "${var.name}-nodes"
  description = "The nodes of the cluster ${var.name}"
  tags        = var.tags

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "ec2.amazonaws.com" }
      Action    = "sts:AssumeRole"
    }]
  })
}

# The nodes join the cluster and pull its images.
resource "aws_iam_role_policy_attachment" "nodes" {
  for_each = toset(["AmazonEKSWorkerNodePolicy", "AmazonEC2ContainerRegistryPullOnly"])

  role       = aws_iam_role.nodes.name
  policy_arn = "arn:aws:iam::aws:policy/${each.key}"
}

# The pods' network plugin, the only pod with an identity in AWS: it gives the pods their addresses of the VPC.
resource "aws_iam_role" "network" {
  name        = "${var.name}-network"
  description = "The pods' network plugin of the cluster ${var.name}"
  tags        = var.tags

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "pods.eks.amazonaws.com" }
      Action    = ["sts:AssumeRole", "sts:TagSession"]
      Condition = {
        StringEquals = { "aws:SourceAccount" = split(":", aws_eks_cluster.cluster.arn)[4] }
        ArnEquals    = { "aws:SourceArn" = aws_eks_cluster.cluster.arn }
      }
    }]
  })
}

resource "aws_iam_role_policy_attachment" "network" {
  role       = aws_iam_role.network.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonEKS_CNI_Policy"
}

# Every network policy of the chart is enforced by the plugin (ADR 202 on the local cluster).
resource "aws_eks_addon" "network" {
  cluster_name         = aws_eks_cluster.cluster.name
  addon_name           = "vpc-cni"
  configuration_values = jsonencode({ enableNetworkPolicy = "true" })
  tags                 = var.tags

  pod_identity_association {
    role_arn        = aws_iam_role.network.arn
    service_account = "aws-node"
  }

  depends_on = [aws_iam_role_policy_attachment.network, aws_eks_addon.before_nodes]
}

resource "aws_eks_addon" "before_nodes" {
  for_each = toset(["eks-pod-identity-agent", "kube-proxy"])

  cluster_name = aws_eks_cluster.cluster.name
  addon_name   = each.key
  tags         = var.tags
}

# The cluster's DNS runs on the nodes.
resource "aws_eks_addon" "dns" {
  cluster_name = aws_eks_cluster.cluster.name
  addon_name   = "coredns"
  tags         = var.tags
  depends_on   = [aws_eks_node_group.nodes]
}

# The group that tells the nodes from everything else in the VPC: the database's and Kafka's groups admit it, and the
# load balancer's reaches it. It opens nothing by itself.
resource "aws_security_group" "nodes" {
  name        = "${var.name}-nodes"
  description = "The nodes of the cluster"
  vpc_id      = var.vpc_id
  tags        = merge(var.tags, { Name = "${var.name}-nodes" })
}

resource "aws_launch_template" "nodes" {
  name                   = "${var.name}-nodes"
  update_default_version = true
  # EKS adds no group of its own when a template names one: the cluster's, through which the nodes and the control plane
  # talk, is named too.
  vpc_security_group_ids = [aws_eks_cluster.cluster.vpc_config[0].cluster_security_group_id, aws_security_group.nodes.id]
  tags                   = var.tags

  block_device_mappings {
    device_name = "/dev/xvda"
    ebs {
      volume_type           = "gp3"
      volume_size           = var.nodes.disk_gib
      encrypted             = true
      delete_on_termination = true
    }
  }

  # A machine answers about itself, and gives its role's credentials, only to its own processes with a token of a
  # session, one hop away: no pod is that near, but the network plugin, which is on the machine's own network.
  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }

  dynamic "credit_specification" {
    for_each = var.nodes.cpu_credits == null ? [] : [var.nodes.cpu_credits]
    content {
      cpu_credits = credit_specification.value
    }
  }

  dynamic "tag_specifications" {
    for_each = ["instance", "volume", "network-interface"]
    content {
      resource_type = tag_specifications.value
      tags          = merge(var.tags, { Name = "${var.name}-node" })
    }
  }
}

resource "aws_eks_node_group" "nodes" {
  cluster_name    = aws_eks_cluster.cluster.name
  node_group_name = "${var.name}-nodes"
  node_role_arn   = aws_iam_role.nodes.arn
  subnet_ids      = var.subnets
  version         = var.kubernetes_version
  ami_type        = "AL2023_x86_64_STANDARD"
  capacity_type   = "ON_DEMAND"
  instance_types  = [var.nodes.type]
  tags            = var.tags

  # As many as it is told, always: nothing adds a machine, or a cost, by itself.
  scaling_config {
    min_size     = var.nodes.count
    desired_size = var.nodes.count
    max_size     = var.nodes.count
  }

  update_config {
    max_unavailable = 1
  }

  launch_template {
    id      = aws_launch_template.nodes.id
    version = aws_launch_template.nodes.latest_version
  }

  depends_on = [aws_iam_role_policy_attachment.nodes, aws_eks_addon.network]
}

output "name" {
  description = "The cluster's name."
  value       = aws_eks_cluster.cluster.name
}

output "endpoint" {
  description = "The address of the cluster's control plane."
  value       = aws_eks_cluster.cluster.endpoint
}

output "certificate_authority" {
  description = "The authority that signs the control plane's certificate (PEM)."
  value       = base64decode(aws_eks_cluster.cluster.certificate_authority[0].data)
}

output "nodes_security_group_id" {
  description = "The group of the nodes."
  value       = aws_security_group.nodes.id
}

output "nodes_autoscaling_group" {
  description = "The group of machines EKS keeps the nodes in, which the load balancer sends to."
  value       = aws_eks_node_group.nodes.resources[0].autoscaling_groups[0].name
}
