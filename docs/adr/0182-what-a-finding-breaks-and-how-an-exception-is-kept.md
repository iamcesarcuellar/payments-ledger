# 182. What a finding breaks, and how an exception is kept

[Español](../es/adr/0182-what-a-finding-breaks-and-how-an-exception-is-kept.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md) and
  [ADR 177](0177-containers-run-without-privileges-on-read-only-file-systems.md)
- Date: 2026-12-02

## Context

`make audit` (ADR 150) broke on a known vulnerability of high or critical severity only when a fixed version was
published: one without a fix was not even listed. The licenses it accepted said why, but not until when, and the
exceptions of the containers (ADR 177) and of the scan of the stack (ADR 183) had no date either. GitHub's Dependabot
alerts and the code scanning's alerts were read by hand, now and then.

## Considered options

1. Break on what has a fix; leave the rest to Dependabot's alerts.
2. Break on every finding of high or critical severity, fixed or not; let an exception through only with its reason and
   a review date, after which it breaks again.

## Decision

Option 2.

- **What breaks the CI.** A known vulnerability of high or critical severity in a dependency of the backend or of the
  panel, or in a package of any of the four images the project ships, with a fixed version or without one; a license of
  the forbidden or restricted categories; a secret in the history or in the files. Medium and low severities do not
  break it: GitHub lists them, as Dependabot's alerts, and they are read with each round of updates.
- **How a finding ends.** Fixed, by updating what brings it, by hand with the package managers (never from Dependabot's
  branches). Or excepted: in `.trivyignore.yaml`, with a `statement` that says why it does not reach the product or why
  it must wait, and an `expired_at`, its review date: at most three months ahead for a vulnerability, a year for a
  license. From that date Trivy counts the finding again, and the audit's own check of the file fails on any exception
  past its date, so the review is forced. The secrets' allowances, in `.gitleaks.toml`, are never secrets, and each says
  why.
- **The other exceptions.** A container that keeps its image's defaults (ADR 177) and an alert the passive scan of the
  stack accepts (ADR 183) carry a reason and a review date as well, at most a year ahead: the containers' test and
  `make audit` fail once a date is past. A version update held back in Dependabot's settings says why and the date it
  is reviewed by, in its comment, and `make audit` fails once that date is past too.
- **The alerts on GitHub.** Each open alert is fixed or explained when it is read: a false positive is dismissed with
  its reason, on GitHub, where the alert lives.

## Consequences

- A high or critical vulnerability without a fix in a base image stops the CI until it is fixed upstream, the image is
  changed, or the exception says why and until when.
- A review date passes on its own: the CI turns red on that day with nothing else changed, and whoever reviews moves the
  date or removes the exception.
- `docs/testing.md` and the threat model state the policy.
