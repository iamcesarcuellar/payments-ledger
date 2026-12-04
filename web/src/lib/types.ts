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
  | 'personal.data.view'
  | 'entries.view'
  | 'entries.record'
  | 'holds.view'
  | 'holds.manage'
  | 'payments.view'
  | 'payments.return'
  | 'payments.refund'
  | 'payouts.view'
  | 'payouts.request'
  | 'payout.batches.close'
  | 'pricing.view'
  | 'pricing.manage'
  | 'keys.view'
  | 'keys.manage'
  | 'webhooks.view'
  | 'webhooks.manage'
  | 'events.view'
  | 'reconciliation.view'
  | 'reconciliation.resolve'
  | 'reconciliation.approve'
  | 'tokens.view'
  | 'tokens.manage'
  | 'security.view'
  | 'reports.view'
  | 'seals.view'
  | 'seals.manage'
  | 'invariants.view'
  | 'invariants.evaluate'
  | 'dashboard.view'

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

/** An open invitation: the address joins the organization with the role when its person signs in or registers. */
export interface Invitation {
  id: string
  email: string
  role: Role
  invitedBy: string
  invitedAt: string
}

/** What the sign-in and registration forms need to know before they are sent. */
export interface AuthSettings {
  passwordMinLength: number
  passwordMaxLength: number
  /** Whether the synthetic sample accounts of the local stack exist here. */
  sampleAccounts: boolean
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

export type EntryKind =
  | 'manual'
  | 'reversal'
  | 'hold_capture'
  | 'incoming_payment'
  | 'payment_return'
  | 'payout_request'
  | 'payout_cancellation'
  | 'payout_settlement'
  | 'payout_rejection'
  | 'payout_return'
  | 'reconciliation_adjustment'
export type Side = 'debit' | 'credit'

export const ENTRY_KINDS: readonly EntryKind[] = [
  'manual',
  'reversal',
  'hold_capture',
  'incoming_payment',
  'payment_return',
  'payout_request',
  'payout_cancellation',
  'payout_settlement',
  'payout_rejection',
  'payout_return',
  'reconciliation_adjustment',
]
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
  /** The seal that holds the entry; null while it waits for one. */
  sealNumber: number | null
}

/**
 * A journal entry with its lines. It never changes; a reversal undoes it. Reversible says whether it may be
 * reversed by hand: never a reversal, an entry reversed already, or one an operation recorded (a payment's, a
 * return's, the capture of a hold that comes from an operation), which only its operation undoes.
 */
export interface Entry {
  id: string
  kind: EntryKind
  description: string
  recordedAt: string
  recordedBy: string
  origin: Origin | null
  reverses: string | null
  reversedBy: string | null
  reversible: boolean
  totals: EntryTotal[]
  lines: EntryLine[]
  sealNumber: number | null
  tAccounts: TAccount[]
  checks: BalanceCheck[]
}

/**
 * How far the read projection an answer comes from has come. A consumer builds it from the event log: complete means it
 * showed every movement the ledger had at checkedAt; otherwise it shows every movement recorded before upToDate. While
 * it is rebuilt from the start of the event log (rebuilding), it may be incomplete.
 */
export interface ProjectionFreshness {
  status: 'ready' | 'rebuilding'
  complete: boolean
  upToDate: string
  checkedAt: string
}

/** One line of an entry as a movement of its account, with the balance it left on the account's normal side (it may be negative). */
export interface Movement {
  entryId: string
  lineNumber: number
  entryKind: EntryKind
  origin: Origin | null
  reverses: string | null
  side: Side
  amount: number
  currency: string
  recordedAt: string
  balanceAfter: number
}

/** A page of an account's movements, newest first, and how far their projection has come. */
export interface MovementPage {
  accountId: string
  currency: string
  normalSide: NormalSide
  items: Movement[]
  nextCursor: string | null
  projection: ProjectionFreshness
}

/** What moved an account in a period: its balance before and after, on its normal side, and the period's totals. */
export interface MovementSummary {
  accountId: string
  currency: string
  normalSide: NormalSide
  from: string | null
  to: string
  openingBalance: number
  debits: number
  credits: number
  closingBalance: number
  movements: number
  projection: ProjectionFreshness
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

export const PAYMENT_STATUSES: readonly PaymentStatus[] = [
  'accepted',
  'rejected',
  'completed',
  'unapplied',
  'failed',
  'returned',
]

/** Reasons of ISO 20022's external list of status reasons, as the ledger and the rail use them. */
export type StatusReason = 'AC03' | 'AC04' | 'AM02' | 'AM03' | 'AM05' | 'AB05' | 'AB06' | 'MS03'

export type ReturnStatus = 'pending' | 'completed' | 'rejected'

export type ReturnReason =
  'requested_by_holder' | 'not_recognized' | 'duplicate_payment' | 'suspected_fraud' | 'wallet_closed' | 'other'

export const RETURN_REASONS: readonly ReturnReason[] = [
  'requested_by_holder',
  'not_recognized',
  'duplicate_payment',
  'suspected_fraud',
  'wallet_closed',
  'other',
]

/**
 * The return of a payment, whole and through the rail; its money stays apart until the rail answers. The wallet
 * gives back the net it received (holdId, entryId) and the organization what it charged (chargesAmount, given
 * back by chargesEntryId once the return is completed). A payment whose net was zero has no hold and no entryId.
 */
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
  chargesAmount: number
  chargesEntryId: string | null
}

/**
 * An incoming payment of the instant-payment rail. The payer is as the rail delivered it. Charges are what it was
 * charged when it was credited to a wallet (null before that, for unapplied payments and for those credited before
 * charges existed); availableAt is when its net became or becomes available, and releaseHoldId the hold that sets
 * the net apart until then. refundedAmount is what its completed refunds gave back and refundPendingAmount what its
 * refunds waiting for the rail keep apart; together they never exceed amount.
 */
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
  charges: PaymentCharges | null
  availableAt: string | null
  releaseHoldId: string | null
  refundedAmount: number
  refundPendingAmount: number
}

export type RefundStatus = 'pending' | 'completed' | 'rejected'

export type RefundReason = 'requested_by_payer' | 'goods_returned' | 'order_cancelled' | 'overpayment' | 'other'

export const REFUND_REASONS: readonly RefundReason[] = [
  'requested_by_payer',
  'goods_returned',
  'order_cancelled',
  'overpayment',
  'other',
]

/**
 * A refund of part or all of a payment, through the rail. Its money stays apart in the hold holdId until the rail
 * answers; entryId is the capture of that hold once the rail settled it. The payment's charges stay as they were.
 */
export interface PaymentRefund {
  id: string
  paymentId: string
  status: RefundStatus
  reason: RefundReason
  amount: number
  currency: string
  requestedAt: string
  requestedBy: string
  resolvedAt: string | null
  rejectionReason: StatusReason | null
  holdId: string
  entryId: string | null
}

export type PayoutStatus = 'requested' | 'cancelled' | 'batched' | 'sent' | 'paid' | 'rejected' | 'returned'

export const PAYOUT_STATUSES: readonly PayoutStatus[] = [
  'requested',
  'cancelled',
  'batched',
  'sent',
  'paid',
  'rejected',
  'returned',
]

/** Why the bank rejected or returned a payout: external codes of ISO 20022. */
export type BankReason = 'AC01' | 'AC04' | 'AC06' | 'AM04' | 'RC01' | 'MS03'

/** Where the money of a cancelled, rejected or returned payout went back: its wallet, or 2700 when it was closed. */
export type CreditedTo = 'wallet' | 'payouts_to_return'

export type BankAccountType = 'savings' | 'checking'

export const BANK_ACCOUNT_TYPES: readonly BankAccountType[] = ['savings', 'checking']

/** A bank of the bank's directory. */
export interface DestinationBank {
  code: string
  name: string
}

/**
 * A bank account a wallet is paid out to, with its holder's name and document as the wallet had them when it was added.
 * bankName is null when the bank's directory did not list bankCode: the bank then rejects every payout to it.
 */
export interface PayoutDestination {
  id: string
  walletId: string
  bankCode: string
  bankName: string | null
  accountType: BankAccountType
  accountNumber: string
  holder: { name: string; documentType: DocumentType; documentNumber: string }
  status: 'active' | 'inactive'
  createdAt: string
  createdBy: string
  deactivatedAt: string | null
  deactivatedBy: string | null
}

/** One step of a payout's timeline, with its entry when it moved money and the bank's reason when it has one. */
export interface PayoutStep {
  step: PayoutStatus
  at: string
  entryId: string | null
  reason: BankReason | null
  creditedTo: CreditedTo | null
  by: string | null
  batchId: string | null
  batchNumber: number | null
}

/** What one transaction of the bank's files said of a payout, and what it did here. */
export interface PayoutBankAnswer {
  answer: 'paid' | 'rejected' | 'returned'
  reason: BankReason | null
  outcome: 'applied' | 'repeated' | 'contradictory' | 'unknown' | 'waiting'
  recordedAt: string
}

/**
 * A payout to a bank account. Its money left the wallet when it was requested and waits in 2300 until the bank
 * answers. One payout read on its own carries bankAnswers and, when a return of the bank waits for its payment,
 * waitingReturn.
 */
export interface Payout {
  id: string
  status: PayoutStatus
  amount: number
  currency: string
  wallet: { id: string; holderName: string | null; accountId: string | null; accountCode: string | null }
  destination: PayoutDestination | null
  reason: BankReason | null
  creditedTo: CreditedTo | null
  requestedAt: string
  requestedBy: string
  batchId: string | null
  batchNumber: number | null
  batchPosition: number | null
  steps: PayoutStep[]
  bankAnswers: PayoutBankAnswer[]
  waitingReturn: { reason: BankReason; receivedAt: string } | null
}

export type BatchStatus = 'closed' | 'sent' | 'answered'

export const BATCH_STATUSES: readonly BatchStatus[] = ['closed', 'sent', 'answered']

/** A batch of payouts and its file, built once; sha256 is the file's fingerprint in hexadecimal. */
export interface PayoutBatch {
  id: string
  number: number
  status: BatchStatus
  cutoff: 'scheduled' | 'manual'
  closedAt: string
  closedBy: string
  payoutCount: number
  controlSum: number
  currency: string
  file: { name: string; type: string; messageId: string; sha256: string; size: number }
  sentAt: string | null
  bankFileId: string | null
  sendAttempts: number
  lastAttemptAt: string | null
  lastError: string | null
  statusQueries: number
  answeredAt: string | null
}

/** A file the bank published about a batch's payouts, as the ledger took it. */
export interface PayoutBankFile {
  id: string
  bankFileId: string
  sequence: number
  type: string
  messageId: string
  sha256: string
  status: 'received' | 'applied' | 'repeated' | 'unreadable'
  receivedAt: string
  appliedAt: string | null
}

export interface PayoutBatchDetail {
  batch: PayoutBatch
  payouts: Payout[]
  bankFiles: PayoutBankFile[]
}

export type Rail = 'instant'
export type WithholdingTax = 'income' | 'vat' | 'ica'
export type ChargeConcept = 'fee' | 'vat' | 'withholding'

export const WITHHOLDING_TAXES: readonly WithholdingTax[] = ['income', 'vat', 'ica']

/**
 * Pricing. Rates are integers in thousandths of a percent (1200 is 1.2 %, 100000 is 100 %); delays are whole
 * seconds (0 is available at once). Every setting is a history of versions, newest first, and a version applies
 * to the payments credited from the moment it was saved.
 */

/**
 * A version of a fee tariff: the organization's default (walletId null) or a merchant's exception. A version
 * that is not enabled ends the tariff, and its four terms are null: no fee for the default, the organization's
 * default again for an exception. The fee is the rate of the amount, rounded half up, plus the fixed amount,
 * kept within the minimum and the maximum when they are set.
 */
export interface FeeTariff {
  id: string
  rail: Rail
  walletId: string | null
  enabled: boolean
  rate: number | null
  fixedAmount: number | null
  minimumAmount: number | null
  maximumAmount: number | null
  currency: 'COP'
  effectiveFrom: string
  createdBy: string
}

/** A version of the organization's VAT rate on the fee; it may be zero. */
export interface VatRate {
  id: string
  rate: number
  effectiveFrom: string
  createdBy: string
}

/** A version of a withholding rule: its name, its rate of the payment's amount and whether it is on. */
export interface WithholdingVersion {
  id: string
  ruleId: string
  name: string
  rate: number
  enabled: boolean
  effectiveFrom: string
  createdBy: string
}

/** A withholding rule: its tax, the label it carries on withholding summaries for ever, and its versions. */
export interface WithholdingRule {
  id: string
  tax: WithholdingTax
  createdAt: string
  createdBy: string
  current: WithholdingVersion
  versions: WithholdingVersion[]
}

/**
 * A version of a release delay: the organization's default for merchants (walletId null, always enabled) or a
 * merchant's exception; an exception that is not enabled sends the merchant back to the default.
 */
export interface ReleaseDelay {
  id: string
  walletId: string | null
  enabled: boolean
  delaySeconds: number | null
  effectiveFrom: string
  createdBy: string
}

/** A version of the organization's details as withholding agent. The NIT carries its check digit. */
export interface WithholdingAgent {
  id: string
  legalName: string
  nit: string
  address: string
  city: string
  effectiveFrom: string
  createdBy: string
}

/** The version in force now (the latest; null when there was never one) and every version, newest first. */
export interface History<T> {
  current: T | null
  versions: T[]
}

/**
 * The organization's pricing. Without a fee in force no fee is charged, without a VAT rate no VAT, and without a
 * release delay the money is available at once; no withholding rule is switched on before the agent's details exist.
 */
export interface Pricing {
  rail: Rail
  fee: History<FeeTariff>
  vat: History<VatRate>
  withholdings: {
    maxEnabled: number
    maxTotalRate: number
    enabledCount: number
    enabledRate: number
    /** Oldest first: the order they are applied in when they do not fit. */
    rules: WithholdingRule[]
  }
  release: History<ReleaseDelay>
  agent: History<WithholdingAgent>
}

/** Where what applies to a merchant comes from. */
export type PricingSource = 'merchant' | 'organization' | 'none'

/** A merchant's exceptions, and what a payment credited to its wallet now pays and waits. */
export interface MerchantPricing {
  walletId: string
  fee: {
    exception: History<FeeTariff>
    effective: { source: PricingSource; tariff: FeeTariff | null }
  }
  release: {
    exception: History<ReleaseDelay>
    effective: { source: PricingSource; delay: ReleaseDelay | null }
  }
}

export type PaymentConcept = 'incoming_instant_payments'

/** One line of a withholding summary: a rule as it was applied, and the payments it withheld from. */
export interface WithholdingLine {
  ruleId: string
  tax: WithholdingTax
  concept: string
  rate: number
  payments: number
  base: number
  withheld: number
}

/**
 * What was withheld from a merchant's payments in a year, in Colombia time: the completed payments that were not
 * returned, by the date they were credited. Payments, totalBase and totalWithheld count each payment once.
 */
export interface WithholdingSummary {
  year: number
  city: string
  agent: { legalName: string; nit: string; address: string; city: string }
  merchant: { walletId: string; name: string; document: HolderDocument }
  currency: 'COP'
  paymentConcept: PaymentConcept
  payments: number
  totalBase: number
  totalWithheld: number
  lines: WithholdingLine[]
  generatedAt: string
}

/**
 * One charge of a payment, written for good when it was credited. The base is the payment's amount, or the fee
 * for VAT; amount is less than calculatedAmount when the charge was cut to fit, and may be zero.
 */
export interface Charge {
  number: number
  concept: ChargeConcept
  tax: WithholdingTax | null
  name: string | null
  base: number
  rate: number
  fixedAmount: number | null
  minimumAmount: number | null
  maximumAmount: number | null
  calculatedAmount: number
  amount: number
  versionId: string
  ruleId: string | null
}

/** What a payment credited to a wallet was charged, in order (fee, VAT, withholdings). Amount is net plus charged. */
export interface PaymentCharges {
  amount: number
  charged: number
  net: number
  currency: string
  creditedAt: string
  releaseDelaySeconds: number
  items: Charge[]
  undoneAt: string | null
  undoneBy: string | null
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

export type FaultKind =
  'reject' | 'slow_delivery' | 'slow_confirmation' | 'duplicate' | 'drop_response' | 'drop_confirmation'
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

/** The simulated bank's own records, as the simulator's API shows them. */
export interface SimDayClose {
  businessDate: string
  nextDate: string
  closedAt: string
  batches: number
  paid: number
  rejected: number
  returned: number
  published: number
}

export interface SimBank {
  businessDate: string
  lastClose: SimDayClose | null
}

export interface SimBankAccount {
  participantId: string
  participantName: string
  participantReference: string | null
  accountNumber: string
  currency: string
  balance: number
  lastSequence: number
  openedAt: string
  updatedAt: string
}

export interface SimBankDeposit {
  id: string
  participantId: string
  reference: string
  amount: number
  businessDate: string
  depositedAt: string
}

export interface SimBankFile {
  id: string
  participantId: string
  direction: 'received' | 'published'
  type: string
  messageId: string
  sha256: string
  size: number
  businessDate: string
  createdAt: string
  batchId: string | null
  sequence: number | null
  publishedAt: string | null
  publishOn: string | null
  withheld: boolean
  faults: string[]
}

export type BankFaultKind = 'late_report' | 'duplicate_report' | 'lost_report' | 'return_paid'

export const BANK_FAULT_KINDS: readonly BankFaultKind[] = [
  'late_report',
  'duplicate_report',
  'lost_report',
  'return_paid',
]

export interface SimBankFault {
  kind: BankFaultKind
  mode: FaultMode
  updatedAt: string
}

/**
 * A test receiver of the simulator for the ledger's webhook deliveries: url is the address to give the ledger, inside
 * the stack. failNext is how many of the next deliveries it answers with 500, and slowNext how many it answers only
 * after slowSeconds. It never shows its secret back.
 */
export interface SimWebhookReceiver {
  name: string
  url: string
  secretSet: boolean
  secretUpdatedAt: string | null
  failNext: number
  slowNext: number
  slowSeconds: number
  received: number
  createdAt: string
}

/** A delivery a test receiver took, as it arrived. signatureValid is null when the receiver had no secret to check it with. */
export interface SimWebhookReceived {
  id: string
  receiver: string
  eventId: string | null
  eventType: string | null
  timestamp: string | null
  signature: string | null
  signatureValid: boolean | null
  answeredStatus: number
  delayedMs: number
  receivedAt: string
  body: string
}

export type WebhookStatus = 'active' | 'paused' | 'disabled'

/** Who disabled a webhook: a member, or the ledger itself after failed deliveries in a row. */
export type WebhookDisabledReason = 'by_member' | 'consecutive_failures'

/**
 * An address the organization's events are delivered to, each delivery signed with its secret. The API sends the secret
 * only in the answer that creates the webhook or rotates its secret.
 */
export interface Webhook {
  id: string
  url: string
  description: string
  eventTypes: string[]
  status: WebhookStatus
  disabledReason: WebhookDisabledReason | null
  statusChangedAt: string
  statusChangedBy: string
  consecutiveFailures: number
  secretRotatedAt: string
  createdAt: string
  createdBy: string
  secret?: string
}

/** An event type a webhook may take, with the version of its schema and the topic its events travel in. */
export interface WebhookEventType {
  type: string
  version: number
  topic: string
}

export type WebhookDeliveryStatus = 'pending' | 'delivered' | 'failed'

export const WEBHOOK_DELIVERY_STATUSES: readonly WebhookDeliveryStatus[] = ['pending', 'delivered', 'failed']

/** One event on its way to one webhook, tried again with growing waits until it is delivered or fails. */
export interface WebhookDelivery {
  id: string
  eventId: string
  eventType: string
  eventOccurredAt: string
  status: WebhookDeliveryStatus
  attemptCount: number
  nextAttemptAt: string | null
  lastAttemptAt: string | null
  deliveredAt: string | null
  failedAt: string | null
  resendRequestedAt: string | null
  createdAt: string
}

/** An attempt that did not reach its destination does not tell why (ADR 172): it is unreachable, whatever the reason. */
export type WebhookAttemptOutcome = 'delivered' | 'http_error' | 'unreachable'

/**
 * One try of a delivery: when it started, what the receiver answered and how long it took (neither when it was not
 * reached), and whether a member asked for it.
 */
export interface WebhookAttempt {
  number: number
  startedAt: string
  durationMs: number | null
  statusCode: number | null
  outcome: WebhookAttemptOutcome
  error: string | null
  manual: boolean
}

/** A delivery with its attempts and the event it carries. */
export interface WebhookDeliveryDetail {
  delivery: WebhookDelivery
  attempts: WebhookAttempt[]
  event: unknown
}

/** Reconciliation against the rail's settlement files. Amounts are integers of COP's minor unit. */
export type SettlementFileStatus = 'waiting_previous' | 'validated' | 'rejected' | 'reconciled'

export const SETTLEMENT_FILE_STATUSES: readonly SettlementFileStatus[] = [
  'waiting_previous',
  'validated',
  'rejected',
  'reconciled',
]

export type DifferenceType = 'missing_in_ledger' | 'missing_in_rail' | 'amount_mismatch' | 'duplicate' | 'late'

export const DIFFERENCE_TYPES: readonly DifferenceType[] = [
  'missing_in_ledger',
  'missing_in_rail',
  'amount_mismatch',
  'duplicate',
  'late',
]

export type DifferenceStatus = 'open' | 'closed'

export type DifferenceClosing = 'adjusted' | 'late' | 'reversed'

/** What a file's reconciliation left on it: balances at that moment, lines matched and differences opened by type. */
export interface FilePhoto {
  ledgerBalance: number
  inTransit: number
  openAmount: number
  unexplained: number
  matchedLines: number
  differencesOpened: Partial<Record<DifferenceType, number>>
}

export interface SettlementFile {
  id: string
  messageId: string
  sequence: number | null
  settlementDate: string | null
  periodFrom: string | null
  periodTo: string | null
  currency: string | null
  openingBalance: number | null
  closingBalance: number | null
  lineCount: number | null
  creditCount: number | null
  creditSum: number | null
  debitCount: number | null
  debitSum: number | null
  sha256: string
  size: number
  receivedAt: string
  status: SettlementFileStatus
  rejectionReason: string | null
  validatedAt: string | null
  reconciledAt: string | null
  photo: FilePhoto | null
}

/** A line of a settlement file: a transfer received (credit) or a return sent (debit), and what became of it. */
export interface SettlementFileLine {
  lineNo: number
  direction: Side
  kind: 'transfer' | 'return'
  amount: number
  reference: string
  endToEndId: string | null
  originalTransactionId: string | null
  settlementDate: string
  bookedAt: string
  role: 'primary' | 'duplicate' | null
  openDifferenceId: string | null
}

export interface SettlementFileReceipt {
  mailboxSequence: number
  outcome: 'stored' | 'repeated' | 'conflict'
  detail: string | null
  receivedAt: string
}

export interface SettlementFileDetail {
  file: SettlementFile
  lines: SettlementFileLine[]
  differences: ReconciliationDifference[]
  receipts: SettlementFileReceipt[]
}

/**
 * A difference: what the file says minus what the ledger says of one operation, as an effect on the organization's
 * position at the rail (positive when the rail says there is more).
 */
export interface ReconciliationDifference {
  id: string
  type: DifferenceType
  amount: number
  currency: string
  reference: string | null
  fileId: string
  status: DifferenceStatus
  closedHow: DifferenceClosing | null
  lateByMs: number | null
  cause: 'rail' | 'ledger' | 'reversal' | null
  undoesDifferenceId: string | null
  dueAt: string
  openedAt: string
  closedAt: string | null
}

/** A line of the rail clearing account that formed a difference. */
export interface ClearingLine {
  entryId: string
  lineNo: number
  side: Side
  amount: number
  recordedAt: string
  entryKind: EntryKind
  reference: string | null
}

export interface AccountRef {
  id: string
  code: string
  name: string
}

/** The adjusting entry a difference has: fixed by the difference, never typed. */
export interface PlannedEntry {
  debit: AccountRef | null
  credit: AccountRef | null
  amount: number
  currency: string
}

export type AdjustmentStatus = 'pending' | 'approved' | 'rejected' | 'withdrawn' | 'cancelled'

export interface Adjustment {
  id: string
  differenceId: string
  status: AdjustmentStatus
  amount: number
  effect: number
  debitAccountId: string
  creditAccountId: string
  proposedBy: string
  proposedAt: string
  proposalNote: string
  decidedBy: string | null
  decidedAt: string | null
  decisionNote: string | null
  cancelReason: 'late' | 'reversed' | null
  entryId: string | null
}

export type DifferenceHistoryWhat =
  'opened' | 'proposed' | 'approved' | 'rejected' | 'withdrawn' | 'cancelled' | 'closed'

export interface DifferenceHistoryItem {
  what: DifferenceHistoryWhat
  actor: string
  adjustmentId: string | null
  detail: string | null
  at: string
}

export interface DifferenceDetail {
  difference: ReconciliationDifference
  fileLine: SettlementFileLine | null
  ledgerLines: ClearingLine[]
  entry: PlannedEntry
  file: SettlementFile | null
  adjustments: Adjustment[]
  history: DifferenceHistoryItem[]
  undoes: ReconciliationDifference | null
}

/** The proof of balance: ledger balance = file closing + in transit − open differences; unexplained must be zero. */
export interface ReconciliationProof {
  reconciled: boolean
  file: { id: string; sequence: number; settlementDate: string; cut: string } | null
  ledgerBalance: number
  closingBalance: number
  inTransit: number
  openDifferences: number
  openAmount: number
  unexplained: number
  holds: boolean
  currency: string
  checkedAt: string
}

export interface MailboxRead {
  answered: boolean
  entries: number
  stored: number
  repeated: number
  conflicts: number
  rejected: number
  lastSequence: number
}

/** The simulated rail's settlement day, files and differences, as the simulator's API shows them. */
export interface SimSettlementClose {
  settlementDate: string
  nextDate: string
  closedAt: string
  files: number
  lines: number
  differences: number
  repeated: boolean
}

export interface SimSettlement {
  settlementDate: string
  closes: number
  lastClose: SimSettlementClose | null
}

export interface SimStatement {
  id: string
  participantId: string
  sequence: number
  settlementDate: string
  messageId: string
  periodFrom: string
  periodTo: string
  openingBalance: number
  closingBalance: number
  creditCount: number
  creditSum: number
  debitCount: number
  debitSum: number
  sha256: string
  size: number
  createdAt: string
}

export type StatementDifferenceKind = 'omitted' | 'phantom' | 'altered' | 'duplicate' | 'late'

export const STATEMENT_DIFFERENCE_KINDS: readonly StatementDifferenceKind[] = [
  'omitted',
  'phantom',
  'altered',
  'duplicate',
  'late',
]

export interface SimStatementDifference {
  id: string
  statementId: string
  participantId: string
  kind: StatementDifferenceKind
  applied: boolean
  reference: string | null
  settlementId: string | null
  direction: Side | null
  settledAmount: number | null
  fileAmount: number | null
  lineNo: number | null
  note: string | null
  createdAt: string
}

export interface SimStatementRequest {
  participantId: string
  omitted: number
  phantom: number
  altered: number
  duplicate: number
  late: number
  requestedAt: string | null
}

export interface SimSettlementPosition {
  participantId: string
  participantName: string
  railPosition: number
  lastFileClosing: number | null
  lastFileSequence: number | null
  lastFileDate: string | null
}

export interface SimMailboxFault {
  kind: 'repeated_file'
  mode: FaultMode
  updatedAt: string
}

/** Who did something: a person signed in to the panel, an API token of the organization, or the system itself. */
export type ActorKind = 'person' | 'token' | 'system'

export type ApiTokenStatus = 'active' | 'expired' | 'revoked'

/** An API token. Its secret comes only in the answer that created it, and never again. */
export interface ApiToken {
  id: string
  name: string
  prefix: string
  scopes: Permission[]
  status: ApiTokenStatus
  createdBy: string
  createdByKind: ActorKind
  createdAt: string
  expiresAt: string | null
  lastUsedAt: string | null
  revokedAt: string | null
  revokedBy: string | null
  revokedByKind: ActorKind | null
  secret?: string
}

export interface TokenScopes {
  grantable: Permission[]
  peopleOnly: Permission[]
}

/** What a row of the security trail records. */
export type SecurityEventKind =
  | 'signed_in'
  | 'sign_in_failed'
  | 'sign_in_wait_imposed'
  | 'registration_wait_imposed'
  | 'signed_out'
  | 'password_changed'
  | 'password_change_failed'
  | 'token_created'
  | 'token_revoked'
  | 'member_invited'
  | 'invitation_cancelled'
  | 'invitation_accepted'
  | 'role_changed'
  | 'member_removed'
  | 'adjustment_approved'
  | 'adjustment_rejected'

/**
 * A row of the organization's security trail: who acted (absent when nobody is known, as in a failed sign-in), the
 * person it concerns, the token, invitation or adjustment it is about, the role given and the one before, the wait a
 * failure imposed, and the client's address as the API saw it.
 */
export interface SecurityEvent {
  id: string
  kind: SecurityEventKind
  occurredAt: string
  actorId: string | null
  actorKind: ActorKind | null
  userId: string | null
  subjectId: string | null
  role: Role | null
  previousRole: Role | null
  waitSeconds: number | null
  address: string | null
}

/** One of a report's equalities, with both of its sides. */
export interface ReportCheck {
  name: string
  left: number
  right: number
  holds: boolean
}

export interface StatementLine {
  entryId: string
  lineNumber: number
  entryKind: EntryKind
  origin: { type: string; id: string } | null
  reverses: string | null
  side: 'debit' | 'credit'
  amount: number
  recordedAt: string
  balanceAfter: number
}

export interface StatementCoverage {
  complete: boolean
  reason: 'period_not_ended' | 'projection_behind' | null
  upToDate: string
  checkedAt: string
  projectionStatus: 'ready' | 'rebuilding'
}

export interface Statement {
  accountId: string
  accountCode: string
  accountName: string
  walletId: string | null
  currency: string
  normalSide: NormalSide
  from: string
  to: string
  openingBalance: number
  debits: number
  credits: number
  closingBalance: number
  movements: number
  check: ReportCheck
  coverage: StatementCoverage
  items: StatementLine[]
  nextCursor: string | null
}

export interface TrialBalanceRow {
  accountId: string
  code: string
  name: string
  purpose: string | null
  type: AccountType
  kind: AccountKind
  level: number
  parentId: string | null
  walletId: string | null
  normalSide: NormalSide
  openingBalance: number
  debits: number
  credits: number
  closingBalance: number
  ledgerBalance: number | null
}

export interface TrialBalance {
  currency: string
  from: string
  to: string | null
  asOf: string
  rows: TrialBalanceRow[]
  totalDebits: number
  totalCredits: number
  openingDebitBalances: number
  openingCreditBalances: number
  closingDebitBalances: number
  closingCreditBalances: number
  checks: ReportCheck[]
  balanced: boolean
}

export interface SettlementCategory {
  count: number
  amount: number
}

export type SettlementOperationType =
  | 'payment'
  | 'return'
  | 'refund'
  | 'payout_requested'
  | 'payout_cancelled'
  | 'payout_paid'
  | 'payout_rejected'
  | 'payout_returned'
  | 'other'

export interface SettlementOperation {
  type: SettlementOperationType
  operationId: string | null
  paymentId: string | null
  entryId: string | null
  entryKind: EntryKind
  recordedAt: string
  gross: number | null
  fee: number | null
  vat: number | null
  withholdings: number | null
  payoutAmount: number | null
  walletEffect: number
  creditedTo: 'wallet' | 'payouts_to_return' | null
}

export interface MerchantSettlement {
  wallet: { id: string; accountId: string; accountCode: string; currency: string }
  from: string
  to: string | null
  asOf: string
  openingBalance: number
  payments: { count: number; gross: number; fee: number; vat: number; withholdings: number; net: number }
  returns: SettlementCategory
  refunds: SettlementCategory
  payouts: {
    requested: SettlementCategory
    cancelled: SettlementCategory
    paid: SettlementCategory
    rejected: SettlementCategory
    rejectedToWallet: SettlementCategory
    returned: SettlementCategory
    returnedToWallet: SettlementCategory
  }
  otherCredits: SettlementCategory
  otherDebits: SettlementCategory
  added: number
  subtracted: number
  computedClosing: number
  closingBalance: number
  ledgerBalance: number | null
  releaseHeld: number
  releaseHolds: number
  checks: ReportCheck[]
  balanced: boolean
  operations: SettlementOperation[]
}

export interface SealTotal {
  currency: string
  debits: number
  credits: number
}

export interface Seal {
  number: number
  formatVersion: number
  sealedAt: string
  sealedBy: string
  sealedByKind: ActorKind
  entryCount: number
  lineCount: number
  firstEntryId: string
  lastEntryId: string
  totals: SealTotal[]
  entriesSha256: string
  previousSha256: string | null
  sha256: string
  entryIds: string[] | null
}

export interface SealPage {
  items: Seal[]
  nextBefore: number | null
}

export interface SealStatus {
  waitingEntries: number
  waitingLines: number
  oldestWaitingAt: string | null
  oldestWaitingSeconds: number | null
  lastNumber: number
  lastSealedAt: string | null
  lastSha256: string | null
  checkedAt: string
}

export interface SealNow {
  created: Seal[]
  waitingEntries: number
}

export type SealProblem =
  | 'seal_altered'
  | 'chain_broken'
  | 'entry_changed'
  | 'entry_missing'
  | 'entry_extra'
  | 'entry_unplaced'
  | 'totals_changed'
  | 'head_mismatch'

export interface SealMismatch {
  sealNumber: number
  problem: SealProblem
  entryId: string | null
  detail: string
}

export interface SealWarning {
  sealNumber: number
  problem: 'late_entry'
  entryId: string
  recordedAt: string
  previousSealedAt: string
}

export interface SealVerification {
  organizationId: string
  verifiedAt: string
  intact: boolean
  seals: number
  entries: number
  lines: number
  lastNumber: number | null
  lastSha256: string | null
  firstMismatch: SealMismatch | null
  mismatches: SealMismatch[]
  warnings: SealWarning[]
  waiting: { entries: number; lines: number; oldestRecordedAt: string | null }
}

/** One line in a T account: the entry and the line it is, and its amount. */
export interface TLine {
  entryId: string
  number: number
  amount: number
}

/**
 * An account as a T: debits on the left, credits on the right, each side's total, its normal side and what the lines do
 * to its balance on that side (change, positive when it grows; effect).
 */
export interface TAccount {
  account: LineAccount
  currency: string
  type: AccountType | null
  normalSide: Side | null
  debits: TLine[]
  credits: TLine[]
  totalDebits: number
  totalCredits: number
  change: number
  effect: 'increase' | 'decrease' | 'none' | null
}

/** In one currency, the debits equal the credits. */
export interface BalanceCheck {
  currency: string
  debits: number
  credits: number
  balanced: boolean
}

/** The trail of an operation: its entries in order, and their net effect on every account. */
export interface Trail {
  entries: Entry[]
  netEffect: TAccount[]
  checks: BalanceCheck[]
}

/** One line of the position: a purpose of the chart and its balance; wallets also say what is held and available. */
export interface PositionLine {
  purpose: string
  balance: number
  held: number | null
  available: number | null
  accountIds: string[]
  groupId: string | null
  accounts: number
}

export interface Equation {
  assets: number
  liabilities: number
  equity: number
  income: number
  expenses: number
  left: number
  right: number
  holds: boolean
}

export interface CustomerFunds {
  customerWallets: number
  merchantWallets: number
  payoutsInTransit: number
  incomingPaymentsToReturn: number
  payoutsToReturn: number
  unidentifiedRailFunds: number
  owed: number
  railClearing: number
  payoutBank: number
  available: number
  difference: number
}

export interface CurrencyPosition {
  currency: string
  position: PositionLine[]
  equation: Equation
  customerFunds: CustomerFunds
}

/** The organization's balance by purpose, from the ledger, at asOf. */
export interface OrganizationBalance {
  organizationId: string
  asOf: string
  currencies: CurrencyPosition[]
}

export interface ActivityFigure {
  count: number
  amount: number
}

export interface Activity {
  paymentsReceived: ActivityFigure
  returns: ActivityFigure
  refunds: ActivityFigure
  payoutsRequested: ActivityFigure
  payoutsPaid: ActivityFigure
  fees: ActivityFigure
  feesUndone: number
  income: number
  expenses: number
  result: number
}

export interface ActivityPeriod {
  name: 'today' | 'last_7_days' | 'last_30_days'
  from: string
  to: string
  currencies: Record<string, Activity>
}

export interface ActivityBucket {
  from: string
  currencies: Record<string, Activity>
}

/** The organization's activity, from the movements projection, with how far behind it is. */
export interface OrganizationActivity {
  organizationId: string
  timeZone: string
  asOf: string
  projection: { consumerLag: number; lagMeasuredAt: string | null; missingLines: number; upToDate: string }
  currencies: string[]
  periods: ActivityPeriod[]
  hourly: ActivityBucket[]
  daily: ActivityBucket[]
}

export type AttentionKind =
  | 'differences_open'
  | 'adjustments_pending'
  | 'payouts_late'
  | 'webhook_destinations_disabled'
  | 'webhook_deliveries_failed'
  | 'invariants_failing'
  | 'entries_waiting_for_seal'
  | 'tokens_expiring'

export interface AttentionItem {
  kind: AttentionKind
  count: number
  since: string | null
  canApprove: number | null
}

export interface Attention {
  organizationId: string
  asOf: string
  items: AttentionItem[]
}

export type HealthState = 'ok' | 'attention' | 'bad'

export interface HealthThresholds {
  staleAfterSeconds: number
  outboxAttentionSeconds: number
  outboxBadSeconds: number
  consumerAttentionLag: number
  consumerBadLag: number
  jobAttentionSeconds: number
  jobBadSeconds: number
}

export interface HealthConsumer {
  consumer: string
  state: HealthState
  lag: number
  retrying: number
  failed: number
  measuredAt: string | null
  stale: boolean
}

export interface HealthJob {
  job: string
  state: HealthState
  enabled: boolean
  lastSucceededAt: string | null
  lastFailedAt: string | null
  lastFailure: string | null
  pending: number
  oldestPendingAt: string | null
  oldestPendingAgeSeconds: number
  details: Record<string, number>
  measuredAt: string
  stale: boolean
}

/** The system's health: counts and ages of the whole system, and the active organization's invariants. */
export interface Health {
  state: HealthState
  checkedAt: string
  thresholds: HealthThresholds
  outbox: {
    state: HealthState
    pending: number
    oldestPendingAt: string | null
    oldestPendingAgeSeconds: number
    measuredAt: string
    stale: boolean
  }
  consumers: HealthConsumer[]
  projections: {
    name: string
    state: HealthState
    status: 'ready' | 'rebuilding'
    generation: number
    measuredAt: string
  }[]
  jobs: HealthJob[]
  invariants: {
    organizationId: string
    state: HealthState
    rules: number
    holding: number
    failing: number
    notEvaluable: number
    notEvaluated: number
    evaluatedAt: string | null
  } | null
}

export type InvariantStatus = 'holds' | 'fails' | 'not_evaluable' | 'not_evaluated'

export interface InvariantRule {
  invariant: string
  requirement: string
  status: InvariantStatus
  figures: Record<string, number>
  examples: string[]
  reason: string | null
  note: string | null
  checkedSince: string | null
  evaluatedAt: string | null
  trigger: 'job' | 'request' | 'command' | null
}

export interface InvariantFailure {
  id: string
  invariant: string
  failingSince: string
  lastSeenAt: string
  recoveredAt: string | null
  firstFigures: Record<string, number>
  lastFigures: Record<string, number>
  examples: string[]
  evaluations: number
}

/** The organization's invariants: each rule's last result and the history of failures. */
export interface Invariants {
  organizationId: string
  evaluation: {
    startedAt: string | null
    finishedAt: string | null
    trigger: string | null
    runningSince: string | null
    runningTrigger: string | null
  }
  rules: InvariantRule[]
  failing: number
  notEvaluable: number
  failures: InvariantFailure[]
}
