# 73. A batch's file is downloaded with the permission that closes batches

[Español](../es/adr/0073-batch-files-need-the-close-permission.md)

- Status: accepted
- Date: 2026-11-27

## Context

A batch's file carries the holders' names, identity documents and bank account numbers. Anyone who could see payouts,
the viewer role included, could download it.

## Considered options

1. A permission of its own for the file.
2. The permission that closes batches, `payout.batches.close`, which owners and admins hold.

## Decision

Option 2. Downloading a batch's file asks for `payout.batches.close`; seeing batches and their fingerprints still asks
for `payouts.view`. The panel offers the download only to those who hold it.

## Consequences

- Operators and viewers no longer read holders' documents and account numbers from the files.
- What it costs: one permission now means two things; a role that must close batches but not read files would need a
  permission of its own.
