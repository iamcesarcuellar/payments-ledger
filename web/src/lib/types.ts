export type Role = 'owner' | 'admin' | 'operator' | 'viewer'

export const ROLES: readonly Role[] = ['owner', 'admin', 'operator', 'viewer']

export type Permission =
  | 'organization.view'
  | 'organization.rename'
  | 'members.view'
  | 'members.manage'
  | 'ownership.manage'
  | 'accounts.view'
  | 'accounts.manage'
  | 'wallets.view'
  | 'wallets.manage'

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

export interface Page<T> {
  items: T[]
  nextCursor: string | null
}

export interface Currency {
  code: string
  minorUnits: number
}

export type AccountType = 'asset' | 'liability' | 'equity' | 'income' | 'expense'
export type NormalSide = 'debit' | 'credit'
export type AccountKind = 'group' | 'posting'
export type AccountStatus = 'active' | 'closed'
export type BalanceConstraint = 'none' | 'non_negative'
export type AccountOrigin = 'system' | 'custom' | 'wallet'
export type HolderKind = 'customer' | 'merchant'

export const HOLDER_KINDS: readonly HolderKind[] = ['customer', 'merchant']
export const ACCOUNT_STATUSES: readonly AccountStatus[] = ['active', 'closed']
export const BALANCE_CONSTRAINTS: readonly BalanceConstraint[] = ['none', 'non_negative']

/** An account of the chart. Groups have no currency; only system accounts have a purpose. */
export interface Account {
  id: string
  code: string
  name: string
  type: AccountType
  normalSide: NormalSide
  kind: AccountKind
  currency: string | null
  parentId: string | null
  balanceConstraint: BalanceConstraint
  origin: AccountOrigin
  purpose: string | null
  status: AccountStatus
  createdAt: string
  closedAt: string | null
}

export interface Holder {
  id: string
  kind: HolderKind
  name: string
  externalReference: string
}

/** A wallet: its holder and its ledger account. Its status is the account's. */
export interface Wallet {
  id: string
  currency: string
  status: AccountStatus
  holder: Holder
  account: Account
  createdAt: string
  closedAt: string | null
}
