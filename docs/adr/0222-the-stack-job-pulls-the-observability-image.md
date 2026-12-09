# 222. The stack's job pulls the observability image instead of keeping it

[Español](../es/adr/0222-the-stack-job-pulls-the-observability-image.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Date: 2026-12-04

## Context

Each job of the CI keeps the images `compose.yaml` pins in a cache of its own, restored and loaded before its make
target runs ([ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)). The stack under test now runs
the observability container ([ADR 216](0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md)),
whose image weighs 2.8 GB. In the full stack's job, restoring the cache with it took 38 s instead of 3 s, and loading it
37 s instead of 13 s: about a minute added before `make test-stack` could start, every run. The run itself needs the
image only after the images it builds, which take about a minute: the first check that uses it, of the observability
settings, already runs beside that build.

## Considered options

1. Keep the image in the cache, as every other pinned image.
2. Leave it out of the full stack's cache, and let the run pull it while the images build.
3. Load it from the cache in the background, past the step that loads the cache.

## Decision

Option 2. `deploy/ci/images.sh` takes the names, in `compose.yaml`'s block of pinned images, of the images a job leaves
out (`IMAGES_LEAVE_OUT`): it neither writes nor loads them, and removes their files from the cache it keeps. The full
stack's job leaves out `observability`. The check of the observability settings, which starts beside the build of the
images, pulls it with its first container; the stack under test starts once both are done. The other jobs keep their
images as before, the deployment rehearsal's among them, which loads this one into the cluster's node.

Option 1 spends the minute on the way to the run. Option 3 would leave a process running from one step into the next.

## Consequences

- The full stack's job asks the registry for one more image each run, pinned by its tag, while the images build; a
  registry that does not answer fails the check of the observability settings, which names it.
- The first run after this change still restores a cache written before it, with the image's file, but loads none of
  it; the cache it writes holds no file of the image.
