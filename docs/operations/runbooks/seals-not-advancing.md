# Seals do not advance

[Español](../../es/operations/runbooks/seals-not-advancing.md)

For whoever operates the product: what the alert below means, how to confirm it, what to do and how to know it passed.

Alerts: `SealsNotAdvancing`

Severity: warning.

## What it means

The worker seals, every 10 seconds, every organization's entries that no seal holds yet, up to 1000 entries per seal
([ADR 106](../../adr/0106-seals-by-membership-not-by-ranges.md)). A seal is the evidence, later, that a sealed entry did
not change. The system's health follows this as the job `sealing`, whose pending work is the entries waiting for a
seal. The alert fires once that job has been bad for a minute, which it also is when the sealing is not measured
([when a job is bad](background-work.md#what-it-means)).

Nothing on the money path waits for a seal: entries are recorded as before. What grows is the stretch of the ledger not
covered yet; a verification reports those entries as waiting, not as verified
([ADR 109](../../adr/0109-what-the-verification-detects.md)).

## How to confirm

1. The panel's System health screen (<http://127.0.0.1:8701/health>): the job `sealing`, when it last finished well, the
   entries waiting and how long the oldest has waited.
2. `make seals` shows what waits for a seal over the whole ledger.
3. In Explore, with Prometheus, the job's state (2 is bad) and the entries waiting:

   ```
   max(ledger_health_state{part="job", name="sealing"})
   max(ledger_seals_entries_waiting)
   ```

   Grafana at <http://127.0.0.1:8703>, folder Payments ledger: Background work.
4. The worker's warnings and errors, in Explore, with Loki: `{service_name="ledger-worker"} | severity_text =~ "WARN|ERROR"`.

## What to do

- **The worker is away**, and every job's measurement is old: `docker compose ps --all worker`; `make up` starts it.
- **Sealing fails at each run**: the worker's log says why; the health records no failure of this job, and a run whose
  seals failed still counts as finished well. The database refuses a seal whose entries do not match what it lists:
  that is a defect, to keep with its log line and its trace.
- **The job is switched off** (`ledger.seals.sealing.enabled`): switch it on again; the entries that waited are sealed in
  the next runs.
- **Many entries waiting**: each run makes up to 50 seals of up to 1000 entries per organization; `make seals` shows
  them fall run after run.
- Once seals advance again, `make seals-verify` checks every chain.

## How to know it passed

- The job `sealing` shows Good on the System health screen, and the alert resolves at Prometheus's next evaluation.
- `make seals` shows only what the last seconds recorded.
- `make seals-verify` ends without an error.

## What not to do

- Do not write seals or sealed entries with SQL.
- Do not switch the sealing off, or raise the health's thresholds, to quiet the alert, and do not turn the alert off.
- Do not take an error of `make seals-verify` for a delay: a mismatch is an alteration, and
  [An invariant fails](invariant-failing.md) says what to do.
