# 251. Two sizes, by their values alone

[Español](../es/adr/0251-two-sizes-by-their-values-alone.md)

- Status: accepted; amends [ADR 34](0034-the-simulated-rail.md)
- Date: 2026-12-06

## Context

A demonstration and a production do not cost the same. Two environments written apart would be two things to prove, and
the one that is cheap to try would say nothing of the other. The cheapest demonstration still has to show what it says
it shows: the whole product, with its changes of version, on the services the production size uses.

## Considered options

1. One size, the production's: too much for a demonstration.
2. Two environments, each with its code.
3. One code that asks which size it is, and decides.
4. One code that asks for each thing, and a file of values for each size.

## Decision

Option 4. Whatever costs money is a variable with a type, a description and a validation, and without a default; the two
files are `examples/small.tfvars` and `examples/production.tfvars`:

| | Small | Production |
| --- | --- | --- |
| Zones | 2 | 3 |
| NAT gateways | 1 | 3 |
| Nodes | 2 `t3.large` | 3 `m7i.large` |
| PostgreSQL | `db.t4g.small`, in one zone | `db.m9g.large`, in two |
| The database's copies | 7 days | 35 days |
| Kafka | 2 brokers `kafka.t3.small` | 3 brokers `kafka.m7g.large` |
| Replicas of each event, and how many have each write | 2, 1 | 3, 2 |
| The API, the worker and the panel | 1 of each | 3 of each |
| Logs | 7 days | 90 days |
| Protected | no | yes |

The small size is as small as it can be and still be honest: the fewest zones EKS, RDS and MSK admit, with the memory
for two versions at once, which a change of version needs.

Only `protected` changes what the code does, not just how much of it there is: nothing can be deleted by mistake, a
deleted secret or key can be recovered, and the database leaves a last copy. The code refuses a protected environment
without a database in two zones, a month of copies and three replicas of each event.

## Consequences

- Every test and every rule runs with the values of both (ADR 253), and so does the cost (ADR 254).
- In the small size, a zone that fails takes the demonstration with it. It is made to be created, shown and deleted.
- The production size is spread across three zones by design; nobody has exercised it.
- How many nodes there are is a value: nothing adds a machine, or a cost, by itself.
- Both sizes deploy the simulated rail and bank: they are the only ones there are.
