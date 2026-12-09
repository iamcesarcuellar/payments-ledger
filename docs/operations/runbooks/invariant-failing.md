# An invariant fails

[Español](../../es/operations/runbooks/invariant-failing.md)

For whoever operates the product: what the alert below means, how to confirm it, what to do and how to know it passed.

Alerts: `InvariantFailing`

Severity: critical.

## What it means

The invariants are rules the data of every organization must meet at every moment ([invariants](../../invariants.md),
[ADR 115](../../adr/0115-invariants.md)). The worker evaluates them every 30 seconds for the organizations with new
activity, and again at every run for those where a rule fails or could not be evaluated, until every rule holds. The
gauge `ledger.invariants.failing` counts, per rule, the organizations in which it fails; the alert fires at once, named
by `invariant`.

| Rule | What it requires |
| --- | --- |
| `entries-balance` | every entry balances in each currency, with all its lines |
| `balances-match-lines` | every account's balance, with the deltas not folded yet, is the sum of its lines |
| `held-matches-holds` | in every account, what is held is the sum of its active holds |
| `available-not-negative` | no account that may not go negative has a negative available balance |
| `one-event-per-fact` | every fact has exactly one event in the outbox |
| `projection-matches-ledger` | once the movements projection has caught up, its movements are the ledger's lines, account by account |
| `operations-have-entries` | every operation that moves money has its entry, and every entry of an operation its operation |
| `reconciliation-explained` | the proof of balance leaves nothing unexplained |
| `seal-chain-verifies` | the organization's chain of seals verifies |

The invariants detect; they neither prevent nor repair. Except where this page says otherwise, a rule that fails is a
defect of the product or a change made outside it.

## How to confirm

1. `make invariants` evaluates every organization now and prints the rules that fail or cannot be evaluated, by
   organization, with their outcomes and numbers; `ORGANIZATION=<id>` narrows it to one and prints all its rules. It
   ends with an error while a rule fails. A failure carries up to ten identifiers as examples, never data about people.
2. The panel's System health screen (<http://127.0.0.1:8701/health>) shows the active organization's invariants, to
   whoever may see them.
3. In Explore, with Prometheus: `max by (invariant) (ledger_invariants_failing)`. Grafana at <http://127.0.0.1:8703>,
   folder Payments ledger: Background work.
4. The worker logs a new failure at warning level, with its numbers: in Explore, with Loki,
   `{service_name="ledger-worker"} | severity_text = "WARN"`.

## What to do

First keep the evidence: the rule, the organization, the numbers, the examples and when it began. The database keeps
every failure with its first and last failing evaluation, and never deletes it.

- **`projection-matches-ledger`**: look at the consumer first. An event in the failed topic of `movements-projection`
  leaves its line missing: [A consumer refuses events](consumer-refusing-events.md), then `make invariants` again. If
  nothing waits and the projection still differs, rebuild it from its topic, and compare its fingerprint over the
  entries recorded before one instant (an ISO instant), before the rebuild and once `make events` shows it rebuilt:

  ```sh
  make projection-fingerprint BEFORE=<instant>
  make projection-rebuild
  make projection-fingerprint BEFORE=<instant>
  ```

  The rebuild reads `ledger.movements.v1` from the start, and [the backlog's objective](event-backlog.md) burns until it
  catches up. A rule that still fails once it has means the topic and the ledger disagree: a defect.
- **`reconciliation-explained`**: what the proof of balance leaves over is not a difference to adjust: a line committed
  late, with an instant before the cut, shows there until the worker's next run; anything else is a defect of the
  product ([reconciliation](../../reconciliation.md)).
- **`seal-chain-verifies`**: a sealed entry or a seal changed, or the chain broke. `make seals-verify` names, for each
  organization, the first seal that does not match and up to 100 findings. Treat it as an alteration of the ledger: keep a
  copy of the database and of the topic `ledger.seals.v1`, which holds every seal's fingerprint as it was published, and
  handle it as a security incident.
- **`one-event-per-fact`**: a fact has no event or more than one, or an event names a fact its module does not have.
- **`entries-balance`, `balances-match-lines`, `held-matches-holds`, `available-not-negative` and
  `operations-have-entries`**: the database's constraints and the money path keep these from failing. Run
  `make seals-verify` to learn whether sealed entries changed, and treat the failure as a defect or an alteration until it
  is explained.

## How to know it passed

- `make invariants` ends without an error.
- `max by (invariant) (ledger_invariants_failing)` is 0, and the alert resolves at Prometheus's next evaluation.
- The failure is closed with the instant it recovered, and kept.

## What not to do

- Never change balances, entries, holds, seals or events with SQL to make a rule hold.
- Do not record or reverse an entry to make the numbers meet before the cause is known: an entry that covers a defect
  hides it.
- Do not rebuild the projection to quiet a rule other than projection-matches-ledger.
- Do not switch the evaluation of the invariants off, and do not turn the alert off.
