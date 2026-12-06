# The plan of the whole environment, with each size's values: what would be created, resource by resource. The rules that
# hold for all of it (deploy/cloud/rules.mjs) and the account of what it would cost (deploy/cloud/cost.mjs) read it.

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

# A name for each security group, so that the rules can tell who reaches whom.
override_resource {
  target          = module.entrance.aws_security_group.entrance
  override_during = plan
  values          = { id = "sg-entrance" }
}

override_resource {
  target          = module.cluster.aws_security_group.nodes
  override_during = plan
  values          = { id = "sg-nodes" }
}

override_resource {
  target          = module.database.aws_security_group.database
  override_during = plan
  values          = { id = "sg-database" }
}

override_resource {
  target          = module.kafka.aws_security_group.kafka
  override_during = plan
  values          = { id = "sg-kafka" }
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

run "everything_that_would_be_created" {
  command = plan

  assert {
    condition     = length(module.workloads) == 1
    error_message = "The plan is not the whole environment's."
  }
}
