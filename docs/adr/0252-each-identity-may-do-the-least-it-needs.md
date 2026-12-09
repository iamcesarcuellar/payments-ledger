# 252. Each identity may do the least it needs

[Español](../es/adr/0252-each-identity-may-do-the-least-it-needs.md)

- Status: accepted
- Date: 2026-12-06

## Context

In AWS whoever takes an identity takes what it may do: a pod that reached a machine's role with a wildcard in it would
hold the account. The product's services already have a role each in the database, which owns nothing (ADR 176), and no
right in the cluster.

## Considered options

1. Roles with AWS's broad policies: the quickest to write.
2. A role for each of the product's services, to use Secrets Manager or Kafka with.
3. No identity for the product's services, which use nothing of AWS's by its API, and the least for the rest.

## Decision

Option 3.

| Who | What it may do |
| --- | --- |
| The product's pods | nothing: they have no identity, and a machine gives its own only one hop away, where no pod is |
| The nodes | join the cluster, and pull images |
| The pods' network plugin | give the pods their addresses, with an identity of its own |
| The cluster's control plane | what EKS asks for |
| MSK | read the secrets of Kafka's two users, named one by one |
| The services that deliver logs | use the logs' key, and write in a folder of the bucket, for this account alone |
| The operators | administer the cluster, with the roles of the account that `operators.roles` names; having created it gives nobody anything |

No statement written here has a wildcard, and no identity is a user with a key that never ends. A rule reads the whole
plan and refuses both, and any policy of AWS's that is not among the five this environment takes (ADR 253).

## Consequences

- Those five policies are AWS's: they have wildcards of their own, and AWS may change them.
- Keys answer to the account: which of its people may use or delete one is its identities' to say.
- Whoever applies may do nearly everything: create roles, networks and databases. That role is the account's, and is not
  written here (ADR 255).
- The network plugin runs on the machine's own network, so it could take the machine's identity too.
