# 127. The tests' point of failure: a connection cut at a chosen step

[Español](../es/adr/0127-the-tests-point-of-failure.md)

- Status: accepted
- Date: 2026-11-28

## Context

A process that dies in the middle of a write must leave nothing half done. To show it, a test must stop a write at a
precise point, again and again, without killing the JVM that runs the tests.

## Considered options

1. Kill a service's process under load and look at the result.
2. Inside the test application only, cut the database connection of one chosen request at one chosen step.

## Decision

Option 2. The test application wraps its connections with a proxy that counts the statements and the commit of each
request that asks for it with the header `Test-Fault-Step`. At that step the test's own connection ends the request's
backend (`pg_terminate_backend`), so the statement or the commit fails as it would if the process had died there. The
product carries no part of it: the proxy and the header exist only in the test module.

## Consequences

- A test can walk every step of a write and check, after each cut, that the write is whole or absent, that a retry with
  the same key finishes it once, and that the invariants hold.
- What it does not show: a process killed outside a database call (a request already committed whose answer is lost is
  shown by the lost-answer tests instead), and the operating system's side of a crash.
