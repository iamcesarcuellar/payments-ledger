# 237. The long runs note the runner's own speed

[Español](../es/adr/0237-the-long-runs-note-the-runners-own-speed.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Date: 2026-12-06

## Context

The CI's longest job, Full stack, took 13 min 11 s to 16 min 37 s in one change and 15 min 09 s to 17 min 24 s in the
next, the same commit 53 s apart on two runners. Everything measured on the slower runners was slower, whether the
change had touched it or not, but nothing in a run's summary said how fast its runner was: whether the code had become
slower could not be told. GitHub's runners differ in their processors and in what else runs on their hosts.

## Considered options

1. Compare means over many runs: a change has four runs at most.
2. Note, in each long run, how long something takes that does not depend on the product's code.
3. A runner of the project's own, always the same: a machine to pay for and keep.

## Decision

Option 2, two measures, written into the summary that each long run already keeps (the full stack's, the panel's and the
two rehearsals'):

- **A fixed count in the shell**, before anything else runs: on one processor, then on every processor at once. The
  first is the processor's speed; the second, what is left when all are busy, as they are while a stack starts.
- **Kafka's first start**, from the start of its container to its own line that the server started: a Java service of a
  pinned version with pinned settings, which starts as the product's services do. The logs of earlier runs hold it too.

Neither is a check: a measure that cannot be taken says so and the run goes on. The time of each class of the
backend's tests is kept as well with every run of the core's job, passed or failed (`core-summary`).

## Consequences

- Two runs are compared when their runners measured alike: a large difference left between those is the code's. The
  times of unlike runners are not divided by their measures, because not every step waits for the processor: the images'
  build waits for downloads too, and the chaos for pauses that its seed draws.
- The runners are unlike, indeed. In the first run that took the measures (the CI's, on 2026-12-06) the fixed count took
  1.5 s in three of the long jobs, on one model of processor, and 2.5 s in the fourth, on another.
- Each long run takes a few seconds more.
- The count measures processors only: a runner with a slow disk or a slow network shows in Kafka's start, if at all.
