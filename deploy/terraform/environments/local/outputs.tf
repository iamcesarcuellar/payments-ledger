output "panel" {
  description = "The panel, through the entrance (the browser warns about the certificate: docs/operations/cluster.md)."
  value       = "https://${local.host}:${local.port}"
}

output "api" {
  description = "The API, through the same entrance."
  value       = "https://${local.host}:${local.port}/api/v1"
}

output "authority" {
  description = "The certificate of the environment's own authority, which signed the entrance's."
  value       = local_file.authority.filename
}

output "namespace" {
  value = kubernetes_namespace_v1.environment.metadata[0].name
}

output "kubeconfig" {
  value = module.cluster.kubeconfig
}

output "context" {
  value = module.cluster.context
}

output "release" {
  value = module.product.name
}

output "images_tag" {
  value = module.images.tag
}

output "analysis" {
  description = "The windows of the analyses of the changes of version the cluster was brought up with (ADR 228): a change keeps them."
  value       = var.analysis
}

output "grafana" {
  description = "The port-forward to Grafana on http://127.0.0.1:8703, as on compose, while the observability container is up; null when off."
  value = one([
    for observability in module.observability : join(" ", [
      "kubectl --kubeconfig ${module.cluster.kubeconfig} --context ${module.cluster.context}",
      "--namespace ${observability.namespace} port-forward --address 127.0.0.1 service/${observability.service} 8703:3000",
    ])
  ])
}
