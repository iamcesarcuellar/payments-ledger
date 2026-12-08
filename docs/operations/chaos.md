# Chaos: what happens when a piece dies

Six experiments. Each puts a load of clients through the entrance of [the local cluster](cluster.md), takes a piece of the
product away, and measures what those clients saw and how long the events took. Then, with the load stopped, it checks that
the money is whole ([ADR 266](../adr/0266-the-chaos-experiments.md)). Each is one command.

What this page says is what happened in one run of each, on <!-- figure: chaos/machine taken day -->2026-12-08<!-- end -->, on
[the machine of the other measures](../performance/README.md#the-machine), with the code of commit <!-- figure: chaos/machine commit commit -->`e897e48`<!-- end -->.
It shows what those runs exercised, not that nothing else can happen. Its figures are written from
[the data kept of the runs](../performance/data), as [the other page's](../performance/README.md) are.

<!-- given: 40 requests; 25 seconds; 45 seconds; 15 seconds -->

## What they found

<!-- figures: experiments -->

| Experiment | Operations answered | Attempts that failed | Longest time with none answered | The event that waited most | Caught up | Sent twice to Kafka | Found applied already | What broke |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [leader](#leader) | 2,854 | none | 0.1 s | 15.2 s | 15.5 s after the fault | 0 | 0 | nothing |
| [brokers](#brokers) | 3,805 | none | 0.1 s | 37.2 s | 37.4 s after the fault | 4 | 6 | nothing |
| [relay](#relay) | 2,283 | 8, the last 0.6 s after the fault | 0.1 s | 0.3 s | never behind | 0 | 0 | nothing |
| [consumer](#consumer) | 2,285 | none | 0.1 s | 16.8 s | 17.1 s after the fault | 0 | 0 | nothing |
| [database](#database) | 2,813 | 9, the last 0.5 s after the fault | 3.6 s | 4.4 s | 6.9 s after the fault | 0 | 0 | nothing |
| [drain](#drain) | 9,638 | 12, the last 21.2 s after the fault | 0.2 s | 1.7 s | never behind | 0 | 0 | nothing |

<!-- end figures -->

In each, once the load had stopped and every event had been applied:

- every client had had its answer, and each operation that the API had answered was in the ledger, once;
- every entry balanced, and each currency; no balance was below what it may be, and each was the sum of its lines;
- the movements projection was the ledger's lines, and the product's nine [invariants](../invariants.md) held;
- every event that Kafka had confirmed was in Kafka, read from its topics one by one;
- and each event had had one effect: the copies that Kafka held of some were left out by the consumers' inbox.

How to read the table:

- **Operations answered.** The load is 40 requests a second, of clients that do not know what became of a request when
  nobody answers it, or when the server answers with an error of its own, and then send it again with the same key, up to
  eight times.
- **Attempts that failed**: the requests that had to be sent again.
- **The event that waited most**: from the transaction that recorded its fact until the last of its consumers applied it.
- **Caught up**: when the last event that had waited more than two seconds was applied.
- **Sent twice to Kafka**: the copies of an event beyond the first that its topics held. **Found applied already**: the
  ones that reached a consumer whose inbox had them, which left them out.
- **The seconds** are those of a clock that was a little slow, as it was for
  [the other measures](../performance/README.md#the-machine).

## Where they run

The local cluster, brought up for them in a form that is off by default (`make chaos-up`): three nodes, and a Kafka of
three brokers that Strimzi's operator runs, with three controllers apart
([ADR 262](../adr/0262-three-brokers-and-the-copies-of-an-event.md) to
[ADR 264](../adr/0264-three-nodes-on-request.md)). Each event is on the three brokers, and a write is confirmed when two
have it: one broker can be lost and nothing confirmed is lost with it. Kafka is the version that the cloud's would be, 4.2,
and asks for what the cloud's would ask: TLS, and a user for each service.

<!-- given: 4.2 -->

What the nodes took while the experiments ran:

<!-- figures: nodes -->

| Node | Memory of its own, at most | Its limit | Processors, the most in an experiment |
| --- | --- | --- | --- |
| `control-plane` | 3,544 MiB | 7,424 MiB | 1.12 |
| `worker` | 2,544 MiB | 6,656 MiB | 1.25 |
| `worker2` | 3,969 MiB | 6,656 MiB | 1.51 |

<!-- end figures -->

A piece that dies, dies as if the kernel had killed it: its process ends on the spot, with no orderly stop. A piece that
freezes stops answering and is still there.

## The experiments

### leader

**Expected:** killing the broker that leads a partition stops no operation, and loses no event that Kafka confirmed.

The two brokers that copy the first partition of the movements are frozen, so that whatever its leader takes meanwhile is
on it alone. Two and a half seconds later the leader is killed, and the other two go on.

Operations did not notice: the API does not wait for Kafka. Events did: they stayed in the outbox from the moment no second
broker could confirm them until the partition had another leader, <!-- figure: chaos/leader events.worstAppliedSeconds -->15.2<!-- end --> s
the one that waited most. What the dead leader had alone, Kafka had confirmed to nobody, so the relay still had it, and sent
it to the new one.

![The experiment leader, second by second](../performance/charts/chaos-leader.svg)

### brokers

**Expected:** with one broker of three, operations go on and no event is confirmed; all are, once a second broker is back.

A broker is killed; while it comes back, another. Both are held there for 25 seconds, with a single broker up.

That broker confirmed nothing on its own, which is what it must do: a write it took alone could die with it. The operations
went on, and their events waited in the outbox, <!-- figure: chaos/brokers events.worstAppliedSeconds -->37.2<!-- end --> s the one that waited most. When the second
broker was back, the relay sent them all; Kafka ended with <!-- figure: chaos/brokers repeated.extraRecords -->4<!-- end --> copies too many, of events it had taken and
could not confirm in time, and the consumers applied each event once.

![The experiment brokers, second by second](../performance/charts/chaos-brokers.svg)

### relay

**Expected:** killing an instance of the API fails only what it was answering, and its events are sent by the others.

One of the two instances of the API is killed, and its relay, which sends events to Kafka, with it. The requests it was
answering, and those that reached it until the cluster took it out of its traffic, failed and were sent again, <!-- figure: chaos/relay clients.failedAttempts -->8<!-- end -->
attempts in all. The other instance's relay sent every event: the one that waited most took <!-- figure: chaos/relay events.worstAppliedSeconds -->0.3<!-- end --> s.

![The experiment relay, second by second](../performance/charts/chaos-relay.svg)

### consumer

**Expected:** killing the worker delays its events until it is back, and none is applied twice.

The only worker is killed. Operations do not notice; its events wait, <!-- figure: chaos/consumer events.worstAppliedSeconds -->16.8<!-- end --> s
the one that waited most.

The first time this experiment ran, that one waited <!-- figure: before/consumer events.worstAppliedSeconds -->47.3<!-- end --> s,
though the worker was running again in five. A consumer that is killed does not say that it leaves, and its group kept its
partitions for it until its session expired, 45 seconds by default, longer than the objective on
[the events' delivery](objectives.md) gives them. It is 15 seconds now
([ADR 270](../adr/0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md)).

![The experiment consumer, second by second](../performance/charts/chaos-consumer.svg)

### database

**Expected:** killing the database fails operations until it is back, and no client's retry moves its money twice.

PostgreSQL is killed, and starts again from its log. For <!-- figure: chaos/database clients.gap.seconds -->3.6<!-- end --> s
no operation was answered; most requests waited for it and were answered then, and <!-- figure: chaos/database clients.failedAttempts -->9<!-- end --> attempts failed and
were sent again. What an operation had committed was there after the fall, and what it had not was not: the ledger had the
operations that the API had answered, <!-- figure: chaos/database kept -->2,515<!-- end -->, and no key moved its money twice. The
others of the table are payments, which the simulated rail answers.

![The experiment database, second by second](../performance/charts/chaos-database.svg)

### drain

**Expected:** emptying a node in the middle of a change of version leaves the service serving, and the change ends by itself.

A [change of version](versions.md) begins; when the new version is up beside the one that serves, and is being analysed, one
of the nodes that runs both is emptied (`kubectl drain`), as when its machine is to be turned off: a broker and a controller
of Kafka leave with the product's pods. The change of version ended by itself. Of the clients' attempts <!-- figure: chaos/drain clients.failedAttempts -->12<!-- end --> failed, all
of them payments sent to the simulated rail. One pod of it serves, and it was on that node: nobody answered in its place
until it was up on another.

The first time that the six ran one after another, the node could not be emptied. The two that stayed had no room for the
memory that the pods of two versions reserved: one that had to leave found no place, and the API's disruption budget held the
next where it was, as it must. No client noticed, and the change went on when the node took pods again. So, to empty a node in
the middle of a change, the others need room for two versions; here they have it since the pods reserve what they take
([ADR 264](../adr/0264-three-nodes-on-request.md)).

![The experiment drain, second by second](../performance/charts/chaos-drain.svg)

## Whether they would notice

An experiment that always passes shows nothing. So what keeps an event Kafka confirmed is lowered, one thing at a time, and
the experiment that must notice has to fail (`make chaos-bite`):

<!-- figures: bites -->

| What is lowered | The experiment | What it found |
| --- | --- | --- |
| A write needs one copy, not two | `brokers` | 2052 events were confirmed with only one broker up |
| The relay asks for one confirmation, not all | `leader` | Events still wait three minutes after the load; the ledger's checks: movements that differ from the ledger's lines: 2, events a consumer never applied: 4; an invariant fails; 2 events Kafka had confirmed are not in it |

<!-- end figures -->

## What was looked for, too

**The deliveries that repeat when a version stops.** [The rehearsal of the changes of version](versions.md) counted events
delivered twice around each one, and nobody knew why. Two causes were found, both in how a service stopped in order: the
relay gave up a round that Kafka was about to confirm, and a consumer that was woken up to stop lost the commit of what it
had just applied. Both end now what they began
([ADR 267](../adr/0267-a-stopping-service-ends-what-it-began.md)). A process killed outright still may repeat, and the inbox
is there for it.

**A JVM that died once with little processor.** A run of the tests saw it, and it left no report. None died that way in
these experiments, nor in the load, nor in the tests run again with four processors, so its cause is still not known.
The ones that did die here died for memory: see [the JVM in its container](../performance/jvm.md#memory).

## What they do not say

- **One run of each**, on one machine. The nodes are containers of it, and share its disk and its network: none of them can
  be lost as a machine is.
- **Nothing of a cloud.** A managed Kafka and a managed database fail and come back in their own ways.
- **The times are of a first death.** Kubernetes waits longer before it starts again a container that has just died, up to
  minutes when it keeps dying: a second death within minutes takes longer to come back from.
- **The database is one.** When it is away nothing moves money: it has no standby here.
- **Three things were not tried**: a relay that hangs in the middle of a round until the database cuts it off, a projection
  rebuilt while two workers share it, and an event that waits for its retry while its partition passes from one worker to
  another.

## Run them

| Command | What it does |
| --- | --- |
| `make chaos` | from nothing to nothing: the cluster up, the six experiments, what shows that they notice, and the cluster destroyed (about 35 minutes) |
| `make chaos-up` | the cluster alone, left up: three nodes, which may take 20,736 MiB of memory |
| `make chaos-run EXPERIMENT=leader` | one experiment, on the cluster that is up |
| `make chaos-bite BITE=replicas` | one of the two things that keep an event, lowered: `replicas`, or `acks`, after which the cluster is only good to be destroyed |
| `make chaos-restore` | [the database back to a copy of it](restore.md), on the stack of the load |
| `make chaos-down` | the cluster destroyed |

<!-- given: 35 minutes; 20,736 MiB -->

Each leaves what it saw in `target/chaos/<run>/<experiment>`. The CI runs one of them, small, on one node, to see that the
command works ([ADR 268](../adr/0268-what-the-ci-runs-of-the-measures.md)).
