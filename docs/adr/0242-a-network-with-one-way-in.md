# 242. A network with one way in

[Español](../es/adr/0242-a-network-with-one-way-in.md)

- Status: accepted
- Date: 2026-12-06

## Context

The services talk to the database, to Kafka and to each other; people reach the panel and the API; the worker delivers
webhooks to addresses on the internet, and the nodes ask AWS for their images. Nothing else has to be reachable. On the
local cluster the network policies say who talks to whom (ADR 202); in a cloud the network itself says it too.

## Considered options

1. Everything in public subnets, closed by security groups: no NAT gateway to pay for, and every machine one mistaken
   rule away from the internet.
2. Nodes and data in private subnets, with NAT gateways as the way out.
3. Private subnets with no way out, and a private endpoint for each service of AWS: the webhooks need a way out anyway.

## Decision

Option 2, with the data apart. A VPC, and in each zone three subnets:

| Subnet | Who is there | Its way out |
| --- | --- | --- |
| Public | the load balancer and the NAT gateway | the internet gateway |
| Private | the nodes, and the pods, which have addresses of the VPC | the NAT gateway |
| Data | the database and Kafka | none |

Nothing but the load balancer and the NAT gateways has a public address. The security groups leave these ways, over TCP,
and a test reads them in the plan and refuses any other (ADR 253); EKS adds its own between the nodes and the control
plane, and out of the nodes:

| From | To | Port |
| --- | --- | ---: |
| the addresses allowed (`clients`) | the load balancer | 443 |
| the load balancer | the cluster's entrance, on the nodes | 30704 |
| the nodes | the database | 5432 |
| the nodes | Kafka | 9096 |

Every connection of the network is recorded, accepted or not; the group a resource with no group would fall into is
closed; and what the nodes fetch from S3, where the images' layers are, does not pay the NAT gateway.

## Consequences

- To the database and Kafka all the pods of a node are one, the node: which of them may open a connection is the chart's
  network policies' to say, which EKS's network plugin would enforce. They are proven on the local cluster, by another
  plugin, and not here.
- The small size has one NAT gateway: if its zone fails, no node has a way out. The production size has one in each.
- The webhooks leave from the NAT gateways' addresses, which do not change: a receiver can allow them by address.
- The cluster's control plane is reached from inside, and from the operators' addresses (`operators.cidrs`).
