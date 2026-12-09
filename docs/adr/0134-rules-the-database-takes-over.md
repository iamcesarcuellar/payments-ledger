# 134. Rules the database takes over, and rules that stay in the services

[Español](../es/adr/0134-rules-the-database-takes-over.md)

- Status: accepted; amends [ADR 15](0015-wallets-are-ledger-accounts.md) and [ADR 24](0024-idempotency-by-header-and-fingerprint.md)
- Date: 2026-11-28

## Context

Trying every rule of the database once (ADR 128) showed two things. Some rules that the money depends on were kept only
by the services. And some rules of the database let a row through that breaks them, because SQL has three values: a
CHECK passes when its expression is NULL, a foreign key of several columns is not checked when one of them is NULL, and
`uuid_extract_version` and `uuid_extract_timestamp` answer NULL for an identifier of another variant or version.

## Considered options

1. Leave the services as the only guard of their rules, and the CHECKs as they were.
2. Move into the database every rule its own tables can decide, close every gap a NULL opened, and write down why each
   rule that stays in a service stays there.

## Decision

Option 2, by forward migrations only (V026 to V037, and V005 of the simulator), which left the existing data as it was:
the development database had no row that the new rules refuse.

Taken over by the database:

- Every organization keeps at least one owner, checked at commit (V027).
- A wallet account has its wallet, checked at commit; and a wallet's account is in the group of its holder's kind (V028).
- An idempotency key is committed with its response, checked at commit (V029): ADR 24 kept it by code alone.
- An account moved by deltas does not pass its turnover limit (V026, ADR 132).
- Manual entries and reversals name no origin (V031).
- What a step set, once set, never changes: a key's activation and refusal (V032), a payout's rejection, return and
  cancellation (V034), a reconciled file's photo (V036).
- An answer of the bank names an existing payout (V034), and a line of a settlement file goes one way or the other
  (simulator V005).

Gaps that a NULL opened, closed: rules of the form `(state) = (a IS NOT NULL AND b IS NOT NULL)`, which let a row outside
that state carry one of the two, are split in two equalities; compound conditions that a NULL made NULL are written so
that NULL fails them; the rules on identifiers compare with `IS NOT DISTINCT FROM`. Among them: a resolution approved
with no one who approved it, which skipped the two people of ADR 95; a seal above number 1 that named no previous seal;
a settlement file that was not rejected with its figures missing; an accepted payment with no amount (V030 to V037,
simulator V005).

Kept by the services, and why:

- **What a balance holds is the sum of its active holds** (ADR 28): a check at commit would read every active hold of
  the account on every hold, the cost ADR 28 avoided. The invariants check it (ADR 115) and a property test explores it.
- **An operation's entry carries its amounts and accounts**: an incoming payment's and its return's (ADR 35), the
  charges of a payment's entry, its release hold and its return's charges (ADR 50), each payout step (ADR 60), a
  refund's. The entry is in the ledger's schema and the operation in another, and no module's rules read another
  module's tables (ADR 2). The invariants check that every operation has its entry; the property tests compare them.
- **A batch's file carries its payouts** in their positions, with their amounts and destinations: the database checks
  the count and the sum (`payouts.check_batch`); the file's content is built and read by code, and its SHA-256 is kept.
- **The payout bank's account equals the account at the simulated bank**: two services and two schemas; reconciling
  them is the reconciliation's work.
- **Which permissions only a person holds, the scopes' codes, a token bounded by its creator's role, and the approver
  of a token's proposal not being its creator** (ADR 101 to 103): the permissions are one table of the code, not of the
  database, and the last rule needs the identity module's tokens inside the reconciliation's schema (ADR 2).
- **The canonical form of a seal** (ADR 107): computed and verified by code; the database keeps the fingerprints, their
  chain and the members of each seal.
- **An adjustment's accounts and amount follow its difference, a difference's amount is its element's residual, and a
  file's photo is the proof at its reconciliation** (ADR 92 to 96): computed by the engine from the ledger's copy; the
  database keeps each one's shape, and the photo once taken.

## Consequences

- A change that goes around the services (a script, a manual statement) is refused by the database for every rule above
  it takes over.
- Guarantee tests show that the database refuses every violation that was tried; the inventory now includes the new
  rules and their cases.
- The rules that stay in the services are checked by the invariants where ADR 115 lists them, and by the tests.
