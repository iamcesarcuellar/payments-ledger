# 294. An evaluation releases only its own claim, and a busy organization is not a failing one

[Español](../es/adr/0294-an-evaluation-releases-only-its-own-claim.md)

- Status: accepted; amends [ADR 115](0115-invariants.md)
- Date: 2026-12-10

## Context

An evaluation of an organization's invariants claims the organization for a lease of five minutes
([ADR 115](0115-invariants.md)); another evaluation may take a claim whose lease ran out
([ADR 223](0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md)), and a process that stops releases
the claims of its own ([ADR 229](0229-a-stopping-process-releases-its-claims.md)). Two things did not hold:

- An evaluation that ended after its lease ran out, and after another evaluation took the organization, released the
  claim by the organization alone, so it released the other's. A third evaluation then ran beside the second.
- The worker's answer to `make invariants`, and the commands of the rehearsals and of chaos that read it, said only
  whether something was wrong: an organization still being evaluated elsewhere after the wait, which was not evaluated
  this time, read as a failing rule.

## Considered options

1. Release by the organization and the instant the claim was taken, and say apart, in the answer, that an organization
   could not be evaluated.
2. Give each claim an identifier of its own, kept in a new column.
3. Leave both, and read the logs when the command fails.

## Decision

Option 1. An evaluation releases the claim only while it is still its own: the one taken at its start. The process's
own record of the evaluations it runs keys each one by that instant too, so that a stopping process releases the claims it
holds and no other. The worker's answer gains `outcome`: `holds`, `busy` when no rule fails but an organization could not
be evaluated, or `fails`. `make invariants` ends with an error in both of the last two, with a message that tells them
apart; the rehearsals and the chaos commands ask again on `busy`, as they do for a rule not evaluable yet. The instant is
already in the table: no migration.

## Consequences

- An organization is evaluated by one evaluation at a time again, however late the last one ends.
- A run of `make invariants` that ends with an error says which: a rule that fails, or an organization that was busy.
- `LapsedClaimTest` takes a claim over after its lease, releases the first one late, and requires the second claim to stay.
