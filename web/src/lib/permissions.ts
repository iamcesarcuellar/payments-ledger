import type { Permission } from './types'

/**
 * What the active organization lets its member do: the panel shows an action, a page or a menu entry only to whoever
 * holds the permission it needs (ADR 112, 119). The API checks it again; this only spares people buttons they could not
 * use.
 */
export function can(permissions: readonly string[] | undefined, permission?: Permission): boolean {
  return permission === undefined || (permissions?.includes(permission) ?? false)
}

/** A group of the menu and its entries, each with the permission it needs, if any. */
export interface MenuGroup<T extends { permission?: Permission }> {
  id: string
  items: readonly T[]
}

/** The menu as a member sees it: each group with only the entries their permissions allow, and no group left empty. */
export function visibleGroups<T extends { permission?: Permission }>(
  groups: readonly MenuGroup<T>[],
  permissions: readonly string[] | undefined,
): MenuGroup<T>[] {
  return groups
    .map((group) => ({ id: group.id, items: group.items.filter((item) => can(permissions, item.permission)) }))
    .filter((group) => group.items.length > 0)
}
