# 247. The way in is a network load balancer

[Español](../es/adr/0247-the-way-in-is-a-network-load-balancer.md)

- Status: accepted; amends [ADR 34](0034-the-simulated-rail.md), [ADR 47](0047-panel-and-simulator.md) and
  [ADR 201](0201-an-https-entrance-of-the-environments-own.md)
- Date: 2026-12-06

## Context

On the local cluster the entrance is a web server in the cluster, on a port of the node, with a certificate of the
environment's own (ADR 201). In a cloud it needs a public name, a certificate that a browser trusts and renews by itself,
and something that knows which nodes are there. The API counts requests by the address they come from (ADR 161), so that
address must arrive.

## Considered options

1. An application load balancer, which understands HTTP and admits AWS's web firewall: what the entrance does would be
   written again, in its rules, or done twice.
2. The load balancer that Kubernetes asks AWS for by itself: outside Terraform, which would neither know it nor delete
   it.
3. A network load balancer in Terraform, with the certificate, in front of the local cluster's own entrance.

## Decision

Option 3.

- **TLS from the browser to the load balancer**, 1.3, or 1.2 with its strongest ciphers, with a certificate that AWS
  issues and renews once a record in the domain's zone proves whose the name is.
- **TLS again from the load balancer to the entrance**, with a certificate the environment signs for itself: the load
  balancer checks no name there, so it protects from whoever listens and not from an impostor inside the network.
- **The entrance** is the local cluster's module, with a pod on each node; the load balancer sends only to the nodes
  whose pod answers, and keeps the address of whoever calls.
- **Who may come in** is a list of addresses, `clients`, with no default. Port 443 and no other.
- **Every connection** is recorded in the bucket of the logs.

## Consequences

- No web firewall: a network load balancer admits none. The API's own limits are what there is (ADR 161).
- Past the entrance, the requests go to the panel and the API over plain HTTP inside the network, as on the local
  cluster.
- The panel forwards the simulator's own API, which asks nobody who they are: it is a tool for demonstrations. Whoever
  can open the panel can use it, and anybody who can open it can register (ADR 156). Both are reasons for `clients` to
  name a few addresses and not everybody's.
- The name's zone in Route 53 must exist: the domain is the account's (ADR 255).
