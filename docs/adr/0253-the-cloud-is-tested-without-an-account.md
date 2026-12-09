# 253. The cloud is tested without an account

[Español](../es/adr/0253-the-cloud-is-tested-without-an-account.md)

- Status: accepted; amends [ADR 148](0148-static-analysis-every-warning-is-an-error.md) and [ADR 197](0197-the-local-environment-described-in-terraform.md)
- Date: 2026-12-06

## Context

The cloud environment cannot be applied (ADR 240), and code that nobody runs says whatever one wants. What it promises
(encryption, private networks, least permissions, copies) has to be checked at every change, with no account, no
credential and no call to a service of AWS.

## Considered options

1. The format and the validation, as ADR 197 checks the local one, and a review of its settings: they say that the code
   is well written, not that it does what it promises.
2. A plan against an account, from the CI: an account, and a credential in the CI.
3. An emulator of AWS's API: it would prove what the emulator believes.
4. Terraform's own tests with a simulated provider, and rules that read the plan they draw.

## Decision

Option 4, beside option 1.

- **The tests** (`deploy/terraform/environments/aws/tests`) ask each module, and the environment as a whole, for what it
  promises, with the values of both sizes; and that what must be refused is refused. Terraform knows the real provider's
  resources and their arguments, and makes up what AWS would answer.
- **The chart gets what it asks for**: a test draws it with the values the environment gives it. A value its schema asks
  for and nobody gives fails, and so does a Secret or a ConfigMap it reads and nobody makes.
- **The rules** (`deploy/cloud/rules.mjs`) read the plan of the whole environment, resource by resource. A test says what
  its module does; a rule says what nothing may do, in a module written tomorrow either: go without its tags, carry a
  wildcard, open a port nobody wrote down, have a public address, keep something unencrypted, or put a secret in the
  plan.
- **They bite**: `make cloud-bites` takes away each protection on a copy of the code, one at a time, and fails unless the
  check that guards it does.
- **No account, for real.** The checks run in a container with no network, in which Terraform gets an environment made
  from nothing. They look for a credential, a profile or a secret of a cloud in every file the repository runs, the CI's
  workflows among them, and fail at the first one.
- **Trivy** reviews the environment with the values of both sizes. What it finds and is not changed is in
  `.trivyignore.yaml`, with its reason and the day it is looked at again.
- **OpenTofu** validates a copy, as ADR 197 has it do with the local environment. The AWS provider takes 777 MB on disk
  (its version 6.75.0), so it is kept once: OpenTofu reads the one Terraform downloaded, whose checksum Terraform's lock
  file pins.

All of it is in `make lint`, but the bites, which are run by hand.

## Consequences

- What is proven is what the code asks AWS for. That AWS would accept it, how long it would take and how much it would
  bear are not: [cloud](../operations/cloud.md) lists what is not shown.
- A simulated provider accepts a value that AWS would refuse: a class a version does not run on, a name already taken.
- A rule knows the types of resource that are there: a new one may need a new line in it.
- Whoever runs the checks for the first time downloads the provider from its public registry. After that, nothing of them
  needs a network.
