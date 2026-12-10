# Roadmap

[Español](es/roadmap.md)

What the product does not do, and what it would take, for whoever weighs it. None of it has a date, and none of it is
promised.

## Left out of version 1

- **Currency conversion.** Entries balance in each currency, and nothing turns one into another.
- **Credit**, with installments, daily interest and arrears.
- **Cards**, with authorization, capture, chargebacks and disputes.
- **Risk**: limits and rules, with a queue for a person to review.
- **For merchants**: a portal of their own, client SDKs and a sandbox.
- **The monthly close**, and financial statements.
- **For a larger size**: partitioned ledger tables, read replicas, stream aggregates and a standby region.

Two more things are left out, and are not on the roadmap: customer due diligence and the prevention of money laundering, and a real
connection to any rail, bank or institution.

## Named, and not done yet

- **A fee on payouts.** Fee income (4100) receives only the fee on the payments that come in.
- **What the rail and the bank charge the organization.** The starter chart has accounts for it, rail costs (5100) and bank costs
  (5200 in COP, 5201 in USD), which receive nothing.
- **A holder's name** stays as the holder was created: no route changes it, and a new wallet of the same holder leaves it
  as it is.
- **API tokens** have no automatic rotation, and cannot be limited to some addresses.
- **Signing in** is with a password alone. A second factor, signing in through another provider and recovering a password by e-mail
  need services or flows that this version does not run: an e-mail sender, an identity provider, the enrollment and the recovery of a
  device. So does confirming an address, which would stop registration from telling whether one is taken
  ([ADR 185](adr/0185-a-second-factor-other-providers-and-password-recovery-wait.md)).
- **Reports** are not made in the background, in PDF or on a schedule.
- **The list of differences** says which ones are open, not which of them wait for the approval of an adjustment: the
  difference's own page says so. The list would need a field of the API for it.
- **Seals** carry no digital signature, no third party's timestamp and no external anchor, and the verification does not
  compare the chain with the copy that `ledger.seals.v1` keeps ([ADR 108](adr/0108-the-seal-as-an-event.md)).
- **The relay's former marks** (`common.outbox_sent`) stay in the database, written by nobody since the relay stopped
  counting copies ([ADR 292](adr/0292-the-relay-no-longer-counts-copies.md)). A later version drops the table, once no
  version that writes it can still run.
- **Which fields may be `null`** is said in the descriptions and once in the API reference, not in each schema of the
  API's document ([ADR 297](adr/0297-the-document-declares-what-the-api-answers.md)). Declaring it field by field takes
  a reading of every field of the answers, and a mistake would make a generated client refuse an answer that is valid.
- **The coverage of the full stack and of the panel in a browser** is not measured. There the services run in
  containers of their own, so `make coverage` counts only the tests that run in its JVM, and the worker's and the
  simulator's own code, which runs mostly in the stack, shows low. It would take JaCoCo's agent in the stack's Java
  containers and V8's coverage in the browser ([coverage](testing.md#coverage)).
- **The panel has no dark theme.** It is drawn in light colors only, and so are its pictures. A dark theme would take
  two pictures of each screen, and documents that show the one of the reader's theme.
- **The chaos is not filmed.** [What happens when a piece dies](operations/chaos.md) is told and measured there, with
  its charts. A film of the panel is made by a script, and two runs of it make the same files, byte by byte
  ([ADR 276](adr/0276-the-captures-come-from-a-script-that-drives-the-panel.md)); no two runs of the chaos are alike.
- **The observability image** stays on `grafana/otel-lgtm` 0.41.1, on which every figure of the measures and every
  rehearsal of the alerts ran, although later tags exist. Taking one is a change of its own: `make test-alert-rules`,
  `make test-dashboards` and `make test-alerts` run again on it, and it brings 2.8 GB more to the machine and to the
  CI's caches.

## Known limits, and what would lift them

**The invariants read each organization's whole history at every evaluation.** As the ledger grows, they would check each seal once
and keep its result, evaluate only what came after the last point checked, and run on a read replica.

**What gives way first under load is the consumer that writes the movements**, a single thread
([what gave way first](performance/README.md#what-gave-way-first)). It would go further with one statement for the
movements of a whole read, where today each line of an entry is an `INSERT` of its own; or with several threads, each
with some of the partitions.

**After the database is restored from a copy, two things rest on a person** who follows
[the procedure](operations/restore.md#what-to-do) ([ADR 269](adr/0269-after-the-database-goes-back.md)):

- No projection may be rebuilt by replay from then on: a rebuild empties the marks that the procedure left in its inbox.
  They would have to live in a table that a rebuild leaves alone and that every inbox reads.
- The payouts' jobs must stay off, or the bank would pay twice the payouts whose batch the copy lacks. The product would
  have to notice that its database went back, and hold the batches by itself.

[What happened when it was tried](operations/restore.md#what-happened) shows the first; the second
[was not exercised](operations/restore.md#what-was-not-exercised).

**A payment key could end with the ledger and the rail's directory disagreeing.** It is traced in the code and has not
been reproduced. Both paths that refuse a pending key ask the rail to forget it and then refuse it in the ledger: a
request that activates the key in between leaves it active in the ledger and gone from the rail, and in the other order
the rail could keep a key the ledger refused. The worker looks only at pending and cancelling keys, so it would repair
neither. It would take a test that reproduces it first, and then one order for the two steps under the key's lock, or a
worker that compares the active and refused keys with the directory.

**Under load, the last metrics of a service can reach Prometheus late.** Each service sends its own every fifteen
seconds, and the load's figures are read twenty seconds after the last event was applied; even so, at some steps two
consumers of the same events said different counts. The verdicts on the objectives agree with what the database said
second by second, so no conclusion of [the measures](performance/README.md) changes. It would take reading the figures
only once every service has sent after the last event, and looking at the exporter's warnings and at what the
observability container was doing during the run.

**After a release that failed, Terraform's Helm provider calls its next result inconsistent with its plan.** Its
version 3.3.0, still the newest on 2026-12-10, upgrades the release and then says that its revision and its values are
not the ones it planned, although a plan right after finds nothing to change. The rehearsal of a change of version
accepts that error alone, and only when such a plan follows it (`deploy/cluster/versions.sh`). A provider that no longer
does it would let that exception go.

**The accepted findings of the audit have a date.** Each exception of Trivy (`.trivyignore.yaml`) says why it is
accepted, and those of the chart's manifests and of the cloud environment expire on 2027-03-01: from that day
`make audit` fails until each is looked at again, and either renewed with its reason or lifted by a change. From
2027-06-05, `make lint` warns that the cloud's saved prices are old (`make cloud-prices`, then `make cloud-cost`).
