# The cluster and its nodes (modules/aws-cluster), with each size's values: operated by the people named and from their
# addresses, encrypted, logged, and with no identity of AWS for the product's pods.

mock_provider "aws" {
  source          = "./tests/mocks/aws"
  override_during = plan
}

variable "cluster" {
  type = object({
    version = string
    nodes = object({
      type        = string
      count       = number
      disk_gib    = number
      cpu_credits = string
    })
  })
}

variables {
  name               = "mock"
  kubernetes_version = var.cluster.version
  nodes              = var.cluster.nodes
  vpc_id             = "vpc-00000000000000000"
  subnets            = ["subnet-00000000000000000", "subnet-00000000000000001"]
  key_arn            = "arn:aws:kms:us-east-2:000000000000:key/00000000-0000-0000-0000-000000000000"
  tags               = { Product = "payments-ledger", Environment = "mock" }
}

run "the_control_plane_is_open_to_its_operators_alone" {
  command = plan
  module {
    source = "../../modules/aws-cluster"
  }

  assert {
    condition = (
      toset(one(aws_eks_cluster.cluster.vpc_config).public_access_cidrs) == toset(var.operators.cidrs)
      && one(aws_eks_cluster.cluster.vpc_config).endpoint_private_access
    )
    error_message = "The control plane is reached from addresses that are not its operators', or the nodes reach it from outside."
  }

  assert {
    condition = (
      one(aws_eks_cluster.cluster.access_config).authentication_mode == "API"
      && one(aws_eks_cluster.cluster.access_config).bootstrap_cluster_creator_admin_permissions == false
    )
    error_message = "Somebody who is not named operates the cluster: whoever created it, or whoever its own settings let in."
  }

  assert {
    condition = (
      toset([for entry in aws_eks_access_entry.operators : entry.principal_arn]) == toset(var.operators.roles)
      && toset([for association in aws_eks_access_policy_association.operators : association.principal_arn]) == toset(var.operators.roles)
    )
    error_message = "The cluster is not operated by the roles named, and by no other."
  }
}

run "the_cluster_is_encrypted" {
  command = plan
  module {
    source = "../../modules/aws-cluster"
  }

  assert {
    condition = (
      toset(one(aws_eks_cluster.cluster.encryption_config).resources) == toset(["secrets"])
      && one(one(aws_eks_cluster.cluster.encryption_config).provider).key_arn == var.key_arn
    )
    error_message = "The cluster's Secrets are not encrypted with the key it was given."
  }

  assert {
    condition     = alltrue([for disk in aws_launch_template.nodes.block_device_mappings : tobool(one(disk.ebs).encrypted)])
    error_message = "The nodes' disks are not encrypted."
  }
}

run "everything_the_control_plane_does_is_logged" {
  command = plan
  module {
    source = "../../modules/aws-cluster"
  }

  assert {
    condition     = toset(aws_eks_cluster.cluster.enabled_cluster_log_types) == toset(["api", "audit", "authenticator", "controllerManager", "scheduler"])
    error_message = "Something the control plane does is not logged."
  }
}

run "no_pod_takes_the_nodes_identity" {
  command = plan
  module {
    source = "../../modules/aws-cluster"
  }

  assert {
    condition = (
      one(aws_launch_template.nodes.metadata_options).http_tokens == "required"
      && one(aws_launch_template.nodes.metadata_options).http_put_response_hop_limit == 1
    )
    error_message = "A pod could ask its node for the node's identity."
  }

  assert {
    condition = toset([for attachment in aws_iam_role_policy_attachment.nodes : attachment.policy_arn]) == toset([
      "arn:aws:iam::aws:policy/AmazonEKSWorkerNodePolicy", "arn:aws:iam::aws:policy/AmazonEC2ContainerRegistryPullOnly",
    ])
    error_message = "The nodes may do more than join the cluster and pull its images, or less."
  }

  assert {
    condition = alltrue([
      for statement in jsondecode(aws_iam_role.network.assume_role_policy).Statement :
      statement.Principal == { Service = "pods.eks.amazonaws.com" } && statement.Condition.ArnEquals["aws:SourceArn"] == aws_eks_cluster.cluster.arn
    ])
    error_message = "The network plugin's identity could be taken from another cluster."
  }

  assert {
    condition     = one(aws_eks_addon.network.pod_identity_association).service_account == "aws-node"
    error_message = "The network plugin's identity is another pod's."
  }
}

run "the_network_policies_are_enforced" {
  command = plan
  module {
    source = "../../modules/aws-cluster"
  }

  assert {
    condition     = aws_eks_addon.network.addon_name == "vpc-cni" && jsondecode(aws_eks_addon.network.configuration_values).enableNetworkPolicy == "true"
    error_message = "The chart's network policies would be written and not enforced."
  }
}

run "nothing_grows_by_itself" {
  command = plan
  module {
    source = "../../modules/aws-cluster"
  }

  assert {
    condition = (
      one(aws_eks_node_group.nodes.scaling_config).min_size == var.nodes.count
      && one(aws_eks_node_group.nodes.scaling_config).desired_size == var.nodes.count
      && one(aws_eks_node_group.nodes.scaling_config).max_size == var.nodes.count
    )
    error_message = "A node, and its cost, could be added by itself."
  }

  assert {
    condition     = one(aws_eks_cluster.cluster.upgrade_policy).support_type == "STANDARD"
    error_message = "The cluster could enter the extended support, which costs six times as much."
  }
}

run "a_protected_cluster_is_not_deleted_by_mistake" {
  command = plan
  module {
    source = "../../modules/aws-cluster"
  }

  assert {
    condition     = aws_eks_cluster.cluster.deletion_protection == var.protected
    error_message = "A protected cluster can be deleted, or one that is not cannot."
  }
}

run "a_control_plane_open_to_everyone_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-cluster"
  }
  variables {
    operators = { roles = ["arn:aws:iam::000000000000:role/operator"], cidrs = ["0.0.0.0/0"] }
  }
  expect_failures = [var.operators]
}

run "a_cluster_nobody_operates_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-cluster"
  }
  variables {
    operators = { roles = [], cidrs = ["203.0.113.0/24"] }
  }
  expect_failures = [var.operators]
}

run "a_machine_the_images_do_not_run_on_is_refused" {
  command = plan
  module {
    source = "../../modules/aws-cluster"
  }
  variables {
    nodes = { type = "m7g.large", count = 3, disk_gib = 50, cpu_credits = null }
  }
  expect_failures = [var.nodes]
}

run "a_shared_processor_says_what_it_may_cost" {
  command = plan
  module {
    source = "../../modules/aws-cluster"
  }
  variables {
    nodes = { type = "t3.large", count = 2, disk_gib = 20, cpu_credits = null }
  }
  expect_failures = [var.nodes]
}
