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
  | 'payments.view'
  | 'payments.return'
  | 'keys.view'
  | 'keys.manage'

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

export type DocumentType = 'cc' | 'ce' | 'nit' | 'pp'

export const DOCUMENT_TYPES: readonly DocumentType[] = ['cc', 'ce', 'nit', 'pp']

/** A holder's identity document; a NIT's number ends in a hyphen and its check digit. */
export interface HolderDocument {
  type: DocumentType
  number: string
}

export interface Holder {
  id: string
  kind: HolderKind
  name: string
  externalReference: string
  document: HolderDocument | null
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

export type EntryKind = 'manual' | 'reversal' | 'hold_capture' | 'incoming_payment' | 'payment_return'
export type Side = 'debit' | 'credit'

export const ENTRY_KINDS: readonly EntryKind[] = ['manual', 'reversal', 'hold_capture', 'incoming_payment', 'payment_return']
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

/** Who did what no person does: the rail's confirmations and the worker's jobs (the nil UUID). */
export const SYSTEM_ACTOR = '00000000-0000-0000-0000-000000000000'

export type PaymentStatus = 'received' | 'accepted' | 'rejected' | 'completed' | 'unapplied' | 'failed' | 'returned'

export const PAYMENT_STATUSES: readonly PaymentStatus[] = ['accepted', 'rejected', 'completed', 'unapplied', 'failed', 'returned']

/** Reasons of ISO 20022's external list of status reasons, as the ledger and the rail use them. */
export type StatusReason = 'AC03' | 'AC04' | 'AM02' | 'AM03' | 'AM05' | 'AB05' | 'AB06' | 'MS03'

export type ReturnStatus = 'pending' | 'completed' | 'rejected'

export type ReturnReason = 'requested_by_holder' | 'not_recognized' | 'duplicate_payment' | 'suspected_fraud' | 'wallet_closed' | 'other'

export const RETURN_REASONS: readonly ReturnReason[] = [
  'requested_by_holder',
  'not_recognized',
  'duplicate_payment',
  'suspected_fraud',
  'wallet_closed',
  'other',
]

/** The return of a payment, whole and through the rail; its money stays apart until the rail answers. */
export interface PaymentReturn {
  id: string
  status: ReturnStatus
  reason: ReturnReason
  amount: number
  currency: string
  requestedAt: string
  requestedBy: string
  resolvedAt: string | null
  rejectionReason: StatusReason | null
  holdId: string | null
  entryId: string | null
}

/** An incoming payment of the instant-payment rail. The payer is as the rail delivered it. */
export interface Payment {
  id: string
  status: PaymentStatus
  reason: StatusReason | null
  amount: number | null
  currency: string
  payer: { name: string; account: string | null; participant: string }
  key: { type: string; value: string }
  reference: string | null
  wallet: { id: string; holderName: string | null; accountId: string | null; accountCode: string | null } | null
  entryId: string | null
  railTransactionId: string
  endToEndId: string
  orderedAt: string | null
  receivedAt: string
  decidedAt: string | null
  settledAt: string | null
  failedAt: string | null
  returnedAt: string | null
  latestReturn: PaymentReturn | null
}

export type KeyType = 'document' | 'mobile' | 'email' | 'alphanumeric' | 'merchant_code'

export const KEY_TYPES: readonly KeyType[] = ['document', 'mobile', 'email', 'alphanumeric', 'merchant_code']

export type KeyStatus = 'pending' | 'active' | 'cancelling' | 'cancelled' | 'refused'

/** A payment key of a wallet: in the ledger and in the rail's directory, or in neither. */
export interface WalletKey {
  id: string
  walletId: string
  type: KeyType
  value: string
  status: KeyStatus
  createdAt: string
  createdBy: string
  activatedAt: string | null
  cancelledAt: string | null
  refusal: string | null
}

/** A QR code of a wallet's key, for the simulated rail only. */
export interface QrCode {
  kind: 'static' | 'dynamic'
  content: string
  keyId: string
  keyType: KeyType
  keyValue: string
  amount: number | null
  currency: string
  reference: string | null
  merchantName: string
  merchantCity: string
  merchantCategory: string
}

/** The simulated rail's own records, as its API shows them. Holders' names are always masked. */
export interface SimTransfer {
  id: string
  status: 'pending' | 'settled' | 'rejected'
  reason: StatusReason | null
  channel: 'key' | 'static_qr' | 'dynamic_qr'
  amount: number
  currency: string
  keyType: string
  keyValue: string
  creditorParticipant: string | null
  creditorAccount: string | null
  creditorMaskedName: string | null
  debtorParticipant: string
  debtorName: string
  debtorAccount: string
  endToEndId: string
  reference: string | null
  faults: string[]
  creditorAnswer: 'ACCP' | 'RJCT' | null
  acceptedAt: string
  deadlineAt: string
  deliveredAt: string | null
  answeredAt: string | null
  resolvedAt: string | null
  notifiedAt: string | null
}

export type FaultKind = 'reject' | 'slow_delivery' | 'slow_confirmation' | 'duplicate' | 'drop_response' | 'drop_confirmation'
export type FaultMode = 'off' | 'next' | 'on'

export const FAULT_MODES: readonly FaultMode[] = ['off', 'next', 'on']

export interface SimFault {
  kind: FaultKind
  mode: FaultMode
  seconds: number
  copies: number
  updatedAt: string
}

export interface SimParticipant {
  id: string
  kind: 'ledger' | 'external'
  name: string
  reference: string | null
  deliveryUrl: string | null
  createdAt: string
}

export interface SimPosition {
  participantId: string
  participantName: string
  currency: string
  received: number
  sent: number
  net: number
}

export interface SimReturn {
  id: string
  transferId: string | null
  participantId: string
  messageId: string
  amount: number
  currency: string
  reason: string | null
  status: 'settled' | 'rejected'
  rejectionReason: StatusReason | null
  faults: string[]
  receivedAt: string
}

export interface SimResolution {
  type: string
  value: string
  participantId: string
  participantName: string | null
  accountReference: string
  maskedName: string
  merchant: boolean
}

export interface SimKey extends SimResolution {
  id: string
  status: 'active' | 'cancelled'
  registeredAt: string
  cancelledAt: string | null
}

export interface SimQrRead {
  valid: boolean
  crcValid: boolean
  problem: string | null
  initiation: 'static' | 'dynamic' | null
  keyType: string | null
  keyValue: string | null
  amount: number | null
  currency: string | null
  reference: string | null
  merchantName: string | null
  merchantCity: string | null
  merchantCategory: string | null
  resolution: SimResolution | null
}
