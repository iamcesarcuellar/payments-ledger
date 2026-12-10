# What whoever deploys reads (docs/operations/cloud-deployment.md), and what the chart receives.

output "url" {
  description = "Where people reach the panel; the API is under its /api/v1."
  value       = module.entrance.url
}

output "load_balancer" {
  description = "The load balancer's own name, which the environment's host points to."
  value       = module.entrance.address
}

output "cluster" {
  description = "The cluster's name, for the operators' kubeconfig."
  value       = module.cluster.name
}

output "repositories" {
  description = "Where each image goes before a release names it, with its tag."
  value       = { for image, repository in module.registry.repositories : image => "${local.registry}/${repository}" }
}

output "kafka_brokers" {
  description = "Where Kafka's brokers are, for the rules of who may do what."
  value       = module.kafka.brokers
}

output "chart_values" {
  description = "The values the chart receives; null before the first release."
  value       = one(module.workloads[*].chart_values)
}

output "chart_objects" {
  description = "The Secrets and the ConfigMaps the chart finds in its namespace, each with its keys; null before the first release."
  value       = one(module.workloads[*].chart_objects)
}
