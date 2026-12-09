# Testing

The backend's tests live in `backend/tests`, a Maven module of their own that only the profile `tests` builds; the
services' images never compile it (ADR 123). Most of them drive the API and run the worker's jobs in one JVM, against a
test database that `make` creates empty for every run and removes at the end (ADR 124, 130); the tests of the full
stack drive the real services in containers (ADR 143). Maven and the JDK run in the project's pinned JDK image, as the
host's user, with the dependencies kept in a volume of the project: none of them touches the development stack's data.

The other checks run in containers of the project too, on a laptop as in the CI, but for the programs of the local cluster
(kind, kubectl and Terraform), which run from `bin/`.

## Running them

| Command | What it runs |
| --- | --- |
| `make test` | every set below, on one test database |
| `make test-unit` | the tests that need no database (no test database is started) |
| `make test-guarantees` | every rule the database keeps, broken on purpose and refused |
| `make test-properties` | the rules of the money for generated cases |
| `make test-concurrency` | many operations at once on the same rows, in rounds |
| `make test-edge-cases` | the backend's edge cases, one test per case |
| `make test-security` | the security controls, each with a test that fails if the control is taken away ([security](security/controls.md)) |
| `make test-soak` | every set at the soak size: more generated cases, threads and rounds, and a longer limit before a test counts as hung |
| `make guarantees-doc` | writes [guarantees.md](guarantees.md) from the inventory of the test database |
| `make test-stack` | the full stack under test, with real Kafka and its own observability: its paths, a payment's trace, its chaos, the dashboards, the series and the telemetry, and then it is removed |
| `make test-alert-rules` | the observability's settings and the alerts' rules against made-up series, with no stack |
| `make test-dashboards` | a stack under test with the demo data, and every dashboard checked against it |
| `make test-alerts` | the rehearsal of the alerts: on a stack under test under load, each alert's fault provoked, and each alert fired, received and resolved |
| `make test-cluster` | the deployment rehearsal on a local cluster, from nothing to nothing: the images built, the cluster created, the images loaded, Terraform applied, every check, pieces killed, a short chaos experiment, everything destroyed and nothing left (`CLUSTER_OBSERVABILITY=on` with the observability inside, `CLUSTER_CPUS=4` with the node the CI has) |
| `make test-versions` | the rehearsal of the changes of version on a local cluster in the blue-green form, from nothing to nothing, under a steady load through the entrance: a good change with a migration, a version broken from birth, one that breaks once it serves (`VERSIONS_CASE`, `VERSIONS_BITE` and `VERSIONS_HALFWAY` for one case, one bite or one change that cannot go on, on a cluster that is up) |
| `make load` | the product under load with k6, from nothing to nothing: every scenario and its steps, and the checks of the money after each ([the product, measured](performance/README.md)) |
| `make benchmarks` | the core of the money path, call by call, with JMH |
| `make chaos` | the chaos experiments on a local cluster of three nodes with three Kafka brokers, from nothing to nothing, and whether they would notice ([chaos](operations/chaos.md)) |
| `make chaos-restore` | the database back to a copy of it while Kafka stays where it was, and the procedure that recovers it ([after the database goes back](operations/restore.md)) |
| `make figures` | writes the figures and the charts of those documents, and the front page's, from the data kept of the runs |
| `make diagrams` | writes the documents' diagrams that come from the code ([architecture](architecture.md)) |
| `make test-contracts` | the OpenAPI document and the events' schemas against main's |
| `make test-previous` | the version before's smoke tests against this version's schema, when a migration changed (`PREVIOUS=<commit>`, `origin/main` by default) |
| `make openapi` | writes [api/openapi.json](api/openapi.json) from what the API serves |
| `make test-iso20022` | the rail's messages and the bank's files against the official ISO 20022 schemas, which a person downloads |
| `make test-web` | the panel's unit tests, then its paths, edge cases and mechanical check in a browser, the documents' diagrams and pictures, the passive scan, a small load and the check of the logs |
| `make test-web-unit` | the panel's unit tests and their coverage, with no stack |
| `make test-scan` | the passive scan of the stack under test alone, then the check of its logs |
| `make test-documents` | the documents' diagrams and pictures alone, in the browser, with no stack |
| `make captures` | makes [the captures of the panel](#the-captures): its pictures, the front page's GIF and a video; `make capture SCENE=<scene>` makes one alone |
| `make typecheck` | the panel's types: its code, its tests and its configuration |
| `make lint` | every static check, each warning an error: Java's compiler and Error Prone, the formats, the panel's types and linter, the Dockerfiles, the compose file, the workflows, the links, the OpenAPI document, the chart, the Terraform of both environments, the cloud environment's tests and cost, the measured figures of the documents, their diagrams, the front page and the captures |
| `make chart` | the chart's checks alone, without a cluster: its shape, its values against its schema, every manifest it draws against Kubernetes' schemas, its own tests and a review of good practices of security |
| `make cloud-test` | the [cloud environment](operations/cloud.md)'s tests, with no account and no network: every module and the whole, with a simulated provider and the values of each size, the rules its plan keeps, and that nothing the repository runs names a credential of a cloud |
| `make cloud-bites` | whether those tests bite: each thing that protects the cloud environment taken away on a copy of its code, one at a time, and its check seen to fail |
| `make cloud-cost` | writes what each size of the cloud environment would cost into [its document](operations/cloud-cost.md); `make cloud-prices` takes AWS's public prices again |
| `make format` | writes the format of the Java sources and of the panel |
| `make coverage` | every set of `make test` and the panel's unit tests, with their coverage; writes [the table below](#coverage) and the front page's line, and fails below the money core's thresholds |
| `make audit` | known vulnerabilities of the dependencies and of the images, binding licences, packages an image carries without their line in NOTICE, and secrets in the history and the files |
| `make sbom` | writes the inventory of components of each image and of the repository (CycloneDX) into `target/sbom` |

`make test-stack`, `make test-dashboards`, `make test-alerts`, `make test-cluster`, `make test-versions`,
`make test-web`, `make test-scan`, `make captures`, `make openapi`, `make load`, `make chaos-restore` and `make chaos`
need the development stack down (`make down`, or `docker compose stop`): one stack at a time.

`SEED=<number>` repeats a run's random choices; `TEST_ONLY=<class>` runs one test class. Once the tests have run, make
prints the summary they wrote: the size and the seed; how many tests ran and how they ended, and how many of them each
set ran; how many properties were checked and how many cases each generated, valid and invalid; and each concurrency
scenario with its threads, operations and rounds. When the run uses the test database, the summary gives the number of
deadlocks PostgreSQL recorded for it during the run; any deadlock fails the run. The time of each class, the longest
first, is in
`backend/tests/target/test-times.txt`.

## What each set can claim

- Property tests explore randomly generated cases and are not exhaustive.
- Concurrency tests show that the defect did not appear in the runs made, not that it is impossible.
- Guarantee tests show that the database refuses every violation that was tried.
- The full stack's tests, with their chaos, and the rehearsal of the alerts show what happened in the runs made.
- `make test-contracts` shows that what was published did not change in an incompatible way that is not declared.
- The deployment rehearsal shows that the chart installs and runs on one local cluster of one node, with one
  PostgreSQL and one Kafka of the environment's own: not that it runs anywhere else, nor how much load it bears.
- The rehearsal of the changes of version shows what happened in its own runs, on one local cluster of one node with
  one replica per service, under its load: its figures are measures of those runs, not promises.
- `make test-previous` shows that the version before's smoke tests pass on the new schema: not that every future
  migration is compatible, nor what those tests do not reach.
- The load's and the chaos's figures are measures of one machine's runs, never of what the product bears elsewhere; after
  them, the checks of the money show what those runs exercised.
- The cloud environment's tests show what its code would ask AWS for, not that AWS would give it, nor that it would
  work: it has never been applied.

Edge-case tests show the one case each was written for.

## The test database

`test-database` is the project's pinned PostgreSQL image behind the compose profile `test`, with its data in memory, a
memory limit, no restart and no published port, on a network of its own that the development stack does not join. The
runner, `tests`, is on that network only. Before the first test, a guard refuses to go on unless the database is called
`ledger_test` and its server says `ledger.environment = test`; every connection of the tests calls itself
`payments-ledger-tests` (ADR 124). The tests migrate it as the migration jobs do, and their application connects as a
role of the tests that holds the API's and the worker's rights and nothing of its own, so the product's code runs with
the services' rights; what a test sets up or checks goes through the administrator (ADR 176). The memory limits of both
containers are in `compose.yaml`, and the JVMs are sized to them. The database's data count against its own limit, so
`make test-soak`, whose run keeps many more rows, gives it a larger one and more room for its data.

## How the sets are built

- **One application** (ADR 130). The API and the worker's jobs share one Spring context. A test runs a worker job when
  it wants it (`Jobs`), and decides what the rail, the bank and the settlement files answer (`TestRail`, `TestBank`,
  `TestSettlementFiles`). Kafka is replaced by a publisher that hands each event of the outbox to the worker's own
  processors (`TestEvents`).
- **Tests make their own data** through the API (`TestOrg`): an organization, its members, its API tokens and its
  wallets, with values that cannot meet another test's; the guarantee and isolation tests use one scenario built once
  per run (`Scenario`).
- **The product's clock** (ADR 129). A test moves it forward, freezes it or sets it to an exact instant, so expiries,
  cut-offs and month ends are tested without waiting. No test sleeps a fixed time to pass; waits are for a condition,
  with a limit (`Await`).
- **Seeds** (ADR 125). One seed per run, one per property derived from it and its name, one per case: a failure prints
  them, and the counterexample becomes a fixed case of its property.
- **Guarantees** (ADR 128). The inventory reads every constraint and trigger from the migrated test database. Each one
  has at least one case that breaks it in a transaction rolled back afterwards, and checks that the refusal came from
  that guarantee and from no other; edges that must be accepted are tried too. Required columns, primary keys and
  foreign keys of one column are tried for every table. The inventory test fails when a guarantee has no case.
  [guarantees.md](guarantees.md) lists each guarantee with its number of cases, and says how required columns, primary
  keys and foreign keys of one column are tried.
- **Concurrency** (ADR 126). Each round releases its threads behind one gate; after each round the scenario checks its
  outcome and that no answer was a 5xx, unless the test cut that connection on purpose, and a deadlock fails the round.
- **A point of failure** (ADR 127). A request can ask for its database connection to be cut at a chosen statement or at
  its commit, as if the process had died there.

## The full stack under test

`make test-stack` (ADR 143) runs the development stack's images again as other containers, behind the compose profile
`stack`: a database in memory, one Kafka node with a volume of its own, the simulator, two API instances that relay the
same outbox, three workers (one per consumer of events, ADR 144), the panel's server, and an observability container
and an Alertmanager of its own, to which every service exports its telemetry (ADR 216). They share a network of their
own, where they answer to the development names; nothing is published on the host, every container has a memory limit
and none restarts. Its phases, in order:

0. The observability's settings and the alerts' rules, with no stack (`make test-alert-rules`, below).
1. The images are built, and the stack starts on an empty database, which its two migration jobs migrate before the
   services start (ADR 176). Each container of the stack under test that runs one of the project's four images runs
   the very image this run built: the run keeps each image's identifier right after the build and compares every such
   container's with it, at the start and again at the end, after the chaos (`deploy/test/same-images.sh`, ADR 188).
   `make test-web` does the same.
2. The demo data are loaded twice; the second load must change nothing.
3. The examples of the [API guide](api/README.md) run against it as they are written.
4. Its tests: whole paths of money through the rail and the bank, reconciled, sealed and verified; returns and refunds;
   the events of one account in their topic, in the order they were written; a projection rebuilt from
   its topic with the fingerprint it had; an event refused through its retries to its failed topic and reprocessed
   once; the contracts that need the stack (below); the simulator's own answers and faults. Among them, a payment's
   trace (`TraceTest`, ADR 210): a real payment through the simulated rail, once as the relay sends its event at once
   and once with its lane held so that a later event goes first, each found in the stack's Tempo with every span
   required, the request, its statements and the row of the outbox, the relay's message and each consumer, each the
   child of the one before; an exemplar of the money operations' measurement that leads to a trace; and the consumer's
   log line, in Loki, with the trace's identifier. Then every dashboard is checked against the stack (below).
5. The chaos: under load, Kafka, each API instance and the worker of each consumer are killed one at a time, at moments
   drawn from the run's seed, and one relay is frozen past its hold on a lane. Then every entry, hold, payout and batch
   the API answered with a success must have been kept once, every event must be in its topic and valid, every
   consumer must have applied each event once, and the invariants of each of the load's three organizations must hold;
   an evaluation a killed worker left claimed is taken again after a minute in
   the stack under test (ADR 223). The run's summary says how long each of those checks took after the last fault.
6. `make invariants` over every organization, and over one.
7. The simulator is stopped while the ledger is asked to use it, and started again.
8. Last, a record the broker refuses stops its lane until the cause is fixed, and every problem type that only the stack
   can provoke must have been provoked by the run. Then the series (`SignalsTest`, ADR 207): what the services export at
   the end of the run keeps to the cap of series per process and in all; every label is in the [catalogue of signals](operations/signals.md)
   and takes on one metric no more values than the catalogue allows it; every metric exported is in the catalogue; and
   every metric the catalogue names was exported, unless the catalogue says it appears on its first event, and then the
   code still names it.
9. The logs of every service are searched for every value the run used: the stack's secrets, the tokens, passwords,
   cookies and once-shown secrets its tests noted, and the documents and accounts in its database. So is everything the
   services sent the observability container, kept before any sampling as OTLP protobuf and searched as bytes: every
   span with its attributes, every series with its labels and every log record (ADR 215). A value found fails the run,
   named by its log and line, or its file and byte, never by itself (ADR 179). Values of fewer than eight characters and
   plain words are not looked for: they would be found everywhere. Every line the Java services wrote must be one JSON object whose trace identifiers, when it carries
   them, are whole, and every line a consumer wrote while it processed an event must carry them (ADR 9). `make test-web`
   ends with the same check of the logs, after the panel's tests in a browser.

The summary names the run's seed; `SEED=<number>` repeats the chaos's timings, and `STACK_ONLY=<phase>` runs one phase
to look into it. The stack is removed at the end, also when a phase fails; every service's log and state, and the
memory each container used during the chaos, stay in `backend/tests/target/stack`.

Three things make a run differ from another. The chaos's load lasts as long as the chaos, so a faster machine writes more
history, and the checks after it have more to read. The payouts' cutoff stays where the product has it: a run that is under
way at 15:00 in Bogotá, from Monday to Friday, has its payouts cut into a batch at that moment, which a test that was about
to cut them does not expect. And the projection's fingerprint is compared up to a second before, which a transaction that
took longer than that to commit would cross.

## The observability

The objectives, the dashboards and the alerts are code ([observability](operations/observability.md)), and three
commands test them; `make test-stack` runs the first two among its phases.

- `make test-alert-rules` (ADR 212, 216), with no stack and no network, each by the program of its pinned image: the
  collector's settings, with the copy the stack under test adds; Prometheus's settings and rules, with the operating
  windows and with the rehearsal's; the alerts' tests with made-up series
  (`deploy/observability/rules-tests/alerts-test.yaml`), in which every alert fires when its fault is there and stops
  once it ends, and all but three slow-burn alerts are also shown quiet when it is not; Alertmanager's settings; Loki's;
  and Tempo's, which has no check of its own and is started with them: it must answer with its bound on open traces,
  nothing written outside `/data`, and no report of its use.
- `make test-dashboards` (ADR 211) starts a stack under test, loads the demo data and checks every dashboard against it
  (`deploy/test/dashboards.mjs`): Grafana serves each one; every panel has a title, a description and a unit; every
  query parses in Prometheus, names only metrics, labels and values of a label that Prometheus has, and answers with
  data through Grafana. Right after the load, a series appears at its service's next export and a recording at
  Prometheus's next evaluation, so the queries are asked again every five seconds until each holds, for three minutes
  at most. It looks at no picture.
- `make test-alerts` (ADR 213) is the rehearsal of the alerts, a phase of the stack under test that runs only when named
  (`deploy/test/alerts.sh`). The stack runs with the rehearsal's windows, the same recordings over minutes instead of
  hours, and with its services exporting every five seconds and judging their health by shorter thresholds
  (`deploy/observability/windows/rehearsal.yaml` and `rehearsal.env`); the rules and the alerts are the operating ones.
  Under a steady load of money operations (`AlertRehearsalLoadTest`), four rounds provoke faults with what the product
  already has: the simulator stopped, an invariant broken in the stack's database, a consumer's drill and a seal's event
  the topic refuses for its size; the three workers stopped, then started again with events waiting; the database
  frozen under a surge of requests; and the database stuttering. Each alert a round names must fire within seven
  minutes and its notification reach the local test receiver; once the round removes its faults, each must resolve,
  and its resolution reach the receiver, before the next round starts with no alert active and every resolution at
  the receiver (Alertmanager notifies an alert that fires again only once it has sent its resolution). Every alert of
  `rules/alerts.yaml` must have fired. The table of the rehearsal, with each alert's fault and its times, goes into
  the summary and stays in `backend/tests/target/stack/alerts.txt`, and `make invariants` passes after it, in the worker's
  container beside a worker that has just caught up with the load (ADR 221). The memory of every container at the end
  of each round and before and after `make invariants` stays in `backend/tests/target/stack/logs/stats.txt`. It shows
  what happened in the rehearsals made: the notifications reach a receiver on this machine, not a person.

## The deployment rehearsal

`make test-cluster` (ADR 203) deploys the product on a local Kubernetes cluster from nothing and takes it away again,
as the CI does on every change ([cluster](operations/cluster.md)). It builds the images as `make up` does, brings the
environment up with `make cluster-up`'s own command (the cluster, the images loaded into its node, Terraform applied,
every workload waited for by its probes), and then checks, each check running even when one before it failed:

1. `order`: both migration jobs ended before the first pod of a service was created.
2. `workloads`: every workload ready by its probes, and none restarted: the probes leave each service the time it
   needs to start, and the worker needs nothing from the API at its start (they start together here, once the
   migrations ended); every container with its limits, no root, no capability, no escalation, a read-only root,
   seccomp and no account token, every service with its probes; every pod of the node limited to 512 processes, as
   compose limits each container; the namespace admits only restricted pods, and refuses a privileged one.
3. `roles`: each service connects to the database as its own role, and none as another.
4. `replicas`: the movements projection's two replicas are members of one consumer group, and Kafka splits the
   partitions of its topics between them, none idle, as Kafka's own tool describes the group.
5. `demo`: `make demo ON=cluster` twice, through the entrance; the second load changes nothing.
6. `invariants`: `make invariants ON=cluster`, every invariant of every organization holding, none left unevaluated.
7. `guide`: the [API guide](api/README.md)'s examples, as written, against the entrance over HTTPS.
8. `https`: as a browser on the machine, through the entrance: strict transport on the panel and the API, both cookies
   Secure under the `__Host-` prefix, no plain HTTP, the panel's own forwarding of the simulator's API and of the
   API's paths (its resolver, and each Service by its full name; the latter through a port kubectl forwards, as the
   entrance sends those paths to the API itself), and the sign-in recorded from the machine's address, a forged
   `X-Forwarded-For` not travelling (the proxy the API trusts).
9. `telemetry`, with `CLUSTER_OBSERVABILITY=on`, as the CI runs it (ADR 217): the observability inside the cluster
   received a movement's whole trace (the API's request, the relay's message and the consumer, from the API and the
   worker) and the signals of every objective (the money operations' latency buckets, the delivery delay, the jobs'
   states, the five objectives recorded). Without it, the check says it was skipped.
10. `secrets`: no object of the namespace that is not a Secret (manifests, ConfigMaps, the containers' environments),
    nor the release Helm keeps, carries the value of a secret.
11. `policies`: the network policies are enforced. A pod that is none of the product's reaches the entrance, but
    neither PostgreSQL, Kafka nor the API; one with the worker's labels reaches PostgreSQL, Kafka and the simulator,
    but neither the API nor a private address on the webhooks' ports. With the observability on, the worker's reaches
    the collector's OTLP port and the outsider does not.
12. `guard`: the same chart and images, with the example secrets under a Secret of another name and an environment
    that is not local, never get ready, and each says why (ADR 160).
13. `budgets`: the disruption budgets hold. Of the API's two pods, one is evicted, as a node's drain evicts it, and
    the other's eviction is refused while the first one is away.
14. `kills`: one pod of each workload killed at once; each comes back by itself, the guide runs again through them,
    and every invariant holds, the movements projection matching the ledger: the worker's replicas applied no event
    twice.
15. `chaos`: the [chaos experiment](operations/chaos.md) that kills an instance of the API, with a small load through the
    entrance: that its command runs, and that the money and the events are whole after it (ADR 268).
16. `logs`: the logs of every workload, saved into the reports, carry none of the values the run used (ADR 179).

Last, also when a check failed or the run was interrupted, `down` destroys everything with `make cluster-down`'s
command and checks that nothing of the cluster is left: no container, network, volume or context, Docker's networks
and volumes as they were, nothing written into the machine's home. The summary is in
`backend/tests/target/cluster-summary.txt`; each check's report and every workload's log, in
`backend/tests/target/cluster`, and when a check failed, the node's own containerd and kubelet logs, in its `node`
folder. `sh deploy/test/cluster.sh check <check>...` runs some checks against a cluster that is up, without bringing it
up or down.

Each of these pieces, taken away alone, makes the rehearsal fail, and says where:

| Taken away | Caught by |
| --- | --- |
| The migrations as hooks before the services | `up`: the simulator's migration fails, the ledger's roles not prepared yet, and the job is named with its last lines; `order`, on a cluster up that way |
| A secret's reference (the API's database password written into its manifest instead) | `secrets`: the value found in the Deployment, its ReplicaSet, its pods and Helm's release |
| A readiness probe | `workloads`: the containers without one, named |
| The network rule that lets the API reach the database | `up`: the API does not stay up, its connection to the database timed out |
| An image's load into the node | `up`: the pod that cannot start, named with its image, within seconds |
| The cluster's network's removal | `down`: the network the cluster left, named |

## The changes of version

`make test-versions` (ADR 233) rehearses the changes of version of the blue-green form
([versions](operations/versions.md)) on a local cluster, from nothing to nothing. It builds the images as `make up`
does and the rehearsal's versions (`deploy/test/versions`: this machine's API image with an agent that brings a fault
the local environment alone lets switch on, and a migration of its own), brings the cluster up in the blue-green form
with the analyses' short windows, loads the demo data and starts a steady load of operations that move money through
the entrance, which runs until the end. `policies` checks first that only Argo Rollouts' controller reaches the
observability's Prometheus. Then one change per case, each with its checks:

- (a) a good version with a migration that only widens the schema. `a-switch`: the change held, both analyses passed
  and every service switched. `a-panel`: with the API switched and the panel not yet, a session opened through the
  panel of the version before reads every published read without a parameter in its path through it, now answered by
  the new API, as before, and writes once. `a-single`: meanwhile, `make projection-rebuild ON=cluster` refuses to run. `a-requests`: no operation of
  the load failed. `a-schema`: from the migration to the switch, the version before answered the entrance on the new
  schema with no server error.
- (b) a version whose operations each take a second. `b-change`: the analysis before failed on the money's latency,
  and the version before serves. `b-entrance`: the broken API answered no request of the entrance, by what each
  version's pods recorded. `b-requests`: no operation of the load failed. `b-worker`: what the broken version's worker
  applied while it lived, beside the serving one (ADR 230), and that it was gone after the change was undone.
- (c) a version that answers 503 to every POST through the entrance, and well to the checks' own. `c-change`: the analysis before passed, the
  traffic switched, the analysis after failed, and the traffic went back by itself. `c-detection`: how long until it
  was seen and until the traffic was back, how many operations of the load failed meanwhile, and none before or after
  (the command looks every 2 s, so the time the broken version served is taken 3 s wider at each end).

After each case, with the load paused: `standstill` (nothing it sent on its way), `invariants` (every invariant of every
organization, the movements projection matching the ledger line by line) and `events` (no event in the outbox or behind
in a group, none put aside, and, by worker and version, how many each applied and how many it found applied already:
none twice). What the load's last operations set off goes on for a few seconds after its pause, as the bank's answers
to a batch of payouts: `events` asks the outbox until it is empty, then Kafka until every group has caught up, a minute
at most each. The node's memory is sampled during each change, and the product's series during case (a). Last, also
when a check
failed, `down` destroys everything and checks that nothing is left.

`VERSIONS_CASES` names the cases (`a b c` by default; the CI runs `b`, ADR 235). On a cluster that is up in the
blue-green form with the rehearsal's windows, `VERSIONS_CASE=a|b|c` runs one case with a load of its own and leaves the
cluster as it found it; `VERSIONS_HALFWAY=migration|controller|image` runs a change that cannot go on (its migration
fails, the controller is away, one of its images is missing) and requires it to end with 2, say what happened, and
leave the version before serving with its schema as it was. The summary is in
`backend/tests/target/versions-summary.txt`, each check's report and each change's output in
`backend/tests/target/versions`.

Each defence, taken away alone with `VERSIONS_BITE`, makes its check fail:

| Taken away | Caught by |
| --- | --- |
| The analysis before (`no-before`) | `b-change`: the broken version took the traffic; `b-entrance`: it answered the entrance |
| The analysis after (`no-after`) | `c-change`: the change ended as held, and the traffic did not go back; `c-detection` |
| An indicator, the money's latency measured as always met (`always-true`) | `b-change`: both analyses passed the slow version; `b-entrance`: it answered the entrance; `b-worker`: its worker serves |
| The rule of the migrations, a migration that renames a column the version before writes (`migration`) | `a-schema`: the version before answered the entrance with server errors on the new schema; and every check of case (a) that needs the change to hold |

## The contracts

`make test-contracts` (ADR 142) compares what the branch publishes with what main publishes: the OpenAPI document with
oasdiff, which fails on an incompatible change that [api/declared-changes.md](api/declared-changes.md) does not declare,
and each version of the events' schemas, which may only gain optional fields unless
[events/declared-changes.txt](events/declared-changes.txt) declares the change with its reason.
`CONTRACTS_BASE=<commit>` compares with another base. Beside it:

- `make openapi` writes `docs/api/openapi.json` from an API and a database of its own; the stack's tests check that the
  API serves exactly that file.
- Every event the tests' publisher (`TestEvents`) takes from the outbox is validated against its schema, and so is
  every record of the full stack's six topics of facts at the end of its chaos (`ChaosTest`).
- A run of every set fails when a problem type of [api/problems.md](api/problems.md) was never provoked (except the
  ones only the full stack provokes, and `access-denied`, which no request reaches today, ADR 142) or when the API
  answered one the catalogue does not have; and the catalogue and the code must name the same types.
- Both examples of verification in [events/webhooks.md](events/webhooks.md) are run against a real delivery.
- An architecture test keeps each module within its boundaries and each module's SQL within its own schema.

`make test-previous` (ADR 227) keeps the rule of the migrations: each one leaves the version before working, since a
change of version runs it while that version serves. When a file of the migrations changed since the version before,
it creates a test database, brings it to this version's schema with this version's migration jobs
(`ThisVersionSchemaTest`), and runs on it the version before's own smoke tests, from its own commit: every operation that
moves money, the chart of accounts, holds, pricing, payments, payouts, webhooks, reconciliation, tokens and reports.
The version before is `PREVIOUS`: `origin/main` on a branch, and on main the commit main was at before the push. When
no migration changed between them, nothing runs. Its summary is `target/previous/backend/tests/target/previous-summary.txt`.

## The official ISO 20022 schemas

The messages of the rail, the bank and the settlement follow the structure of ISO 20022. They are validated against the
official schemas only when a person downloads those schemas (ADR 145, ADR 153): `make test-iso20022
ISO20022_SCHEMAS=<folder>` writes one example of each message with the services' own writers and validates it against
the official schema of its exact version, taken from that folder, which stays outside the repository. Without the
folder the check tries the official archive, which today refuses automated downloads: the check then fails and says
so; it never passes without validating. Neither the CI nor any other check of the repository validates against them.

## The panel

`make test-web` (ADR 146, 147) runs the panel's unit tests in its tools' container, with their coverage, and then the
panel in a real browser: Chromium from the Playwright image of the version `web/package.json` pins, against the stack
under test with its demo data, created for the run and removed at its end. `make test-web-unit` runs the unit tests
only, with no stack. `PLAYWRIGHT_ARGS` passes arguments to Playwright, such as a file or `--grep`.

- **Unit tests** (Vitest, `web/src/**/*.test.ts`): money and its parsing, rates and delays, formats, the name a
  download is saved under, the decisions a screen takes from an answer, a write asked for twice while on its way, what
  the panel's texts say of the product and that what they count agrees with its number, and that the lists of routes
  and dialogs the browser walks are the router's and the code's.
- **The paths** (`web/e2e/flows.spec.ts`): signing in; a wallet that receives a payment through the simulator, seen on
  the dashboard and in its trail, refunded, and a payout requested with its batch closed; an adjustment proposed by one
  person and approved by another; a token whose secret is shown once; the ledger sealed and verified; a viewer who sees
  no action they cannot do; a person who changes their own password and signs in with the new one.
- **The edge cases** (`web/e2e/edge-cases.spec.ts`), one test each: a double click and a double submit; a slow and a
  fast network; a lost answer and the client's retry with the same key; answers out of order; two tabs at once, also
  with the session changed in one of them; a session that ends, told apart from a permission the role lacks.
- **The mechanical check** (`web/e2e/layout.spec.ts`): every route, every dialog and the states of every screen that
  reads (loading, error and no permission, and empty for a list), at 1280, 1440, 1920 and 390 pixels wide and in every
  language of the panel, measured in the DOM: nothing comes out of its box or out of the window, except what scrolls,
  is cut with an ellipsis or is read only by screen readers on purpose, listed in the check with its reason. Each route and dialog also passes the automated accessibility check (axe) with
  no finding of serious or critical impact, no code of the API is shown as it came, and the browser refuses nothing
  under the panel's content security policy.
- **The panel's security** (`web/e2e/security.spec.ts`): the headers of the panel's pages and of the API's answers
  through it, strict transport only over HTTPS, the sample account named as synthetic on a local stack and keeping the
  demo's password, and a name made of HTML shown as text.
- **The passive scan** (`deploy/test/scan.yaml`, ADR 183), after the browser: ZAP spiders the panel's web server, sends
  the plan's requests (the panel's pages, the API's public answers and its refusals, the simulator's console), checks
  each answer's status, and reads every answer with its passive rules only, sending no attack. Any alert left,
  informational ones included, fails the run; an accepted one is filtered in the plan with why and its review date
  (ADR 182). ZAP runs on a network of its own that reaches the web server only, nothing outside the machine.
  `make test-scan` runs the scan alone.
- **A small load** (ADR 268), after the scan: [the load](performance/README.md)'s own command for a few seconds, to see
  that it runs, with the checks of the money after it. Nothing judges how long anything took.
- **The logs** (ADR 179), last: the logs of every service of the stack are searched for every secret, cookie, document
  and account the run used, as at the end of `make test-stack`.
- **The documents** (`web/e2e/documents.spec.ts`, ADR 274), which need no stack (`make test-documents` runs them alone):
  every diagram of the documents is drawn, in both themes, and fits in a column of text; and in every drawing and chart, in
  both themes, the box of each text is measured: none comes out of its canvas, out of the box it was put in, or lies on
  another.

No test retries; a failure keeps its trace and report in `web/test-results`. The mechanical check measures, it does not
judge: a screen can pass it and still read badly, and an automated accessibility check finds only part of what makes an
interface accessible.

## The captures

`make captures` (ADR 276) makes the panel's pictures, the front page's GIF and a video. A script, `web/captures`, drives the
panel in the browser of its tests, against the stack under test with its demo data, created for the run and removed at its
end; and FFmpeg turns what the browser saw into files, in `target/captures/<language>`. Two runs make the same files.

- `make capture SCENE=<scene>` makes one alone. The pictures are `dashboard`, `payment`, `t-accounts`, `settlement`,
  `reconciliation`, `difference`, `health` and `simulator`; the GIF is `payment-arrives`; and the video, `tour`.
- `CAPTURE_LANGUAGE` (`en`) is the language of the panel, and of the file of `web/captures/texts` with the words of the films
  and of the documents that show the captures. `CAPTURE_THEMES` (`light,dark`) are the themes: the panel has only the light
  one, so both give the same file, and there is one of each.
- The pictures and the GIF that came out different from those in `docs/captures` take their place, and the manifest there
  says the commit that they come from: so, only when there is nothing else to commit. The video is never kept.
- The video is measured as it is made: its size and how long it is, that it is never black, and that in the middle of each of
  its parts it shows the picture that the script took for it.

`make test-web`, and with it the CI, runs one scene before its tests, to see that the script runs. It keeps no picture, and
compares none.

## Static analysis

`make lint` (ADR 148) runs every check, each a pinned tool in a container or a few lines of the script, but for
`docker compose config` and Terraform, which run on the host (Terraform from `bin/`); any warning fails it but one, the
cloud's prices more than 180 days old. Every check runs
even when one before it failed, and the end names those that failed; `LINT_ONLY=<check>,...` runs some of them.

- `java`: the backend, its tests and its benchmarks compiled with every warning of the compiler (`-Xlint:all`) and with
  Error Prone, warnings as errors. Every other build of the backend fails on a warning of the compiler as well.
- `format`: the Java sources against palantir-java-format, through Spotless. `make format` writes it, and the panel's
  format too.
- `panel`: TypeScript in strict mode over the panel, its configuration and its tests; ESLint, with no warning allowed;
  and Prettier's format.
- `dockerfiles` (hadolint, and the bases of the images this project builds: every `FROM` of a registry's image pinned
  by its digest, and named as `compose.yaml`'s `x-base-images` names it, ADR 187), `compose` (`docker compose config`
  over every profile), `workflows` (actionlint), `links` (lychee: the repository's own links and their anchors, without
  the network) and `openapi` (Spectral's rules for OpenAPI, over `docs/api/openapi.json`).
- `chart` (`make chart` runs it alone, ADR 193): the chart in `deploy/chart`, without a cluster, drawn with four sets
  of values (the least a deployment must give, every feature on, the local cluster's example, and every feature on in
  the blue-green form). `lint`: `helm lint --strict`; `schema`: each set drawn, which checks it against
  `values.schema.json`; `kubernetes`: every manifest drawn but Argo Rollouts' (Rollout and AnalysisTemplate), which have
  no schema among Kubernetes', against the schemas of Kubernetes 1.37.0, the version the local cluster runs
  (kubeconform, strict); `templates`: the chart's own tests of its templates (helm-unittest, `deploy/chart/tests`), with
  its default values, with everything on and with invalid values, each
  refused with the message that names it; `security`: Trivy's review of good practices over every manifest drawn.
  Helm and helm-unittest run from an image of the project built from the archives their projects publish, each
  checked against its checksum (`deploy/chart-tools`); the schemas are read from one commit of their public repository
  and kept under `target/chart`. `sh deploy/test/chart.sh <folder>` checks a copy of the chart instead.
- `terraform` (ADR 197, 253): the Terraform of both environments, the local cluster's and the cloud's, in
  `deploy/terraform`, without a cluster and without an account. `format`: `terraform fmt -check`; `validate`: each
  environment and its modules with the providers its lock file pins; `security`: Trivy's review of misconfigurations,
  the cloud's with the values of each size; `opentofu`: OpenTofu's own validation of a copy, without the lock files, from
  an image of the project built from OpenTofu's published one (`deploy/opentofu`).
- `cloud` (ADR 253, 254): what `make cloud-test` checks, in a container with no network, and that the document of
  [what the cloud would cost](operations/cloud-cost.md) says what the code and the saved prices come to. It warns, without
  failing, when the prices are more than 180 days old.
- `figures` (ADR 258): every figure and chart of the documents of [the measures](performance/README.md) is the one that
  the data kept of the runs give, and their prose holds no other number, but what they say was given; the front page's,
  too.
- `diagrams` (ADR 273): the documents' diagrams that come from the code are what the code gives today
  (`make diagrams` writes them), and every name that the others use is where they say it comes from.
- `front-page` (ADR 272): the make targets that the documents name, but for the decisions, exist, and so do the addresses
  and the ports that the front page names; every number of the front page is in a paragraph, an item or a row that links
  where it comes from; every picture of the documents has its text; the front page is read in five minutes; and the drawings
  are light, run nothing and have their dark theme.
- `captures` (ADR 277): the files in `docs/captures` are those of its manifest and those that the documents show, with the words
  that `web/captures/texts` has for each; none weighs more than 200 kB, or 1 MB a GIF, nor all of them more than 4 MB; none has
  anything but its picture inside; and a GIF lasts fifteen seconds at most, and stays three at its last picture.

A warning is fixed in the code. ADR 148 lists the suppressions it allows, each with its reason.

## Coverage

`make coverage` (ADR 149) runs every set of `make test` with JaCoCo's agent in the one JVM of the tests, then the
panel's unit tests with Vitest's coverage, and writes from both the table below: the lines and branches of each module of
the backend, of the whole backend and of the panel's unit tests. On the front page it writes the money core's total. Only the
money core (ledger, payments, payouts, pricing and reconciliation) has thresholds, of lines and of branches, in
[coverage-thresholds.txt](../deploy/test/coverage-thresholds.txt), and `make coverage` fails when one of its modules
measures below its own. After a run, JaCoCo's report, module by module and line by line, is in
`backend/tests/target/site/jacoco-aggregate/index.html`.

Coverage says which lines and branches the tests ran, not that the tests checked what they do. The tests of the full
stack and the panel's tests in a browser run the services in containers of their own and are not measured; the panel's row
counts its unit tests only.

<!-- coverage:start -->
| Part | Lines | Branches | Threshold (lines / branches) |
| --- | ---: | ---: | --- |
| ledger (money core) | 93.6 % | 76.5 % | 90 % / 75 % |
| payments (money core) | 91.4 % | 73.2 % | 90 % / 70 % |
| payouts (money core) | 91.5 % | 71.6 % | 90 % / 70 % |
| pricing (money core) | 99.3 % | 92.1 % | 95 % / 90 % |
| reconciliation (money core) | 92.7 % | 73.3 % | 90 % / 70 % |
| accounts | 97.6 % | 89.1 % | none |
| common | 86.8 % | 70.6 % | none |
| identity | 96.1 % | 80.2 % | none |
| ledger-api | 76.9 % | 66.9 % | none |
| ledger-worker | 25.2 % | 22.1 % | none |
| rail-simulator | 20.4 % | 15.2 % | none |
| webhooks | 93.1 % | 74.4 % | none |
| backend, every module | 77.9 % | 62.5 % | none |
| panel, its unit tests | 4.6 % | 2.9 % | none |
<!-- coverage:end -->

## Dependencies, licences, secrets and images

`make audit` (ADR 150) runs six checks, each a pinned tool in a container or a few lines of the script;
`AUDIT_ONLY=<check>,...` runs some of them. A known vulnerability of high or critical severity breaks it, with a fixed
version published or not; medium and low ones do not, and GitHub lists them as Dependabot's alerts. A finding is fixed
by updating what brings it, or excepted in `.trivyignore.yaml` with why and a review date, at most three months ahead
for a vulnerability and a year for a licence (ADR 182).

- `exceptions`: every exception of `.trivyignore.yaml` has its statement and its review date (`expired_at`), every
  alert the passive scan accepts (`deploy/test/scan.yaml`) its reason and its review date, and every update Dependabot
  holds back (`.github/dependabot.yml`) its reason and the date it is reviewed by; none is past its date. No Dockerfile
  upgrades its base's packages, and a package one adds is a fix its base lacks yet, right under a `# fix:` line that
  names what it closes and its review date, at most three months ahead (ADR 187).
- `dependencies`: Trivy over the poms and the panel's lockfile, for known vulnerabilities of high or critical
  severity.
- `licences`: Trivy over the backend's dependencies and the panel's installed packages, for licences of its forbidden
  and restricted categories. The licences accepted because they do not bind this project's own are in
  `.trivyignore.yaml`, each with its reason.
- `secrets`: gitleaks over the whole history of every branch, and over the changes not committed yet. What it flags
  that is no secret is allowed in `.gitleaks.toml`, each with its reason.
- `images`: the four images of the product (API, worker, simulator and panel), written to files by `docker save` and
  read by Trivy (never through the Docker socket), for known vulnerabilities of high or critical severity.
- `inventory`: the inventories of components `make sbom` writes (ADR 189), against NOTICE: every package found in an
  image has its line in NOTICE's list of the images' packages, every line there names a package some image carries,
  and every licence of that list that asks more than keeping a notice is accepted in `.trivyignore.yaml`.

Trivy downloads its database of vulnerabilities when it runs (public, no account) and keeps it in a volume of the
project; it reads the dependencies' poms from the project's Maven repository, which compiling the backend fills first,
and never asks Maven's public repositories. A finding is a fact of the day the check ran: a dependency can become
vulnerable without any change here.

## The CI

`.github/workflows/ci.yml` (ADR 150) runs on every push to any branch, on every pull request and by hand, and its jobs
run, each after `make ci-images-load` (below), the make targets above, one job each for `make lint`, `make coverage`,
`make test-stack`, `make test-contracts` (against main) with `make test-previous`, `make test-web`, `make audit`,
`make test-cluster` and `make test-versions` (the case of a version broken from birth, ADR 235). The jobs run side by side, each within its own time limit, with read access
to the repository only and no secret. Between runs, the CI keeps Maven's repository and the images `compose.yaml` pins
(`make ci-images-save` writes them to a folder, one file each, and `make ci-images-load` loads them back), but for the
observability image in the full stack's job, whose run pulls it while it builds the images (ADR 222); only main's runs
write them, every run reads them (ADR 224). The image of the local cluster's node is not one of them, and the two
rehearsals download it at every run (ADR 195).

When a job fails, it keeps its reports for five days as artifacts of the run: the tests' reports, the stack's logs, the
contracts' reports and the browser's traces. The jobs that run a stack or a cluster keep their summary, with the time of
each step, with every run that was not cancelled, passed or failed: the full stack's, the panel's, and the two rehearsals',
with their reports and the workloads' logs. Each of those summaries notes the runner's own speed, measured by what
does not depend on the product's code (a fixed count in the shell, before anything else runs, and Kafka's first start):
two runs are compared by it
before a difference between their times is read as the code's (ADR 237). The core's job keeps the time of each class of
tests the same way. The audit's job keeps the inventories of components it wrote for thirty days.

GitHub's code analysis of the Java, which it reads as it is compiled (ADR 275), and of the TypeScript runs in a workflow of
its own (`codeql.yml`), on the push of every branch but Dependabot's, and its alerts on a branch are fixed before main moves
to it (ADR 271); the check against the official ISO 20022 schemas runs in another (`iso20022.yml`), by hand only. Main
requires neither. The release of a version's images (`release.yml`, ADR 194) runs by hand only, on the tag of a
version, and has never run.

A change reaches main only after the CI passes on its branch, and main moves by fast-forward to it.

What takes long or judges a machine runs by hand alone: the rehearsal of the alerts; the cloud environment's bites; two of the
three changes of version; and the load, the benchmarks, the chaos and the database that goes back, of which the CI only runs a
small load and a short experiment, to see that the commands work (ADR 268).

## Adding a test

- A guarantee of the database: add its case to the schema's class in `tests/guarantees` (`IdentityCases`, `LedgerCases`
  and so on); the inventory test names any guarantee that has none.
- A property: a method with `Property.of(name, generator).cases(normal, soak).check(...)`, whose generator draws from
  the case's random.
- A concurrency scenario: `Concurrency.round(name, threads, operations, operation)` inside a loop of
  `Concurrency.rounds()`.
- An edge case: one test method in `tests/edgecases`, tagged `edge-cases`.
- A security control: a test in `tests/security`, tagged `security`, that fails if the control is taken away, and its
  row in [security/controls.md](security/controls.md).
- A path through the real services: a test in `tests/stack`, tagged `stack`, that makes its own organization through
  the API (`TestOrg`) and waits for conditions, never for a fixed time.

## Test dependencies

JUnit and AssertJ, in the versions Spring Boot's parent manages; json-schema-validator, for the events' schemas;
ArchUnit, for the boundaries of the modules; and Spring's test support, whose stand-ins of a request try a security
filter alone. The panel's: Vitest, Playwright and axe-core, and Mermaid's small edition, which draws the documents'
diagrams in the tests' browser. The static checks and the
coverage: Error Prone, Spotless with palantir-java-format and JaCoCo, downloaded by Maven; ESLint, typescript-eslint and
Prettier, with the panel's tools; and hadolint, actionlint, lychee and Spectral, as images. The chart's: Helm 4.3.2 and
helm-unittest 1.3.0, in the project's own image of them (`deploy/chart-tools`, where a new version changes its URL and
its checksum), kubeconform 0.8.0, as an image, and the JSON schemas of Kubernetes' objects it downloads, from one commit
pinned in `deploy/test/chart.sh`, with Trivy's review. `make audit` and `make sbom`: Trivy and gitleaks, as images. The
passive scan: ZAP, as an image. The captures: FFmpeg, as an image, pinned in `deploy/captures/captures.sh`. They are
used only by the tests, the checks, the inventories of components (`make sbom`) and the captures, and are listed with
their licences in [NOTICE](../NOTICE), with the images of the checks' tools (oasdiff, curl and the browser's).
