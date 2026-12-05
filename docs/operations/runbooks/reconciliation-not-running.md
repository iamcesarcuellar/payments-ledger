# Reconciliation does not run

Alerts: `ReconciliationNotRunning`

Severity: warning.

## What it means

The worker reads every enrolled organization's mailbox of settlement files at the rail every 30 seconds, keeps each
file once, and reconciles a validated file once the file before it is reconciled and the ledger's copy of the rail
clearing account is complete up to the file's cut ([reconciliation](../../reconciliation.md),
[ADR 90](../../adr/0090-settlement-files-through-a-mailbox-one-effect-each.md),
[ADR 92](../../adr/0092-matching-as-a-function-of-two-sets.md)). The system's health follows this as the job
`reconciliation-mailbox`, whose pending work is the files kept and not reconciled. A run that could not read some
organization's mailbox, because the rail did not answer or the reading failed, does not finish well: it fails as
`MailboxesUnread` ([ADR 220](../../adr/0220-a-run-that-leaves-a-mailbox-unread-is-a-failed-run.md)). The alert fires
once that job has been bad for a minute: a file kept and not reconciled for 10 minutes, no run finished well for 10
minutes while the job is switched on, or a last measurement older than a minute, so that the reconciliation is not
measured.

Meanwhile no difference is found, and the proof of balance counts as in transit everything recorded on the rail
clearing account since the last reconciled file's cut.

## How to confirm

1. The panel's System health screen (<http://127.0.0.1:8701/health>): the job `reconciliation-mailbox`, its last
   success and last failure, the files pending and since when, and the files waiting for the one before them.
2. The panel's Reconciliation section: each file with its status (validated and waiting, rejected with its reason,
   reconciled) and the proof of balance.
3. `make events`: the consumer `reconciliation-movements`, which keeps the ledger's copy, with its lag and its failed
   events.
4. In Explore, with Prometheus, the job's state (2 is bad) and what the proof of balance leaves unexplained, which must
   be 0:

   ```
   max(ledger_health_state{part="job", name="reconciliation-mailbox"})
   ledger_reconciliation_unexplained
   ```

   Grafana at <http://127.0.0.1:8703>, folder Payments ledger: Background work.
5. The simulator, which holds the rail's mailboxes: `docker compose ps --all simulator` and
   `docker compose logs --since=15m simulator`.

## What to do

- **The worker is away**: `docker compose ps --all worker`; `make up` starts it.
- **The rail does not answer**, and the mailbox cannot be read: a stopped simulator starts again with `make up`, and a
  fault nobody meant is switched off in the panel's Simulator section. The worker reads every mailbox again on its own;
  a member may read one at once with the panel's **Read the mailbox now**.
- **The ledger's copy is behind**, and the files wait for it: a consumer behind is
  [The outbox or a consumer falls behind](event-backlog.md); one with failed events is
  [A consumer refuses events](consumer-refusing-events.md), and once the cause is fixed,
  `make reprocess-failed CONSUMER=reconciliation-movements`.
- **A file was kept rejected**: its reason is in the Reconciliation section. The files after it wait for a valid file
  with its number, and the product takes no corrected file yet
  ([ADR 90](../../adr/0090-settlement-files-through-a-mailbox-one-effect-each.md)): keep the reason, and treat it as a
  defect of the file's producer, the simulator, or of the product.
- Once files are reconciled again, `make invariants` checks that the proof of balance leaves nothing unexplained.

## How to know it passed

- The job `reconciliation-mailbox` is ok on the System health screen, and the alert resolves at Prometheus's next
  evaluation.
- The Reconciliation section shows the files that waited reconciled, each with its photo and its differences.
- `ledger_reconciliation_unexplained` is 0, and `make invariants` ends without an error.

## What not to do

- Do not change files, cursors, differences or adjustments with SQL.
- Do not approve adjustments to hurry the reconciliation: each difference is decided by two people, on its own merits.
- Do not skip the copy's events, do not switch the job off, and do not turn the alert off.
