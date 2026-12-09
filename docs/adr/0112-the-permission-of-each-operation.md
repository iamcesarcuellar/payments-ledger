# 112. The permission of each operation, told by an annotation and shown in the OpenAPI document

[Español](../es/adr/0112-the-permission-of-each-operation.md)

- Status: accepted; amended by [ADR 113](0113-the-permission-before-the-content.md)
- Date: 2026-11-27

## Context

The OpenAPI document must describe both ways to authenticate and, in each operation, the permission it asks for. The
check itself lives in each service (`ActiveOrganization.require`), where it has always been, and cannot be read from the
outside.

## Considered options

1. Write the permission by hand in each operation's description.
2. Move every check into a declarative rule on the controllers.
3. A documentation annotation on each operation, `@RequiresPermission`, read by the document's generator; and
   `@PersonOnly` for what a person does for themselves.

## Decision

Option 3. Each operation of the API carries the permission it asks for (and, in `also`, those some of its requests ask
for besides). The document declares two security schemes, `session` (the cookie) and `apiToken` (HTTP bearer); each
operation lists the schemes that may call it (only `session` when only a person may hold its permission, or for
`@PersonOnly`), says the permission in its description and in `x-permission`, and marks `x-person-only`. Signing in needs
neither; the rail's endpoints keep their signature (ADR 42).

## Consequences

- A client reads, per operation, what a token needs.
- What it costs: the annotation repeats what the service checks, and nothing compares the two yet; a contract test
  should.
