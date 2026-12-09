# 121. What the invariants detect, and what they do not

[Español](../es/adr/0121-what-the-invariants-detect.md)

- Status: accepted
- Date: 2026-11-27

## Context

The invariants (ADR 115) are easy to read as more than they are. What they promise, and what they do not, must be said
where they are shown and in the documents.

## Considered options

1. Present them as a control of the books.
2. Say exactly what each detects and what is beyond it.

## Decision

Option 2. The invariants are checks the product makes on its own data. They detect an inconsistency between data the
product keeps (an entry that does not balance, a balance that is not its lines, a hold not counted, an event missing or
repeated, a projection that differs, an operation without its entry, a chain of seals that does not verify, a proof of
balance that leaves something unexplained). They do not prevent it: what prevents it is the database's constraints and
the way the money path writes, which existed before them. They do not repair it: nothing they find is changed by them,
and a failure stays in the history after it recovers. That they hold says the ledger is consistent with itself; whether it
matches what happened outside (at the rail, at the bank) is what the reconciliation says. They do not detect what leaves
every rule consistent (an entry recorded on purpose to the wrong account, for instance, or a change made in all the places
a rule compares), what happened before an event was purged from the outbox (the rule of events checks old facts only for
copies), or anything outside the data of this product. They are not an audit, nor a certified internal control, nor
compliance with any rule.

## Consequences

- The panel, the guide and docs/invariants.md use these words, and only these.
- What it costs: nothing more is claimed than the data supports; a reader who needs more needs more than this product.
