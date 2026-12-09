# 170. Webhook destinations never point inside a network

[Español](../es/adr/0170-webhook-destinations-never-point-inside-a-network.md)

- Status: accepted; amends [ADR 81](0081-webhooks.md)
- Date: 2026-12-02

## Context

A member who manages webhooks chooses the address the worker calls. Any `http` or `https` address was taken, so a
destination could point at the database's host, a management endpoint, a cloud's metadata address or any service of
the internal network, and the worker would call it with each event: request forgery from inside. Checking the address
once, when the destination is created, is not enough: a name can resolve outside then and inside later (DNS rebinding),
and a redirect can send the call anywhere.

## Considered options

1. Check the address when the destination is created.
2. Check it when it is created and before each attempt, then let the HTTP client resolve the name again: between the
   check and the connection the name may change.
3. Check it when it is created, and at each attempt connect only to the addresses the check resolved and accepted then,
   following no redirect.
4. Send every call through a proxy that filters egress: infrastructure this repository does not run.

## Decision

Option 3. `DestinationPolicy` refuses any address that is unspecified, loopback, private, shared, link-local, reserved,
multicast, for documentation or for benchmarks, in IPv4 and in IPv6, the IPv4 addresses that IPv6 forms carry
included (mapped, NAT64, 6to4); and a name that does not resolve, answered alike. The API refuses such a destination
when it is created (`webhook-url-not-allowed`). The worker sends through `WebhookTransport`, Apache HttpClient 5 with a
resolver of the policy's: it connects only to the addresses the policy just checked, follows no redirect, keeps the
whole attempt, the name's lookup included, within its time, and reads at most 64 KiB of the answer. The JDK's client was
replaced because it resolves names by itself.

A local stack must call receivers inside it: the simulator's test receiver and the runner of the stack's tests. It names
them in `ledger.webhooks.internal-receivers`, and a service given that setting anywhere but a local stack or the tests
(`ledger.environment`, ADR 160) refuses to start.

The simulated rail keeps the same rule for its own calls, the other way round: it delivers its messages only to the
hosts its configuration names (`rail.participant-hosts`, the stack's `api`). An enrollment with a delivery address on
any other host is refused, and a participant enrolled before the rule is not delivered to.

## Consequences

- A destination on the operator's own network cannot be used: receivers must be reachable on public addresses.
- Services of the operator's own on public addresses are not told apart from the rest of the internet: a network policy
  for egress does that, and belongs to the infrastructure.
- `WebhookDestinationsTest` checks the classification, the refusal at creation, a name that turns inside between the
  check and the attempt, the named receivers, redirects, the time and the size of an answer; `SimulatorDeliveriesTest`
  checks the simulator's enrollments and deliveries.
