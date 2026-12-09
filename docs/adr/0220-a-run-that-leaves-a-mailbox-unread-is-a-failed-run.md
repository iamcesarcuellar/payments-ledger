# 220. A run that leaves a mailbox unread is a failed run

[Español](../es/adr/0220-a-run-that-leaves-a-mailbox-unread-is-a-failed-run.md)

- Status: accepted
- Date: 2026-12-04

## Context

The system's health judges a background job by the observation of each of its runs: a run that ends without an error
finished well, and one that ends with an error failed ([ADR 116](0116-the-health-of-the-system.md)). A job is bad when no
run finished well for a while, or when its pending work waits too long.

The reconciliation's job reads the rail's mailbox of every enrolled organization every 30 seconds
([ADR 90](0090-settlement-files-through-a-mailbox-one-effect-each.md)). When the rail did not answer, its client took the
silence as no answer and the job went on, as it should: the next run reads the mailbox again. But nothing of it reached
the run's observation, so every run finished well, and the job's pending work, the files kept and not reconciled, does
not grow while no file can come. With the rail away for hours, the system's health showed the job as ok, the objective
background-work spent nothing, and the alert `ReconciliationNotRunning` ([ADR 212](0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md))
stayed silent. The rehearsal of the alerts ([ADR 213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md)) found it:
the simulator stopped, and the alert never fired.

The bank's exchange of files does not have this gap: a batch the bank does not take stays unsent, and the job's pending
work, the unsent batches since their cut, grows old until the job is bad.

## Considered options

1. Keep the runs as they were, and let an alert read the clients' measurements of calls to the rail.
2. A run that could not read some enrolled organization's mailbox, because the rail did not answer or the reading
   failed, ends with an error in its observation: it is a failed run.
3. Count the mailboxes not read as the job's pending work.

## Decision

Option 2. `MailboxService.pollAll` answers how many mailboxes it could not read, and the job ends its run's observation
with the error `MailboxesUnread` when there is one, after reading every other mailbox. The system's health shows the
run as failed, with that kind; once no run finishes well within the job's threshold, the job is bad, and the objective
and the alert follow from the same computation the panel reads
([ADR 218](0218-the-panel-and-the-dashboards-read-one-computation-of-health.md)). A test of the edge cases silences one
organization's mailbox for one run, and requires the failed run and, with the next answer, a run that finished well.

Option 1 would judge the reconciliation by a measurement of HTTP calls, which the panel does not read. Option 3 would
call waiting work what is in fact work nobody could start.

## Consequences

- While the rail does not answer, the panel's health screen shows the job's last failure, `MailboxesUnread`, and after
  its threshold (10 minutes) the job is bad; the runbook of `ReconciliationNotRunning` names that case.
- A failed run's trace carries its error, so the sampling at the collector keeps it
  ([ADR 210](0210-sampling-at-the-collector-and-nothing-spent-with-export-off.md)): one trace every 30 seconds while the
  rail is away.
- One organization whose mailbox cannot be read makes every run fail, even when the others were read: the job is
  judged as a whole, as every job is.
