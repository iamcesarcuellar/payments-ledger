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
  | 'entries.view'
  | 'entries.record'
  | 'holds.view'
  | 'holds.manage'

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

/**
 * Amounts are integers of the currency's minor unit (centavos for COP). They arrive as JSON numbers that
 * never exceed 2^53 - 1, and the panel turns them into BigInt before any arithmetic. The balance is the
 * ledger balance; held is what holds set aside of it (zero on accounts that take no holds), and available
 * is the balance minus what is held.
 */
export interface Balance {
  debits: number
  credits: number
  balance: number
  held: number
  available: number
}

/** What a group holds in one currency, its subgroups included. */
export interface CurrencyTotal {
  currency: string
  balance: number
  held: number
  available: number
}

/**
 * An account of the chart. Groups have no currency; only system accounts have a purpose. Posting
 * accounts carry their balance and groups their totals, when the caller may see entries.
 */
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
  balance: Balance | null
  totals: CurrencyTotal[] | null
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

export type EntryKind = 'manual' | 'reversal' | 'hold_capture'
export type Side = 'debit' | 'credit'

export const ENTRY_KINDS: readonly EntryKind[] = ['manual', 'reversal', 'hold_capture']
export const SIDES: readonly Side[] = ['debit', 'credit']

/** What an entry moves in one currency: its debits, which equal its credits. */
export interface EntryTotal {
  currency: string
  amount: number
}

/** The account of a line as the chart names it; system accounts are named through their purpose. */
export interface LineAccount {
  id: string
  code: string | null
  name: string | null
  origin: AccountOrigin | null
  purpose: string | null
}

export interface EntryLine {
  number: number
  account: LineAccount
  side: Side
  amount: number
  currency: string
}

/** The operation an entry or a hold comes from; the entry that captures a hold comes from that hold. */
export interface Origin {
  type: string
  id: string
}

/** An entry as the list shows it. */
export interface EntrySummary {
  id: string
  kind: EntryKind
  description: string
  recordedAt: string
  recordedBy: string
  origin: Origin | null
  reverses: string | null
  reversedBy: string | null
  lineCount: number
  totals: EntryTotal[]
}

/** A journal entry with its lines. It never changes; a reversal undoes it. */
export interface Entry {
  id: string
  kind: EntryKind
  description: string
  recordedAt: string
  recordedBy: string
  origin: Origin | null
  reverses: string | null
  reversedBy: string | null
  totals: EntryTotal[]
  lines: EntryLine[]
}

export type HoldStatus = 'active' | 'captured' | 'released' | 'expired'

export const HOLD_STATUSES: readonly HoldStatus[] = ['active', 'captured', 'released', 'expired']

/** The held account as the chart names it, with its wallet when it is a wallet's account. */
export interface HoldAccount extends LineAccount {
  walletId: string | null
}

/**
 * Money set aside on an account that may not go negative, until it is captured, released or expires.
 * While active, amount is held; capturedAmount is what its capture moved out, in captureEntryId, and
 * releasedAmount what became available again.
 */
export interface Hold {
  id: string
  status: HoldStatus
  account: HoldAccount
  currency: string
  amount: number
  capturedAmount: number
  releasedAmount: number
  description: string
  createdAt: string
  createdBy: string
  expiresAt: string
  resolvedAt: string | null
  resolvedBy: string | null
  captureEntryId: string | null
  origin: Origin | null
}
