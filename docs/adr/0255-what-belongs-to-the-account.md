# 255. What belongs to the account

[Español](../es/adr/0255-what-belongs-to-the-account.md)

- Status: accepted
- Date: 2026-12-06

## Context

An account of AWS holds more than one product, or will. Part of what keeps an environment safe is the account's: one for
all that is in it, decided once, and by other people than those who deploy a product.

## Considered options

1. The environment creates it all, the account's too: two products would fight over it, and deleting a demonstration
   would delete it.
2. A second environment in this repository, for the account.
3. The environment takes the account as it is, names what it expects, and leaves it out.

## Decision

Option 3. These are the account's, and the environment neither creates nor changes them:

| What | Why it is the account's |
| --- | --- |
| The organization, and the limits it sets to its accounts | it is above every product |
| People, their sign-in and its second factor, and the role that applies | people work on more than one product |
| The record of what everybody does through AWS's API (CloudTrail) | one for the whole account |
| The detectors of threats and of bad settings (GuardDuty, Security Hub, Config) | one of each for the whole account |
| The budget and its alarms | the bill is the account's |
| The quotas | shared by all that is in the account |
| The domain and its zone | it has more names than this one |
| The bucket of Terraform's state | it comes before the environment, and outlives it (ADR 249) |

## Consequences

- The environment asks for some of them by name: the account's number, the operators' roles, the zone of the domain and
  the bucket of the state. Terraform refuses to work in any other account.
- What the environment records is what its own resources do: the control plane with its audit, who connects to the
  database, every connection of the network and of the load balancer, and Kafka's log. Who read a secret or used a key is
  in the account's record, if it has one.
- A bill that grows is found by the account's alarm, if it has one: nothing in the environment grows by itself, but the
  use does.
- Before a first deployment a person has to have all of this ready
  ([deployment](../operations/cloud-deployment.md)).
