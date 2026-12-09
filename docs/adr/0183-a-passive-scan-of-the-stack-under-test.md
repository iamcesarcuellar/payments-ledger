# 183. A passive scan of the stack under test

[Español](../es/adr/0183-a-passive-scan-of-the-stack-under-test.md)

- Status: accepted
- Date: 2026-12-02

## Context

The tests check each control by its own case, and `make audit` reads the code and the images at rest. Nothing looked
at the running stack from outside, as a scanner reads it: the headers, the cookies and the content of every answer its
web server gives, the panel's pages and code, the API's public answers and its refusals, the simulator's console. The
CI's rules for main name six jobs, so a new check runs inside one of them; and no request may leave the machine.

## Considered options

1. ZAP's baseline scan, from its image with the packaged scripts, against the stack under test.
2. ZAP's automation framework, from its bare image, with a plan of the project's own, inside `make test-web`.
3. An active scan, which sends attacks.

## Decision

Option 2: ZAP 2.17.1 (Apache License 2.0), image `zaproxy/zap-bare:2.17.1`, pinned in `compose.yaml`.

- **What it does.** `deploy/test/scan.yaml` spiders the panel's web server, sends a list of requests (the panel's
  pages, an asset that does not exist, the API's public answers and its refusals of a request without credentials or
  without a CSRF token, the simulator's console), checks that each answer has its expected status, and reads every
  answer with the passive rules only: no request of an attack is sent. It does not sign in.
- **What breaks it.** Every alert left, informational ones included. An alert that is accepted is filtered in the plan
  with why and its review date (ADR 182), and `make audit` refuses a filter without them or past its date. The five
  accepted today: the CSRF cookie without HttpOnly (the panel reads it, ADR 159), text of the libraries' code in the
  minified bundle read as a comment, and three notes for whoever configures the scanner (a single-page application, a
  sign-in request, a session cookie).
- **Where it runs.** `make test-web` runs it after the browser's tests and before the check of the logs, in the CI's
  panel job; `make test-scan` runs it alone, with the stack, its demo data and the check of the logs. The password of
  its refused sign-in is one more value the logs may not carry (ADR 179).
- **Where it reaches.** Its container is hardened like the product's (ADR 177) and sits on a network of its own,
  internal, shared only with the stack's web server: it reaches no other service of the stack and nothing outside the
  machine. It starts silent: no check for updates, no news, no add-on downloaded.

## Consequences

- Each answer of the public surface is read on every run of the panel's job: a header lost, a cookie without its flags,
  a server that tells its version or a vulnerable library in the panel's code stops the CI.
- What it does not cover: what only a signed-in person reaches (those answers carry the same headers, which the API's
  and the panel's tests check), an attack of any kind, and a deployment other than the stack under test.
- The image takes about 550 MB on disk; the CI keeps it with the other pinned images.
