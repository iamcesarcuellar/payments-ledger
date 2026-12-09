# 113. The permission an operation declares is checked before its content is read

[Español](../es/adr/0113-the-permission-before-the-content.md)

- Status: accepted; amends [ADR 112](0112-the-permission-of-each-operation.md)
- Date: 2026-11-27

## Context

The permission of each operation was checked in its service, after the framework had read and validated the request's body and
converted its parameters. A caller without the permission who sent a body that does not validate got 400, not 403: the
answer told someone who may not call the operation how its body is checked, and the order of the answers depended on the
body.

## Considered options

1. Leave it: the service is the one place that checks.
2. Check in a request filter, by matching paths to permissions kept in a second table.
3. Check the permission each operation already declares (`@RequiresPermission`, ADR 112) in an interceptor that runs once
   the handler is known and before its arguments are resolved, and keep the service's check where it is.

## Decision

Option 3. The interceptor resolves the active organization as the argument resolver does (and leaves it in the request,
so it is resolved once), then requires the declared permission. An operation a person does for themselves
(`@PersonOnly`) answers a token 403 person-required at the same point. The order is the same with a session and with a
token: no credential, 401 (the security filter); not a member of the organization, or a token of another, 404; without
the declared permission, 403, and nothing of the request's content is read or validated; then the content, 400 when it is
not valid; then the service, which checks again, with the permissions some requests ask for besides (`also`), which only
the service knows when to ask.

## Consequences

- A caller without the permission gets the same 403 whatever it sends.
- The annotation is no longer documentation only: an operation whose annotation is wrong is refused or let through by it.
  What it costs: the declared permission and the service's check must agree, and a contract test of each operation
  against its annotation is still to be written; the organization is resolved before every operation that declares a
  permission, also when the service would have refused for another reason first.
