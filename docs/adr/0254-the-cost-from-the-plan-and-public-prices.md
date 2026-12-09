# 254. The cost, from the plan and public prices

[Español](../es/adr/0254-the-cost-from-the-plan-and-public-prices.md)

- Status: accepted; amends [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Date: 2026-12-06

## Context

What the cloud environment would cost is part of its design: it chose the region (ADR 241) and the sizes (ADR 251). A
figure typed into a document is wrong as soon as the code changes, and nobody can tell where it came from. The tools that
calculate one from Terraform's code ask for an account or a key.

## Considered options

1. AWS's calculator, by hand, with a link to the estimate.
2. A tool with a key of its own.
3. The resources from the plan of the tests (ADR 253), by the prices of AWS's public lists, with code of this repository.

## Decision

Option 3.

- **What there is** comes from each size's plan. `deploy/cloud/pieces.mjs` says what AWS charges for each type of
  resource, and which charge nothing; a type it does not know is an error.
- **The prices** come from the lists AWS publishes, which ask for nothing. `make cloud-prices` downloads them to the build
  folder and keeps in `deploy/cloud/prices.json` only the rows that are used, each with its number, its date and its
  list's address.
- **The use** (traffic, logs, copies) is assumed, in `deploy/cloud/assumptions.json`, with its reason.
- **The document**, [the cost](../operations/cloud-cost.md), has its tables written by `make cloud-cost`. `make lint`
  calculates them again and fails when the document says something else.
- **The prices grow old**: after 180 days `make lint` warns, and in the CI the warning is on the run's page. It does not
  fail: an old price is no reason to stop a change.

## Consequences

- Anybody can repeat the figure, and see which rows it is made of.
- It is an estimate, with the prices of one day, without taxes or discounts. It is not a quotation.
- What depends on use is assumed, and nothing here has measured it.
- A new type of resource costs a few more lines than its Terraform.
