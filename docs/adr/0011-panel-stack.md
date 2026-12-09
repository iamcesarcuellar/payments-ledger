# 11. Panel stack: React, Tailwind CSS with Radix primitives, TanStack Query and i18next

[Español](../es/adr/0011-panel-stack.md)

- Status: accepted
- Date: 2026-11-26

## Context

The panel is an operations tool: dense, sober and mostly forms and tables. It must use translation
keys from its first text, show no API value without a translatable text, and keep its dependencies
few and recent but not untested.

## Considered options

1. A component library with its own theme.
2. shadcn/ui components copied into the repository.
3. Small components of our own on Tailwind CSS 4, using Radix primitives only where accessibility
   is hard to get right (menus).

## Decision

Option 3, on React 19, TypeScript 6 and Vite 8, with React Router for routes, TanStack Query for
server state and i18next for texts. Roles, permissions and problem types arrive as codes and are
always shown through translation keys. The panel learns what the caller may do from the
permissions the API lists for each organization, so the permission table exists only once, in the
backend. Dependencies are pinned exactly; pnpm's default minimum release age (one day) is kept, so
a version is adopted only once it has been public for a day.

## Consequences

- Few dependencies and no copied third-party components; the look stays neutral and consistent.
- Accessible menus without hand-written focus management.
- shadcn/ui components can still be added later: the conventions (Tailwind, Radix) match.
