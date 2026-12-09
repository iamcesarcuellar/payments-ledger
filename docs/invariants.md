# Invariants

[Español](es/invariants.md)

The invariants are checks the product makes on its own data: rules the data of an organization must meet at every
moment. This page says what each rule checks and how to read its result, for whoever operates the product or reviews
it. They detect an inconsistency; they do not prevent it (the database's constraints and the way the money path
writes do) and they do not repair it. That they hold says the ledger is consistent with itself; that it matches what
happened outside is what the reconciliation says. They are not an audit, nor a certified internal control, nor compliance
with any rule. Decisions: [ADR 115](adr/0115-invariants.md) and [ADR 121](adr/0121-what-the-invariants-detect.md).

## Reading a result

Every rule has a stable name and, after each evaluation, one of three statuses (`status` in the API):

- **holds**: the rule is met. Its numbers (`figures` in the API) say what was compared.
- **fails**: the rule is not met. Its numbers say by how much, and up to ten identifiers (`examples` in the API: of
  entries, accounts, currencies, seals, operations or events, never data about people) say where to look. The failure is kept with the instant it began; when
  a later evaluation sees the rule hold, the failure is closed with the instant it recovered, and kept.
- **not_evaluable**: the rule cannot be evaluated now, and its reason says why: something it depends on is behind by
  design (the projection's reasons, below), its check could not run (`check_error`), or a module's part of it is
  missing (`part_missing`). It is not a failure, and a later evaluation decides.

A rule that was never evaluated is answered `not_evaluated`, with no numbers.

Amounts in the numbers are integers of the currency's minor unit (centavos for COP, cents for USD). `checkedSince`, when
a rule has it, is the instant from which it checks strictly (only `one-event-per-fact` has it).

Where to read them: the panel's System health screen; `GET /api/v1/invariants` (every role, and a token with
`invariants.view`); `POST /api/v1/invariants/evaluations` evaluates now (owners and admins, and a token with
`invariants.evaluate`); `make invariants` (`ORGANIZATION=<id>` for one) evaluates every organization of the database
and ends with an error when a rule fails. The
worker's job evaluates, every 30 seconds, the organizations with activity since their last evaluation, and those whose
last evaluation left a rule that fails or cannot be evaluated now, until every rule holds.

## The rules

### entries-balance

Every entry balances in each of its currencies (its debits equal its credits) and has exactly the lines it declares; the
ledger's debits equal its credits in each currency. Numbers: `entries`, `entriesUnbalanced`, `entriesWithoutTheirLines`,
`currenciesUnbalanced`, and the debits and credits of each currency (`COP.debits`, `COP.credits`). Examples: the entries
that do not balance or do not have the lines they declare, and the currencies that do not balance.

### balances-match-lines

In every account, the materialized balance (the running totals kept with the account) plus the deltas waiting to be
folded into it is the sum of the account's lines. Accounts that may not go negative are updated in each entry's
transaction; the others leave deltas that the worker folds later, and the rule adds them, so it is exact whether the
folding has run or not. Numbers: `accounts`, `accountsDifferent`, and, over the accounts that differ and on their normal
side, `materialized`, `pending` and `lines` (for one account, its own numbers). Examples: the accounts.

### held-matches-holds

In every account, what is held is the sum of its active holds. Numbers: `held` and `activeHolds` over the organization,
`activeHoldCount`, `accountsDifferent`, and over those accounts `heldOfAccountsDifferent` and
`activeHoldsOfAccountsDifferent`. Examples: the accounts.

### available-not-negative

No account that may not go negative (the wallets, and the organization's own accounts created with that constraint)
has a negative available balance: its balance on its normal side minus what is held. Numbers: `accounts`, `accountsNegative`, `lowestAvailable`. Examples: the accounts.

### one-event-per-fact

Every fact has exactly one event in the outbox: each line of an entry (`movement.recorded`), each step of a hold (placed,
and captured, released or expired), each step of a payment (accepted or rejected; completed or unapplied; failed;
returned), of a return and of a refund (requested; completed or rejected), each step of a payout (requested, cancelled,
batched, sent, paid, rejected, returned), each fact of the reconciliation (a settlement file received, rejected or
reconciled; a difference opened and closed; an adjustment proposed, approved, rejected or withdrawn), and each seal. Each
module checks its own facts. Published events are deleted from the outbox after its retention (a week), so a fact older
than the retention minus a margin is checked only for copies (`checkedSince`); and the outbox began after some holds,
payments and payouts had happened, which have no event, so a fact older than its topic's events is checked only for copies
too. Numbers, per module: `facts`, `events`, `missing`, `duplicated`, `unexplained` (events whose fact the module does not
have) and `factsBeforeTheirEvents`. Examples: the type and the fact.

### projection-matches-ledger

Once the movements projection has caught up, its movements are the ledger's lines, account by account. Unless the
projection is being rebuilt, a movement that is not a line, or differs from it, is a failure. A line the projection does
not show yet is a failure only when nothing of the organization is on its way: no movement unpublished in the outbox, none published after the consumer's lag
was last measured, that measurement recent and at zero, nothing in its retry topics. Otherwise the rule is not evaluable
now. An event in the consumer's failed topic is not on its way: the line it carries is missing until it is reprocessed, and
the rule fails. Numbers: `lines`, `movements`, `missing`, `extra`, `different`, `accountsDifferent`, `generation`, and,
when something is missing, `consumerLag`, `consumerRetrying`, `consumerFailed`, `outboxUnpublished`,
`publishedSinceMeasured`. Reasons: `projection_behind`, `lag_not_measured` (the lag has not been measured for a minute:
the worker may be stopped), `projection_rebuilding`. Examples: the accounts that differ.

### operations-have-entries

Every operation that moves money has its entry, and every entry of an operation has its operation: payments (completed,
unapplied or returned), returns (the capture of their hold, or their entry when the payment was unapplied, and the entry
that undoes the charges), refunds (the capture of their hold), payouts (one entry per step that moves money: request,
cancellation, settlement, rejection, return) and approved reconciliation adjustments. Each module compares its operations
with the entries the ledger says come from them. Numbers, per module: `operations`, `entries`, `withoutEntry`,
`entriesWithoutOperation`. Examples: the operations or entries.

### reconciliation-explained

In an organization enrolled in the reconciliation, what the proof of balance leaves unexplained is zero: the balance of
the rail clearing account equals the last reconciled file's closing balance, plus what is in transit, minus the open
differences. Numbers: `enrolled`, `ledgerBalance`, `closingBalance`, `inTransit`, `openDifferences`, `openAmount`,
`unexplained`. Notes: `not_enrolled` (nothing to prove), `no_file_yet` (everything the ledger holds is in transit).

### seal-chain-verifies

The organization's chain of seals verifies: every sealed entry is as it was sealed, and every seal follows the one before
(the same verification as `make seals-verify`, run whole at each evaluation). Numbers: `seals`, `entries`, `mismatches`,
`warnings`, `waitingEntries`. Examples: the entries or seals that do not match.

## What it costs

Most rules read the organization's whole history, each rule in a read-only snapshot of its own, so an evaluation grows
with the organization. No row is locked, and the money path never waits for an evaluation.

An evaluation claims its organization: while the claim holds, no other evaluation of it starts. A process that is
killed in the middle of one leaves the organization claimed, and for five minutes whoever asks for another is told that
one is running; a process that stops in order gives up what it had claimed ([ADR 229](adr/0229-a-stopping-process-releases-its-claims.md)).
