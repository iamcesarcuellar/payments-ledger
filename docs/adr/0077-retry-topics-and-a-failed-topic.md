# 77. Retry topics with growing waits, a failed topic with the reason, and a reprocess operation

[Español](../es/adr/0077-retry-topics-and-a-failed-topic.md)

- Status: accepted
- Date: 2026-11-27

## Context

An effect may fail for a while (a database that does not answer) or for good (an event this code cannot read). A
consumer that retried in place would stop its partition; one that skipped the event would lose it.

## Considered options

1. Retry in place with a pause, blocking the partition.
2. Retry topics with growing waits, then a failed topic, each consumer with its own.

## Decision

Option 2. Each consumer has three retry topics, `ledger.<consumer>.retry.1`, `.2` and `.3`, with waits of 5 s, 20 s and
1 min (`ledger.events.consumers.retry-delays`), and a failed topic `ledger.<consumer>.failed`. An event that cannot be
applied goes to the next stage with headers that say when it is due, why it failed, and where it came from; its
consumer reads its retry topics too, and pauses a retry partition until the head record is due. After the third retry
it goes to the failed topic, kept for good. The reprocess operation (`make reprocess-failed CONSUMER=...`, ADR 83) reads
the failed topic from where the group `ledger.<consumer>.reprocess` stopped up to its end now, applies each record once
through the inbox, and sends what fails again back to the failed topic with its new reason.

## Consequences

- A failing event never stops its partition, and is never lost.
- What it costs: an event that fails leaves the order of its key (a retry is applied after events that followed it), which
  consumers tolerate (ADR 76); one retry partition per stage, so a slow head delays the rest of that stage; and a failed
  topic someone must watch (the gauge `ledger.events.consumer.failed`).
