# 116. The system's health: counts and ages of the whole system, measured by the worker, with states by thresholds

[Español](../es/adr/0116-the-health-of-the-system.md)

- Status: accepted; amends [ADR 85](0085-consumer-lag-measured-by-the-worker.md) and [ADR 91](0091-the-ledger-side-as-a-third-consumer.md)
- Date: 2026-11-27

## Context

What the system measures (the outbox, the consumers' lag, the projection, the background jobs) left it only as metrics,
which the browser does not read and which a local stack without its observability container does not keep. An operator
of an organization needs to know whether the figures on screen are fresh and whether the background work keeps up.

## Considered options

1. Let the panel read the metrics endpoint.
2. Let the API compute everything at read time, asking the worker.
3. Keep doing what ADR 85 set for the lag: the worker measures what needs it and keeps it in the database, the API reads
   it, and every measurement carries its instant.

## Decision

Option 3. `GET /api/v1/health` answers: the outbox (events waiting and the age of the oldest), read now by the API; each
consumer's lag, retries and failed events as the worker last measured them (`common.consumer_lag`); each projection's
status and generation; and every background job as the worker last measured it in `common.job_status`: whether it is
switched on, when it last finished well and last failed (only the class of the failure), what it has pending and since
when, and other counts. The jobs are balance folding, hold expiry, sealing, settling payments, returns and refunds with the
rail, sending payout batches (pending: batches not sent; batches not answered by the bank and payouts waiting for the next
cutoff are told beside it, since they wait by design), webhook deliveries (pending: those due now; waiting for a retry,
failed and disabled destinations beside it), the reconciliation's mailbox (files kept and not reconciled; those waiting
for the one before them beside it) and the evaluation of invariants. Each module describes its jobs (`MonitoredJob`) and
reads what they have pending from its own schema; a job's run is known from the observation it already makes, or it says
so itself (`JobRuns`). The worker's monitor measures every job every 5 s.

Every figure carries the instant of its measurement; one older than `ledger.health.stale-after` (1 min) is marked as old,
and its part is `bad`, instead of passing for a figure of now (the worker stopped, for instance). Each part has a state:
`ok`; `attention` when something waits longer than the first threshold, a consumer is behind by the first threshold or
retries, a projection rebuilds, a job is switched off or failed last; `bad` past the second threshold, with a consumer's
failed events, or with an old measurement. The thresholds (`ledger.health.*`: the outbox 30 s and 2 min, a consumer 100
and 1000 events, a job 2 and 10 min) are operating limits of this local stack, not performance figures. The overall state
is the worst.

These figures are the system's: counts and ages over every organization, never one organization's data, because the
outbox, Kafka's offsets and the jobs are not kept per organization (ADR 85). The answer also carries the active
organization's invariants (to whoever may see them), and the panel's screen says which is which. The permission stays
`events.view`, held by every role and possible as a token's scope: the figures carry no organization's data, and they are
what tells an operator, or a monitoring system of the organization, whether the dashboard and the statements are fresh.

## Consequences

- One screen and one read show whether the events and the jobs keep up, and whether a figure is old.
- What it costs: counts and ages of the whole system tell every member, of any organization, how busy the shared stack
  is (never whose activity it is); a deployment shared by organizations that must not learn that would restrict
  `events.view` to its operators. The monitor reads each job's pending work every few seconds over the whole system.
