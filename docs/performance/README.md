# The product, measured

How long the product takes to answer, what it uses and what gives way first, measured on one laptop by the commands at the
end of this page. They are measures of that machine, on the days they were taken, with simulators in the place of the rail and the bank:
they say nothing of another machine, nor of a production of any size.

Each figure and each chart of this page is written from [the data kept of the runs](data) by `make figures`, and
`make lint` fails when the page says one that the data do not give
([ADR 258](../adr/0258-the-figures-their-raw-data-and-the-machines-sheet.md)).

<!-- given: 100 requests; 100 were; 100 transfers; 99 of; 400 requests; 600 requests; 600 a -->

## In short

On <!-- figure: load/machine taken day -->2026-12-08<!-- end -->, with the code of commit <!-- figure: load/machine commit commit -->`e897e48`<!-- end -->:

- **Five minutes at 100 requests a second.** Half of the transfers were answered within <!-- figure: load/sustained operations.transfer.p50 -->6.8<!-- end --> ms,
  and 99 of each 100 were within <!-- figure: load/sustained operations.transfer.p99 -->14.9<!-- end --> ms. Of the <!-- figure: load/sustained requests.count -->30,005<!-- end --> requests
  that the run sent, <!-- figure: load/sustained requests.failed -->0<!-- end --> failed.
- **A minute at each step.** At 400 requests a second the product kept its five objectives, and 99 of each 100 transfers
  took at most <!-- figure: load/steps-400 operations.transfer.p99 -->63<!-- end --> ms. At 600 a second it broke one: the
  consumer that writes the movements stayed behind the events, and the reconciliation's went past a hundred too.
- **What gave way first was one thread**, the one of that consumer: at 600 a second it hardly ever ran out of events to
  apply. The disk and the processors were not far behind.
- **After every run the money was whole.** No balance was below what it may be, every entry and every currency balanced,
  the projection matched the ledger, and each event had one effect. That is what these runs exercised; it does not say that
  nothing else can happen.

## The machine

<!-- figures: machine -->

| What | Which |
| --- | --- |
| Processor | Intel(R) Core(TM) i9-14900HX, 24 logical processors |
| Memory | 24,030 MiB, 19,078 MiB of them available as the load began |
| Disk | 1,006 GiB, ext4, 729 free |
| System | Ubuntu 24.04.4 LTS, Linux 6.6.87.1-microsoft-standard-WSL2 (WSL 2, a virtual machine of Windows: its disk is a file there) |
| Docker | Engine 29.1.3, which may take every processor and all the memory |
| Beside the product | no other container |

<!-- end figures -->

Nothing else of this project ran. k6, which sends the load, ran on the same machine and took its part of it: at 600 requests
a second, <!-- figure: load/steps-600 containers[load].processors.mean -->0.52<!-- end --> processors. The day before, when the core was measured, and the load without
[what the figures asked for](#what-the-figures-asked-for), <!-- figure: before/machine otherContainers.running -->3<!-- end --> other containers were up, idle.

The clock of that virtual machine was slow while the load ran: in the sustained load it lost <!-- figure: load/sustained clock.share percent -->2.9 %<!-- end -->
of the time, and the system gave it back in <!-- figure: load/sustained clock.jumps -->9<!-- end --> jumps, <!-- figure: load/sustained clock.seconds -->9.1<!-- end --> s in all. The jumps are taken out of the
figures ([ADR 258](../adr/0258-the-figures-their-raw-data-and-the-machines-sheet.md)). The rest is not: each time is short by
about that share, and each rate is high by as much.

## How it is measured

<!-- given: 300 requests; 20 a -->

- **What is loaded** is the full stack under test (`make test-stack`), its containers and their limits: two instances of
  the API, three workers, the simulator, PostgreSQL and Kafka, with the observability on. Three things change: the
  database; the observability, which keeps no copy of the telemetry before its sampling; and the Java services, each of
  which writes the log of its garbage collector. The database is durable, as a ledger's must be, so each commit waits for
  the disk. As in that stack, the limit on how often one token may ask, which the product ships at 300 requests that come
  back at 20 a second, is out of the way: four tokens send every request but the payments, which go to the simulated rail.
- **The load** comes from k6: through the API, with a token of each of four organizations of a hundred customers' wallets
  and two merchants', and through the simulated rail for the payments. An operation starts when its time comes, whether or
  not the ones before it were answered, and a capture once its hold is answered: a slow answer shows as a slow answer. Of
  each hundred, seventy are manual entries between two wallets (the transfers of these figures), five are holds and five
  their captures, five are payouts, ten are payments that arrive through the simulated rail, and five are reads
  ([ADR 257](../adr/0257-the-loads-scenarios-and-the-objectives-as-their-thresholds.md)).
- **What judges a run** is the product's own [objectives](../operations/objectives.md), read from the rules that Prometheus
  evaluates.
- **What is checked after it**, once every event has been applied: that every entry balances, and each currency; that no
  balance is below its limit, and each is the sum of its lines; that the projection is the ledger's lines; that every event
  was published and applied, and no line told by two; that every manual entry is the answer kept under an idempotency
  key; and the product's nine
  [invariants](../invariants.md).
- **What it leaves** in `target/load`, which git ignores: each request, with when it ended, how long it took and what
  answered it; what each container and the database did, second by second; and the machine's sheet (`make machine`). What
  is kept in [data](data) is the summary of each run, with the SHA-256 of the largest files it was made from.

## The scenarios

<!-- figures: scenarios -->

| Scenario | Requests | Failed | A transfer: p50 | p95 | p99 | The slowest | Objectives kept |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Sustained | 30,005 | 0 | 6.8 ms | 11.2 ms | 14.9 ms | 59.8 ms | all five |
| Spike | 13,247 | 0 | 6.7 ms | 9 ms | 12.8 ms | 49 ms | all five |

<!-- end figures -->

The times are a client's, from when it sends its request until it has the whole answer. The sustained load lasts five
minutes; the spike multiplies its own by four for half a minute, and goes back.

![The spike, second by second](charts/spike.svg)

## Step by step, until an objective breaks

A minute at each step, on the same stack, until the product no longer keeps one of its objectives.

<!-- figures: steps -->

| Requests a second | Requests | Failed | A transfer: p50 | p95 | p99 | Commits a second | The log on its way to the disk | Objectives kept |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 100 | 6,004 | 0 | 6.7 ms | 9 ms | 11.9 ms | 1,119 | 23 % of the time | all five |
| 200 | 12,004 | 0 | 9.6 ms | 17.4 ms | 46.2 ms | 2,132 | 56 % of the time | all five |
| 300 | 18,005 | 0 | 8.9 ms | 12.3 ms | 27.1 ms | 2,971 | 61 % of the time | all five |
| 400 | 24,006 | 0 | 9.2 ms | 14.3 ms | 63 ms | 3,461 | 68 % of the time | all five |
| 600 | 36,004 | 0 | 14.4 ms | 57.2 ms | 196.5 ms | 3,870 | 76 % of the time | all but `event-backlog`: 41.2 % of 99.5 % |

<!-- end figures -->

![How long a transfer took, step by step](charts/steps.svg)

## What gave way first

<!-- given: 600 requests -->

**The consumer that writes the movements.** Whoever asks for an account's movements reads them from a projection, and a
single thread writes it, from the ledger's events. At 600 requests a second that thread hardly ever runs out of them, and
they wait for it: up to <!-- figure: load/steps-600 backlogMax.movements-projection -->161<!-- end --> were seen at once, when from a hundred on the product's objective counts a consumer as
behind. It was late, but not later and later: it applied <!-- figure: load/steps-600 signals.events.consumed.movements-projection.applied -->65,606<!-- end --> events in that minute, and
the last of them <!-- figure: load/steps-600 caughtUpSeconds -->1.2<!-- end --> s after the load.

![The events that waited for a consumer, at most, step by step](charts/backlog.svg)

What it did with its time, as a flight recording saw it in a run of its own at that rate (`make load-profile`, which gives
the Java services more memory). They are samples, so the shares are rough:

<!-- figures: consumer -->

| What the thread does | Of its time |
| --- | --- |
| It runs | 30.4 % |
| It waits for the database's answer to a statement | 29 % |
| It waits for the database to commit, which is for the log to reach the disk | 22.2 % |
| It waits for Kafka to note how far it has read | 9 % |
| It waits for an event | 3.6 % |

<!-- end figures -->

Most of it goes in waiting for one answer after another, of the database and of Kafka. One statement for the movements of
a whole read, and more threads for the consumer, were not tried
([the roadmap](../roadmap.md#known-limits-and-what-would-lift-them)).

**The disk and the processors were not far behind.** A transaction is over when the log of what it did is on the disk
(PostgreSQL's WAL), and the log goes there in one trip at a time; a trip takes with it every transaction that was waiting.
At 600 requests a second there were <!-- figure: load/steps-600 database.commitsPerSecond -->3,870<!-- end --> commits a second,
which went in <!-- figure: load/steps-600 database.walSyncsPerSecond -->1,058<!-- end --> trips of <!-- figure: load/steps-600 database.walSyncMs -->0.72<!-- end --> ms each: most of every
second, some trip was on its way.

![The time the database's log was on its way to the disk](charts/wal.svg)

What the database's busy sessions were waiting for in that step:

<!-- figures: waits -->

| What a busy session waits for | Of the time of the busy ones |
| --- | --- |
| Nothing: it runs | 30 % |
| Its client, in the middle of a transaction (`Client:ClientRead`) | 24.6 % |
| Its turn to write the log, or that another write it (`LWLock:WALWrite`) | 24.5 % |
| Another transaction, over the same row (`Lock:transactionid`) | 5.9 % |
| The disk, to keep the log (`IO:WalSync`) | 4.8 % |

<!-- end figures -->

Of the <!-- figure: load/machine processor.logical -->24<!-- end --> processors that the machine has, the containers took <!-- figure: load/steps-600 containers processors -->17.9<!-- end --> together, on
average: the database <!-- figure: load/steps-600 containers[stack-database].processors.mean -->6.22<!-- end -->, the observability <!-- figure: load/steps-600 containers[stack-observability].processors.mean -->4.22<!-- end -->, one instance of the API <!-- figure: load/steps-600 containers[stack-api].processors.mean -->2.27<!-- end -->
and the other <!-- figure: load/steps-600 containers[stack-api-2].processors.mean -->2.27<!-- end -->.

**The observability is part of it.** It is one container beside the product. At 400 requests a second it took <!-- figure: load/steps-400 containers[stack-observability].processors.mean -->0.35<!-- end -->
processors, on average. At 600 requests a second it took up to <!-- figure: load/steps-600 containers[stack-observability].processors.max -->7.8<!-- end --> processors at once.

**Inside the API**, the processor's time goes mostly to what carries a request, and little of it to the product's own code.
The recording of the API's first instance, in the same run, took samples of what its threads were running, and each
counts once, for the innermost code in it:

<!-- figures: parts -->

| Whose code it was running | Of the samples |
| --- | --- |
| Spring's own | 37 % |
| The telemetry's: the traces, the metrics, and the proxies that observe each query | 23.8 % |
| Tomcat's, the web server | 7.8 % |
| The product's own | 7.4 % |
| PostgreSQL's driver's | 6.6 % |
| Hibernate's | 5 % |
| What reads and writes JSON | 4.8 % |
| Kafka's producer's | 3.2 % |
| Spring Security's | 2.2 % |
| Any other | 2.2 % |

<!-- end figures -->

The telemetry is the price of following one operation from end to end. It takes processor time, which is not what gave way
first, so it stays as it is.

## Hot accounts, and why they do not stop the rest

<!-- given: 200 transfers -->

An organization's system accounts, such as the rail's clearing account and the income from fees, take part in almost every
operation. If each entry updated their balance, every entry of the organization would wait for the one before. So they
carry no balance constraint, no entry touches their balance, and a job folds into it what the entries leave beside
([ADR 22](../adr/0022-balances-and-hot-accounts.md)). A customer's wallet may not go below zero: each transfer of that
wallet locks its balance until it commits, and they do wait for each other.

![On the left, a wallet, which may not go below zero: its entries go one by one, each waiting its turn to change the balance. On the right, a system account, such as the income from fees, which has no such limit: its entries leave an amount each, none waits, and a job adds the amounts to the balance afterwards.](../drawings/hot-account.svg)

The same 200 transfers a second for a minute, over three sets of accounts:

<!-- figures: accounts -->

| The transfers | How many | p50 | p95 | p99 | The slowest |
| --- | --- | --- | --- | --- | --- |
| Between the hundred customers' wallets of an organization | 12,001 | 7 ms | 14.6 ms | 58.2 ms | 361.1 ms |
| Into and out of the organization's payout bank account, every one | 12,001 | 6.5 ms | 9.1 ms | 19.6 ms | 121.7 ms |
| Into and out of one customer's wallet, every one | 11,996 | 25.3 ms | 715 ms | 1,090.2 ms | 1,891.2 ms |

<!-- end figures -->

![The same transfers, over spread accounts and over hot ones](charts/accounts.svg)

A system account that takes part in every transfer costs nothing that can be measured. One wallet in all of them costs what
the third row says, the wait in one line: it is the measure of what every organization would pay if its own accounts were
locked as the wallets are. The two objectives of the operations that move money leave that row out.

## What the figures asked for

<!-- given: 35 % -->

Three of the product's parts changed because of these measures, each measured before and after in the same way:

- **The events of one read are applied in one transaction** ([ADR 260](../adr/0260-a-reads-events-are-applied-in-one-transaction.md)).
  Each consumer ended a transaction for each event, and the consumers were the first thing to fall behind.
- **A service's heap takes 35 % of its container** ([ADR 261](../adr/0261-a-services-heap-takes-35-percent-of-its-containers-memory.md)).
  With half of it, an instance of the API came close to its limit. [What the JVM takes](jvm.md) says the rest.
- **A consumer that dies gives up its partitions sooner** ([ADR 270](../adr/0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md)),
  which [the chaos experiments](../operations/chaos.md#consumer) measure.

The first two, step by step (before → after):

<!-- figures: fixes -->

| Requests a second | Events waiting for a consumer, at most | The API's own memory, at most | A transfer's p99 | Commits a second | Objectives kept |
| --- | --- | --- | --- | --- | --- |
| 100 | 20 → 18 | 621 MiB → 617 MiB | 11 ms → 11.9 ms | 1,210 → 1,119 | all five → all five |
| 200 | 31 → 31 | 632 MiB → 635 MiB | 18.1 ms → 46.2 ms | 2,320 → 2,132 | all five → all five |
| 300 | 684 → 21 | 731 MiB → 683 MiB | 162.7 ms → 27.1 ms | 3,313 → 2,971 | all but `event-backlog`: 62.5 % of 99.5 % → all five |

<!-- end figures -->

What the two changes were for is in the events and in the memory. Each of these steps was run once before the changes
and once after. And the clock kept the time in the runs from before the changes, so a difference between
the two as small as [its share](#the-machine) may be the clock's alone.

## What each container used

<!-- figures: containers -->

| Container | Processors at 100 a second | at 400 | Memory of its own | Its limit |
| --- | --- | --- | --- | --- |
| API, first instance | 0.39 | 1.56 | 623 MiB | 768 MiB |
| API, second instance | 0.39 | 1.6 | 618 MiB | 768 MiB |
| Worker of the movements | 0.17 | 0.5 | 507 MiB | 768 MiB |
| Worker of the webhooks | 0.11 | 0.21 | 402 MiB | 768 MiB |
| Worker of the reconciliation | 0.16 | 0.46 | 450 MiB | 768 MiB |
| Simulator | 0.15 | 0.49 | 354 MiB | 768 MiB |
| PostgreSQL | 0.68 | 4.39 | 537 MiB | 2,560 MiB |
| Kafka | 0.15 | 0.52 | 423 MiB | 768 MiB |
| Observability | 0.95 | 0.35 | 1,315 MiB | 2,048 MiB |

<!-- end figures -->

![What each container took of its memory](charts/memory.svg)

The memory is each container's own, without the files it read, which the kernel keeps while there is room and gives back.

## The core, call by call

What an operation does inside the process, without the network, the database or Kafka, measured with JMH on
the same machine, on <!-- figure: benchmarks/results taken day -->2026-12-07<!-- end -->, one thread unless it says otherwise
([ADR 259](../adr/0259-the-benchmarks-of-the-core.md)):

<!-- figures: benchmarks -->

| What | Microseconds | Error | What it allocates | Its benchmark |
| --- | --- | --- | --- | --- |
| The digest of a request's token | 0.076 | ± 0.001 | 403 bytes | `digestOfAToken` |
| The fingerprint of a transfer's body | 1.27 | ± 0.014 | 4,629 bytes | `fingerprintOfATransfer` |
| A new identifier | 0.165 | ± 0.002 | 139 bytes | `newIdentifier` |
| The same, by eight threads at once | 5.721 | ± 0.152 | 139 bytes | `newIdentifierByEightThreads` |
| The event of a movement, written | 0.694 | ± 0.008 | 1,768 bytes | `writeAnEvent` |
| The event of a movement, read | 2.495 | ± 0.033 | 7,693 bytes | `readAnEvent` |
| A payment's charges | 0.035 | ± 0.001 | 424 bytes | `chargesOfAPayment` |
| The same, when it does not cover them | 0.063 | under 0.001 | 424 bytes | `chargesThatDoNotFit` |
| The signature of a message of the rail | 0.963 | ± 0.007 | 2,045 bytes | `checkASignature` |
| A message of the rail, read (pacs.008) | 37.246 | ± 0.362 | 104,966 bytes | `readATransfer` |
| The digest an entry is sealed with | 0.636 | ± 0.05 | 2,392 bytes | `digestOfAnEntry` |

<!-- end figures -->

![One call of each step of the core](charts/benchmarks.svg)

Beside a transfer, whose median at the sustained load is <!-- figure: load/sustained operations.transfer.p50 -->6.8<!-- end --> ms, all of them are small: the
core's arithmetic, digests and JSON are not what a client waits for. The dearest is reading the rail's XML. Only the
identifiers were measured with eight threads at once, too: their randomness comes from one source, which the eight wait for,
and even so each takes a few microseconds.

## What they do not say

- **One machine, one run of each.** A laptop, under Windows' virtual machine, whose disk is a file. Another machine would
  give other figures.
- **A young ledger.** `make load` starts from an empty database and lasts minutes; each of its runs makes organizations of
  its own. What years of entries do to the reads, to
  the evaluation of the invariants and to the copies of the database was not measured.
- **Nothing between the pieces.** The client, the product and the simulators share a machine: no network adds its time.
- **This mix, and no other**: four organizations, each with a hundred customers' wallets and two merchants' wallets, and
  the operations above. Under the load no price
  was changed, and no batch of payouts went to the bank.
- **No comparison** with any other product, and no threshold for the [CI](../testing.md), whose machines change from one
  run to the next: its small load and its one experiment fail on their command or on a check of the product after them,
  never on how long anything took ([ADR 268](../adr/0268-what-the-ci-runs-of-the-measures.md)).

## What grows with the ledger

What follows grows over the years, or with the size of an organization. These runs last minutes, so none of it was measured
at the size at which it would matter:

- **What adds up a history every time it is read**: a page of an account's movements, a statement, a trial balance, a
  merchant's withholding summary, and the reconciliation of the rail's clearing account.
- **What reads every balance of an organization**: the total of a group of accounts.
- **What looks at a whole ledger every time it runs**: the search for what is not sealed yet and for the lines the
  projection lacks, the verification of the seals, and the evaluation of the invariants, which reads an organization's
  history in a transaction for each rule and keeps a part of it in memory.
- **What is never deleted**: the events in Kafka, the seals, and the reconciliation's files. The consumers' inbox loses
  only the marks of a projection that is rebuilt.
- **What has no size of its own**: the answer that is kept for a day with each idempotency key; the outbox, while Kafka is
  away; and what waits to be folded into the balance of a system account, while the worker is.
- **What waits in one line**: the wallets that an organization creates at once, which one counter numbers; the entries and
  the holds of one wallet; the payments to an organization's merchants, while its prices change; and, for as long as it waits for the
  first answer, the connection to the database of a request sent twice at once.
- **What is asked again, the oldest first**: the payments that the rail never confirmed. Each run
  of that job takes so many of them, and as many that stayed without an answer for good would keep the newer ones waiting.
- **Finding a wallet by its holder's name** among hundreds of thousands. It tells accents apart, too: "Gomez" does not find
  "Gómez".

## Measure it again

| Command | What it does |
| --- | --- |
| `make load` | every scenario, from nothing to nothing; each leaves what it saw in `target/load/<run>` |
| `make load-up`, `make load-run SCENARIO=steps`, `make load-down` | one scenario, on a stack that stays up: `sustained`, `spike`, `accounts` or `steps` |
| `make load-profile` | where the API's processor time goes at a step of the load, and the time of the consumer that writes the movements |
| `make benchmarks` | the core with JMH |
| `make chaos` | [the chaos experiments](../operations/chaos.md) |
| `make machine` | the machine's sheet |
| `make figures KEEP="load target/load/<run>"` | keeps a run as the one this page speaks of, and writes the page |

The development stack must be stopped (`docker compose stop`): one stack at a time.
