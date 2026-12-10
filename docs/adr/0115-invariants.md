# 115. Invariants: one list, checked by each module in a read-only snapshot, three outcomes

[Español](../es/adr/0115-invariants.md)

- Status: accepted; amended by [ADR 223](0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md), [ADR 229](0229-a-stopping-process-releases-its-claims.md) and [ADR 294](0294-an-evaluation-releases-only-its-own-claim.md)
- Date: 2026-11-27

## Context

The database's constraints and the way the money path writes keep the ledger consistent; nothing yet looked at the data
afterwards and said, with numbers, whether the rules still hold. That check must be the same from the API, from a make
target and from a background job; it must read each module's data without reading another module's schema; and it must
never make the money path wait.

## Considered options

1. One SQL script per rule, run by make against every schema.
2. A module of invariants that reads every schema.
3. One list in the common platform module (`common.invariants`), each module checking its own part of each rule over its
   own schema, gathered by an evaluator in the common module, which keeps the results in its own schema.

## Decision

Option 3. The list is the enum `Invariant` (stable name, the sentence of what it requires, the modules that check a part):

| Rule | What it requires | Parts |
| --- | --- | --- |
| `entries-balance` | every entry balances in each currency (and has its lines); the ledger's debits equal its credits per currency | ledger |
| `balances-match-lines` | per account, the materialized balance plus the deltas waiting to be folded is the sum of its lines | ledger |
| `held-matches-holds` | per account, what is held is the sum of its active holds | ledger |
| `available-not-negative` | no account that may not go negative has a negative available balance | ledger |
| `one-event-per-fact` | every fact has exactly one event in the outbox: each line of an entry, each step of a hold, a payment, a return, a refund and a payout, each fact of the reconciliation, each seal | ledger, payments, payouts, reconciliation |
| `projection-matches-ledger` | once the projection has caught up, its movements are the ledger's lines, account by account | ledger |
| `operations-have-entries` | every operation that moves money has its entry, and every entry of an operation has its operation | payments, payouts, reconciliation |
| `reconciliation-explained` | in an organization enrolled in the reconciliation, what the proof of balance leaves unexplained is zero | reconciliation |
| `seal-chain-verifies` | the organization's chain of seals verifies (the existing verification, run whole) | ledger |

Each part is a bean of its module (`LedgerInvariants`, `ProjectionInvariant`, `PaymentInvariants`, `PayoutInvariants`,
`ReconciliationInvariants`) that reads its own schema, the outbox through the common piece that owns it
(`OutboxStore.factCounts`, `flow`), and what it needs of the ledger through its public interfaces (`EntryOrigins`,
`LedgerTurnover`, `Seals`). The evaluator runs every rule in a transaction of its own, read-only and repeatable read: the
figures a rule compares belong to one moment, and a read-only transaction cannot lock a row, so the money path never
waits for it; a statement timeout bounds each rule. A rule's outcome joins its parts: it fails if one fails, it cannot be
evaluated now if one cannot (and none fails), it holds otherwise. The three outcomes are `holds`, `fails` (with the numbers
it compared and up to ten identifiers as examples, never data about people) and `not_evaluable` (with the reason as a
code). A rule that depends on something behind by design says so instead of failing: the projection, whose movements may
be on their way (`projection_behind`, `lag_not_measured`, `projection_rebuilding`); the deltas waiting to be folded are
added to the balance, so that rule is exact. The rule of events checks strictly only the facts newer than the outbox's
retention minus a margin, because published events are purged after it (ADR 70), and only the facts since their topic's
events exist: the outbox began after some holds, payments and payouts had happened, which were never published (V017
says so), and `common.event_coverage` keeps, per topic, the instant its events begin (the instant V017 was applied, for
those three topics). Older facts are checked only for copies, and counted as `factsBeforeTheirEvents`. The first
evaluation of the demo data, before this was taken into account, failed on exactly those facts of Demo Wallet SAS (7 of
the ledger, 12 of payments, 4 of payouts).

When: the worker's job (`ledger.invariants.job.*`, every 30 s) evaluates the organizations with an event in the outbox
after what their last evaluation covered, and again, at every run, those whose last evaluation left a rule that fails or
cannot be evaluated now (a later evaluation decides what could not be evaluated, and a failure may end without new
activity, such as a reprocessed event); `POST /api/v1/invariants/evaluations` (owners and admins) evaluates the active
organization now, waiting at most `ledger.invariants.request-wait` and answering 202 if it takes longer; `make
invariants [ORGANIZATION=<id>]` evaluates every organization, or one, through the worker's management endpoint, and ends
with an error when a rule fails. One evaluation at a time per organization: it takes the organization's row in
`common.invariant_evaluations` (released when it ends, taken again after a lease if a process died) and whoever finds it
taken is told so. The last result of every rule is kept in `common.invariant_results`; every period during which a rule
fails is kept in `common.invariant_failures` with the instant it began, the numbers of its first and last failing
evaluation and the instant it recovered, never deleted. A new failure is logged at warning level with its numbers, a
recovery at info; the counters `ledger.invariants.evaluations` and `ledger.invariants.results` and the gauge
`ledger.invariants.failing` (organizations in which each rule fails) carry them as metrics. Nothing repairs what a rule
finds.

## Consequences

- One place to read and to change the list; the API, the job and make evaluate the same rules.
- What it costs: every rule walks the organization's whole history (its lines, its events in the outbox, its operations,
  its seals), so an evaluation grows with the organization; the job evaluates only organizations with new activity or a
  rule that does not hold, but each of those from the start (an organization whose rule fails is evaluated at every run
  until it holds). A long read-only transaction also holds back the cleanup of old row versions while it
  runs. The roadmap says what changes when the ledger grows. The rule of events relies on parsing the outbox's messages.
