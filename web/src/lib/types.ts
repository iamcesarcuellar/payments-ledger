export type Role = 'owner' | 'admin' | 'operator' | 'viewer'

export const ROLES: readonly Role[] = ['owner', 'admin', 'operator', 'viewer']

export type Permission =
  | 'organization.view'
  | 'organization.rename'
  | 'members.view'
  | 'members.manage'
  | 'ownership.manage'

export interface User {
  id: string
  email: string
  displayName: string
}

export interface Organization {
  id: string
  name: string
  role: Role
  permissions: Permission[]
  createdAt: string
}

export interface Me {
  user: User
  organizations: Organization[]
}

export interface Member {
  userId: string
  email: string
  displayName: string
  role: Role
  joinedAt: string
}

export interface Items<T> {
  items: T[]
}
