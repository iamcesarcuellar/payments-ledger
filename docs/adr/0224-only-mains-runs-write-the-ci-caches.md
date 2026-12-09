# 224. Only main's runs write the CI's caches

[Español](../es/adr/0224-only-mains-runs-write-the-ci-caches.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Date: 2026-12-05

## Context

Each job of the CI keeps two caches: its Maven repository, under a key that ends in the run's number, and the images it
uses, under a key made of `compose.yaml`'s hash. Every run wrote them, on a branch, on its pull request and on main. A
repository's caches share a store of 10 GB; past it, GitHub evicts the caches used least recently. On 2026-12-05 the
store held 29 caches, 10.47 GiB: the branch of an update and its pull request had written a set each (about 3.8 GB a
set, the rehearsal's images with the 2.8 GB observability image among them), and every cache of main written before
them was gone. Main's run after the last fast-forward found no cache in six of its seven jobs, by key or by prefix, and
ran cold: Full stack took 915 s against 791 s warm on the branch.

## Considered options

1. Keep writing everywhere, and fewer or smaller caches: still a race with the store's limit at each branch.
2. Write only on main; every run reads, by its exact key and then by prefix.
3. Delete the branches' caches after each merge: a manual step, which this project's rules do not allow.

## Decision

Option 2. The steps that save a cache run only when `github.ref` is `refs/heads/main`; a branch and its pull request
read main's caches and write none. A job reads its Maven cache by the exact key, then by the poms' hash, then by its
job's name, then by `maven-` alone (another job's, when its own was evicted). A job reads its images by
`compose.yaml`'s hash, then by its prefix `images-<job>-`: a branch that changes `compose.yaml` starts from main's last
images of that job and pulls only what changed.

## Consequences

- The store holds main's caches, a set of about 3.8 GB and the one before it until it is evicted, inside its limit;
  main's run after a fast-forward finds them.
- A branch's run that changes a pom or `compose.yaml` downloads what main's cache lacks at each of its runs, since it
  never saves; the first run on main after the fast-forward saves it.
- The job of the changes of version ([ADR 235](0235-the-ci-rehearses-the-changes-of-version.md)) reads the deployment
  rehearsal's cache of images and never writes one of its own.
