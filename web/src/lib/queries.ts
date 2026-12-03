import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
import { api } from './api'
import type {
  Account,
  AccountStatus,
  AuthSettings,
  Currency,
  Entry,
  EntryKind,
  EntrySummary,
  Hold,
  HolderKind,
  HoldStatus,
  Invitation,
  Items,
  Me,
  Member,
  MerchantPricing,
  MovementPage,
  MovementSummary,
  Page,
  Payment,
  PaymentRefund,
  PaymentStatus,
  Payout,
  PayoutBatch,
  PayoutBatchDetail,
  PayoutDestination,
  PayoutStatus,
  BatchStatus,
  DestinationBank,
  Pricing,
  SecurityEvent,
  SimBank,
  SimBankAccount,
  SimBankFault,
  SimBankFile,
  SimFault,
  SimKey,
  SimParticipant,
  SimPosition,
  SimReturn,
  SimTransfer,
  SimWebhookReceived,
  SimWebhookReceiver,
  DifferenceDetail,
  DifferenceStatus,
  DifferenceType,
  ReconciliationDifference,
  ReconciliationProof,
  Adjustment,
  SettlementFile,
  SettlementFileDetail,
  SettlementFileStatus,
  SimMailboxFault,
  SimSettlement,
  SimSettlementPosition,
  SimStatement,
  SimStatementDifference,
  SimStatementRequest,
  Wallet,
  WalletKey,
  Webhook,
  WebhookDelivery,
  WebhookDeliveryDetail,
  WebhookDeliveryStatus,
  WebhookEventType,
  WithholdingSummary,
  ApiToken,
  MerchantSettlement,
  SealPage,
  SealStatus,
  Statement,
  TokenScopes,
  TrialBalance,
  ActorKind,
  Attention,
  Health,
  Invariants,
  OrganizationActivity,
  OrganizationBalance,
  Seal,
  Trail,
} from './types'
import { simulator } from './simulator'

export interface WalletFilters {
  q: string
  holderKind: HolderKind | ''
  currency: string
  status: AccountStatus | ''
}

/** Filters of the entry list. Dates are days of the reader's calendar (YYYY-MM-DD); "to" is inclusive. */
export interface EntryFilters {
  accountId: string
  kind: EntryKind | ''
  from: string
  to: string
  originType: string
  originId: string
  recordedByKind: ActorKind | ''
}

/** Filters of the hold list, kept in the address like those of the entry list. */
export interface HoldFilters {
  accountId: string
  status: HoldStatus | ''
}

const WALLET_PAGE_SIZE = 50
const ENTRY_PAGE_SIZE = 50
const HOLD_PAGE_SIZE = 50
const PAYMENT_PAGE_SIZE = 50

/** Filters of the payment list, kept in the address. Dates are days of the reader's calendar; "to" is inclusive. */
export interface PaymentFilters {
  status: PaymentStatus | ''
  walletId: string
  from: string
  to: string
}

export const queryKeys = {
  me: ['me'] as const,
  authSettings: ['auth', 'settings'] as const,
  members: (organizationId: string) => ['organization', organizationId, 'members'] as const,
  invitations: (organizationId: string) => ['organization', organizationId, 'invitations'] as const,
  currencies: (organizationId: string) => ['organization', organizationId, 'currencies'] as const,
  accounts: (organizationId: string) => ['organization', organizationId, 'accounts'] as const,
  wallets: (organizationId: string) => ['organization', organizationId, 'wallets'] as const,
  walletList: (organizationId: string, filters: WalletFilters) =>
    ['organization', organizationId, 'wallets', 'list', filters] as const,
  wallet: (organizationId: string, walletId: string) => ['organization', organizationId, 'wallets', walletId] as const,
  walletSearch: (organizationId: string, q: string, currency: string) =>
    ['organization', organizationId, 'wallets', 'search', q, currency] as const,
  entries: (organizationId: string) => ['organization', organizationId, 'entries'] as const,
  entryList: (organizationId: string, filters: EntryFilters) =>
    ['organization', organizationId, 'entries', 'list', filters] as const,
  entry: (organizationId: string, entryId: string) => ['organization', organizationId, 'entries', entryId] as const,
  holds: (organizationId: string) => ['organization', organizationId, 'holds'] as const,
  holdList: (organizationId: string, filters: HoldFilters) =>
    ['organization', organizationId, 'holds', 'list', filters] as const,
  hold: (organizationId: string, holdId: string) => ['organization', organizationId, 'holds', holdId] as const,
  payouts: (organizationId: string) => ['organization', organizationId, 'payouts'] as const,
  payoutList: (organizationId: string, filters: PayoutFilters) =>
    ['organization', organizationId, 'payouts', 'list', filters] as const,
  payout: (organizationId: string, payoutId: string) => ['organization', organizationId, 'payouts', payoutId] as const,
  payoutBatches: (organizationId: string, status: BatchStatus | '') =>
    ['organization', organizationId, 'payouts', 'batches', status] as const,
  payoutBatch: (organizationId: string, batchId: string) =>
    ['organization', organizationId, 'payouts', 'batch', batchId] as const,
  payoutBanks: (organizationId: string) => ['organization', organizationId, 'payouts', 'banks'] as const,
  /** Under the wallet and under payouts: adding a destination changes both. */
  walletDestinations: (organizationId: string, walletId: string) =>
    ['organization', organizationId, 'payouts', 'destinations', walletId] as const,
  paymentRefunds: (organizationId: string, paymentId: string) =>
    ['organization', organizationId, 'payments', paymentId, 'refunds'] as const,
  payments: (organizationId: string) => ['organization', organizationId, 'payments'] as const,
  paymentList: (organizationId: string, filters: PaymentFilters) =>
    ['organization', organizationId, 'payments', 'list', filters] as const,
  payment: (organizationId: string, paymentId: string) =>
    ['organization', organizationId, 'payments', paymentId] as const,
  walletKeys: (organizationId: string, walletId: string) =>
    ['organization', organizationId, 'wallets', walletId, 'keys'] as const,
  /** The organization's pricing; merchants' pricing lives under it, since what a merchant pays may follow it. */
  pricing: (organizationId: string) => ['organization', organizationId, 'pricing'] as const,
  merchantPricing: (organizationId: string, walletId: string) =>
    ['organization', organizationId, 'pricing', 'wallets', walletId] as const,
  /** Under the wallet: giving the holder's document changes what its summary answers. */
  withholdingSummary: (organizationId: string, walletId: string, year: number) =>
    ['organization', organizationId, 'wallets', walletId, 'withholding-summary', year] as const,
  /** Under the account, and so under the accounts: whatever refreshes the accounts refreshes their movements too. */
  accountMovements: (organizationId: string, accountId: string) =>
    ['organization', organizationId, 'accounts', accountId, 'movements'] as const,
  webhooks: (organizationId: string) => ['organization', organizationId, 'webhooks'] as const,
  webhookList: (organizationId: string) => ['organization', organizationId, 'webhooks', 'list'] as const,
  webhookEventTypes: (organizationId: string) => ['organization', organizationId, 'webhooks', 'event-types'] as const,
  webhook: (organizationId: string, webhookId: string) =>
    ['organization', organizationId, 'webhooks', webhookId] as const,
  /** Under the webhook: a change of its status refreshes its deliveries, which it may have ended. */
  webhookDeliveries: (organizationId: string, webhookId: string) =>
    ['organization', organizationId, 'webhooks', webhookId, 'deliveries'] as const,
  webhookDelivery: (organizationId: string, webhookId: string, deliveryId: string) =>
    ['organization', organizationId, 'webhooks', webhookId, 'deliveries', deliveryId] as const,
  /** Everything of reconciliation lives under one key: a decision refreshes the proof, the files and the differences. */
  reconciliation: (organizationId: string) => ['organization', organizationId, 'reconciliation'] as const,
  /** The organization's API tokens. */
  tokens: (organizationId: string) => ['organization', organizationId, 'tokens'] as const,
  /** The organization's security trail. */
  securityEvents: (organizationId: string) => ['organization', organizationId, 'security-events'] as const,
  /** Every report: what changes the ledger refreshes them. */
  reports: (organizationId: string) => ['organization', organizationId, 'reports'] as const,
  /** The seals and what waits for one. */
  seals: (organizationId: string) => ['organization', organizationId, 'seals'] as const,
  /** The dashboard's balance, activity and attention. */
  dashboard: (organizationId: string) => ['organization', organizationId, 'dashboard'] as const,
  /** The system's health, as the active organization reads it. */
  health: (organizationId: string) => ['organization', organizationId, 'health'] as const,
  /** The organization's invariants. */
  invariants: (organizationId: string) => ['organization', organizationId, 'invariants'] as const,
  simulator: ['simulator'] as const,
}

export function useMe() {
  return useQuery({ queryKey: queryKeys.me, queryFn: () => api<Me>('/me'), staleTime: 30_000 })
}

export function useMembers(organizationId: string) {
  return useQuery({
    queryKey: queryKeys.members(organizationId),
    queryFn: () => api<Items<Member>>('/organization/members', { organizationId }),
  })
}

export function useInvitations(organizationId: string) {
  return useQuery({
    queryKey: queryKeys.invitations(organizationId),
    queryFn: () => api<Items<Invitation>>('/organization/invitations', { organizationId }),
  })
}

/**
 * The limits of a password and whether the sample accounts exist, read once. The forms work without them: until they
 * arrive, or if they do not, they use the API's usual limits and say nothing of sample accounts.
 */
export function useAuthSettings() {
  return useQuery({
    queryKey: queryKeys.authSettings,
    queryFn: () => api<AuthSettings>('/auth/settings'),
    staleTime: Infinity,
    retry: false,
  })
}

/** The usual limits of a password, until the API says its own. */
export const PASSWORD_LIMITS = { min: 15, max: 128 } as const

export function useCurrencies(organizationId: string) {
  return useQuery({
    queryKey: queryKeys.currencies(organizationId),
    queryFn: () => api<Items<Currency>>('/currencies', { organizationId }),
    staleTime: Infinity,
  })
}

/** The chart of accounts without the wallet accounts, ordered by code. */
export function useAccounts(organizationId: string) {
  return useQuery({
    queryKey: queryKeys.accounts(organizationId),
    queryFn: () => api<Items<Account>>('/accounts', { organizationId }),
  })
}

/** Wallets newest first, one page at a time: the next page starts at the cursor the previous one returned. */
export function useWallets(organizationId: string, filters: WalletFilters) {
  return useInfiniteQuery({
    queryKey: queryKeys.walletList(organizationId, filters),
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({ limit: String(WALLET_PAGE_SIZE) })
      if (filters.q.trim() !== '') params.set('q', filters.q.trim())
      if (filters.holderKind !== '') params.set('holderKind', filters.holderKind)
      if (filters.currency !== '') params.set('currency', filters.currency)
      if (filters.status !== '') params.set('status', filters.status)
      if (pageParam !== null) params.set('cursor', pageParam)
      return api<Page<Wallet>>(`/wallets?${params.toString()}`, { organizationId })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
  })
}

export function useWallet(organizationId: string, walletId: string) {
  return useQuery({
    queryKey: queryKeys.wallet(organizationId, walletId),
    queryFn: () => api<Wallet>(`/wallets/${encodeURIComponent(walletId)}`, { organizationId }),
    enabled: walletId !== '',
  })
}

/**
 * Active wallets whose holder matches the text, for pickers, in one currency when one is given; nothing
 * is asked for an empty text.
 */
export function useWalletSearch(organizationId: string, q: string, currency = '') {
  const text = q.trim()
  return useQuery({
    queryKey: queryKeys.walletSearch(organizationId, text, currency),
    queryFn: () => {
      const params = new URLSearchParams({ q: text, status: 'active', limit: '8' })
      if (currency !== '') params.set('currency', currency)
      return api<Page<Wallet>>(`/wallets?${params.toString()}`, { organizationId })
    },
    enabled: text !== '',
    staleTime: 10_000,
  })
}

/** The start of a day of the reader's calendar, as the instant the API filters on. */
function startOfDay(day: string, offsetDays = 0): string {
  const [year, month, date] = day.split('-').map(Number)
  return new Date(year ?? 1970, (month ?? 1) - 1, (date ?? 1) + offsetDays).toISOString()
}

/** Entries newest first, one page at a time. */
export function useEntries(organizationId: string, filters: EntryFilters) {
  return useInfiniteQuery({
    queryKey: queryKeys.entryList(organizationId, filters),
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({ limit: String(ENTRY_PAGE_SIZE) })
      if (filters.accountId !== '') params.set('accountId', filters.accountId)
      if (filters.kind !== '') params.set('kind', filters.kind)
      if (filters.from !== '') params.set('from', startOfDay(filters.from))
      if (filters.to !== '') params.set('to', startOfDay(filters.to, 1))
      if (filters.originType !== '') params.set('originType', filters.originType)
      if (filters.originId !== '') params.set('originId', filters.originId)
      if (filters.recordedByKind !== '') params.set('recordedByKind', filters.recordedByKind)
      if (pageParam !== null) params.set('cursor', pageParam)
      return api<Page<EntrySummary>>(`/entries?${params.toString()}`, { organizationId })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
  })
}

export function useEntry(organizationId: string, entryId: string) {
  return useQuery({
    queryKey: queryKeys.entry(organizationId, entryId),
    queryFn: () => api<Entry>(`/entries/${encodeURIComponent(entryId)}`, { organizationId }),
  })
}

/** The trail of an operation: the entries of these origins (type:identifier), in order, with their net effect. */
export function useTrail(organizationId: string, origins: string[], enabled = true) {
  return useQuery({
    queryKey: [...queryKeys.entries(organizationId), 'trail', origins] as const,
    queryFn: () => {
      const params = new URLSearchParams()
      origins.forEach((origin) => params.append('origin', origin))
      return api<Trail>(`/entries/trail?${params.toString()}`, { organizationId })
    },
    enabled: enabled && origins.length > 0,
  })
}

/** The organization's balance by purpose, from the ledger: the dashboard's position, equation and customer funds. */
export function useBalance(organizationId: string, enabled = true) {
  return useQuery({
    queryKey: [...queryKeys.dashboard(organizationId), 'balance'] as const,
    queryFn: () => api<OrganizationBalance>('/balance', { organizationId }),
    enabled,
  })
}

/** The organization's activity, from the movements projection. */
export function useActivity(organizationId: string, enabled = true) {
  return useQuery({
    queryKey: [...queryKeys.dashboard(organizationId), 'activity'] as const,
    queryFn: () => api<OrganizationActivity>('/movements/activity', { organizationId }),
    enabled,
  })
}

/** What asks for attention in the organization, only what the role may see. */
export function useAttention(organizationId: string, enabled = true) {
  return useQuery({
    queryKey: [...queryKeys.dashboard(organizationId), 'attention'] as const,
    queryFn: () => api<Attention>('/attention', { organizationId }),
    enabled,
  })
}

/** The system's health and the organization's invariants, read again every ten seconds while shown. */
export function useHealth(organizationId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.health(organizationId),
    queryFn: () => api<Health>('/health', { organizationId }),
    enabled,
    refetchInterval: 10_000,
  })
}

/** The organization's invariants: each rule's last result and the history of failures. */
export function useInvariants(organizationId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.invariants(organizationId),
    queryFn: () => api<Invariants>('/invariants', { organizationId }),
    enabled,
  })
}

/** One seal of the ledger. */
export function useSeal(organizationId: string, number: string) {
  return useQuery({
    queryKey: [...queryKeys.seals(organizationId), 'seal', number] as const,
    queryFn: () => api<Seal>(`/seals/${encodeURIComponent(number)}`, { organizationId }),
  })
}

/** One account of the chart (wallet accounts included), with its balance. */
export function useAccount(organizationId: string, accountId: string) {
  return useQuery({
    queryKey: [...queryKeys.accounts(organizationId), accountId] as const,
    queryFn: () => api<Account>(`/accounts/${encodeURIComponent(accountId)}`, { organizationId }),
    enabled: accountId !== '',
  })
}

/** A period of an account's movements. Dates are days of the reader's calendar (YYYY-MM-DD); "to" is inclusive; empty is no bound. */
export interface MovementPeriod {
  from: string
  to: string
}

const MOVEMENT_PAGE_SIZE = 50

/** The period as the API filters on it: the instant its first day starts, and the instant after its last day ends. */
function periodParams(period: MovementPeriod): URLSearchParams {
  const params = new URLSearchParams()
  if (period.from !== '') params.set('from', startOfDay(period.from))
  if (period.to !== '') params.set('to', startOfDay(period.to, 1))
  return params
}

/**
 * An account's movements in a period, newest first, one page at a time. They come from a projection that keeps moving
 * behind the ledger, so they are asked again every 10 seconds.
 */
export function useAccountMovements(organizationId: string, accountId: string, period: MovementPeriod, enabled = true) {
  return useInfiniteQuery({
    queryKey: [...queryKeys.accountMovements(organizationId, accountId), 'list', period] as const,
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = periodParams(period)
      params.set('limit', String(MOVEMENT_PAGE_SIZE))
      if (pageParam !== null) params.set('cursor', pageParam)
      return api<MovementPage>(`/accounts/${encodeURIComponent(accountId)}/movements?${params.toString()}`, {
        organizationId,
      })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
    refetchInterval: 10_000,
    enabled: enabled && accountId !== '',
  })
}

/** What moved an account in a period: its opening and closing balances, its debits and credits, and how many movements. */
export function useMovementSummary(organizationId: string, accountId: string, period: MovementPeriod, enabled = true) {
  return useQuery({
    queryKey: [...queryKeys.accountMovements(organizationId, accountId), 'summary', period] as const,
    queryFn: () => {
      const query = periodParams(period).toString()
      return api<MovementSummary>(
        `/accounts/${encodeURIComponent(accountId)}/movements/summary${query === '' ? '' : `?${query}`}`,
        {
          organizationId,
        },
      )
    },
    refetchInterval: 10_000,
    enabled: enabled && accountId !== '',
  })
}

/** Holds newest first, one page at a time. */
export function useHolds(organizationId: string, filters: HoldFilters) {
  return useInfiniteQuery({
    queryKey: queryKeys.holdList(organizationId, filters),
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({ limit: String(HOLD_PAGE_SIZE) })
      if (filters.accountId !== '') params.set('accountId', filters.accountId)
      if (filters.status !== '') params.set('status', filters.status)
      if (pageParam !== null) params.set('cursor', pageParam)
      return api<Page<Hold>>(`/holds?${params.toString()}`, { organizationId })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
  })
}

export function useHold(organizationId: string, holdId: string) {
  return useQuery({
    queryKey: queryKeys.hold(organizationId, holdId),
    queryFn: () => api<Hold>(`/holds/${encodeURIComponent(holdId)}`, { organizationId }),
  })
}

/** Payments newest first, one page at a time. */
export function usePayments(organizationId: string, filters: PaymentFilters) {
  return useInfiniteQuery({
    queryKey: queryKeys.paymentList(organizationId, filters),
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({ limit: String(PAYMENT_PAGE_SIZE) })
      if (filters.status !== '') params.set('status', filters.status)
      if (filters.walletId !== '') params.set('walletId', filters.walletId)
      if (filters.from !== '') params.set('from', startOfDay(filters.from))
      if (filters.to !== '') params.set('to', startOfDay(filters.to, 1))
      if (pageParam !== null) params.set('cursor', pageParam)
      return api<Page<Payment>>(`/payments?${params.toString()}`, { organizationId })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
  })
}

/** One payment; asked again every few seconds while the rail may still change it. */
export function usePayment(organizationId: string, paymentId: string) {
  return useQuery({
    queryKey: queryKeys.payment(organizationId, paymentId),
    queryFn: () => api<Payment>(`/payments/${encodeURIComponent(paymentId)}`, { organizationId }),
    refetchInterval: (query) => {
      const payment = query.state.data
      return payment !== undefined &&
        (payment.status === 'accepted' || payment.latestReturn?.status === 'pending' || payment.refundPendingAmount > 0)
        ? 3000
        : false
    },
  })
}

export function useWalletKeys(organizationId: string, walletId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.walletKeys(organizationId, walletId),
    queryFn: () => api<Items<WalletKey>>(`/wallets/${encodeURIComponent(walletId)}/payment-keys`, { organizationId }),
    enabled,
  })
}

/** The fee, its VAT, the withholding rules, the release schedule and the withholding agent, each with its history. */
export function usePricing(organizationId: string) {
  return useQuery({
    queryKey: queryKeys.pricing(organizationId),
    queryFn: () => api<Pricing>('/pricing', { organizationId }),
  })
}

/** A merchant's exceptions and what its payments pay and wait now; merchant wallets only. */
export function useMerchantPricing(organizationId: string, walletId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.merchantPricing(organizationId, walletId),
    queryFn: () => api<MerchantPricing>(`/wallets/${encodeURIComponent(walletId)}/pricing`, { organizationId }),
    enabled,
  })
}

/** What was withheld from a merchant's payments in a year, with the data a certificate of withholding needs. */
export function useWithholdingSummary(organizationId: string, walletId: string, year: number, enabled = true) {
  return useQuery({
    queryKey: queryKeys.withholdingSummary(organizationId, walletId, year),
    queryFn: () =>
      api<WithholdingSummary>(`/reports/withholding-summary?walletId=${encodeURIComponent(walletId)}&year=${year}`, {
        organizationId,
      }),
    enabled,
  })
}

/** The simulated rail's records, asked again every few seconds: the Simulator section shows them as they move. */
export function useSimulatorTransfers() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'transfers'] as const,
    queryFn: () => simulator<Items<SimTransfer>>('/transfers?limit=30'),
    refetchInterval: 3000,
  })
}

export function useSimulatorReturns() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'returns'] as const,
    queryFn: () => simulator<Items<SimReturn>>('/returns?limit=20'),
    refetchInterval: 5000,
  })
}

export function useSimulatorPositions() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'positions'] as const,
    queryFn: () => simulator<Items<SimPosition>>('/positions'),
    refetchInterval: 5000,
  })
}

export function useSimulatorFaults() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'faults'] as const,
    queryFn: () => simulator<Items<SimFault>>('/faults'),
  })
}

export function useSimulatorParticipants() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'participants'] as const,
    queryFn: () => simulator<Items<SimParticipant>>('/participants'),
  })
}

export function useSimulatorDirectory() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'directory'] as const,
    queryFn: () => simulator<Items<SimKey>>('/directory?limit=100'),
    refetchInterval: 10000,
  })
}

const PAYOUT_PAGE_SIZE = 50
const BATCH_PAGE_SIZE = 50

/** Filters of the payout list, kept in the address. Dates are days of the reader's calendar; "to" is inclusive. */
export interface PayoutFilters {
  status: PayoutStatus | ''
  walletId: string
  batchId: string
  from: string
  to: string
}

/** Payouts newest first, one page at a time; asked again while some of them wait for the bank. */
export function usePayouts(organizationId: string, filters: PayoutFilters) {
  return useInfiniteQuery({
    queryKey: queryKeys.payoutList(organizationId, filters),
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({ limit: String(PAYOUT_PAGE_SIZE) })
      if (filters.status !== '') params.set('status', filters.status)
      if (filters.walletId !== '') params.set('walletId', filters.walletId)
      if (filters.batchId !== '') params.set('batchId', filters.batchId)
      if (filters.from !== '') params.set('from', startOfDay(filters.from))
      if (filters.to !== '') params.set('to', startOfDay(filters.to, 1))
      if (pageParam !== null) params.set('cursor', pageParam)
      return api<Page<Payout>>(`/payouts?${params.toString()}`, { organizationId })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
    refetchInterval: 10_000,
  })
}

/** One payout; asked again every few seconds while the bank has not answered it. */
export function usePayout(organizationId: string, payoutId: string) {
  return useQuery({
    queryKey: queryKeys.payout(organizationId, payoutId),
    queryFn: () => api<Payout>(`/payouts/${encodeURIComponent(payoutId)}`, { organizationId }),
    refetchInterval: (query) => {
      const payout = query.state.data
      return payout !== undefined &&
        (payout.status === 'batched' || payout.status === 'sent' || payout.status === 'paid')
        ? 5000
        : false
    },
  })
}

/** Batches newest first, one page at a time. */
export function usePayoutBatches(organizationId: string, status: BatchStatus | '') {
  return useInfiniteQuery({
    queryKey: queryKeys.payoutBatches(organizationId, status),
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({ limit: String(BATCH_PAGE_SIZE) })
      if (status !== '') params.set('status', status)
      if (pageParam !== null) params.set('cursor', pageParam)
      return api<Page<PayoutBatch>>(`/payouts/batches?${params.toString()}`, { organizationId })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
    refetchInterval: 10_000,
  })
}

export function usePayoutBatch(organizationId: string, batchId: string) {
  return useQuery({
    queryKey: queryKeys.payoutBatch(organizationId, batchId),
    queryFn: () => api<PayoutBatchDetail>(`/payouts/batches/${encodeURIComponent(batchId)}`, { organizationId }),
    refetchInterval: (query) =>
      query.state.data !== undefined && query.state.data.batch.status !== 'answered' ? 5000 : false,
  })
}

/** The banks the bank pays to, from its directory. */
export function usePayoutBanks(organizationId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.payoutBanks(organizationId),
    queryFn: () => api<Items<DestinationBank>>('/payouts/banks', { organizationId }),
    staleTime: 600_000,
    enabled,
  })
}

export function useWalletDestinations(organizationId: string, walletId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.walletDestinations(organizationId, walletId),
    queryFn: () =>
      api<Items<PayoutDestination>>(`/wallets/${encodeURIComponent(walletId)}/payout-destinations`, { organizationId }),
    enabled,
  })
}

/** A payment's refunds, oldest first; asked again while one waits for the rail. */
export function usePaymentRefunds(organizationId: string, paymentId: string) {
  return useQuery({
    queryKey: queryKeys.paymentRefunds(organizationId, paymentId),
    queryFn: () => api<Items<PaymentRefund>>(`/payments/${encodeURIComponent(paymentId)}/refunds`, { organizationId }),
    refetchInterval: (query) =>
      (query.state.data?.items ?? []).some((refund) => refund.status === 'pending') ? 3000 : false,
  })
}

/** The simulated bank's own records, asked again every few seconds while the Simulator section is open. */
export function useSimulatorBank() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'bank'] as const,
    queryFn: () => simulator<SimBank>('/bank'),
    refetchInterval: 5000,
  })
}

export function useSimulatorBankAccounts() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'bank', 'accounts'] as const,
    queryFn: () => simulator<Items<SimBankAccount>>('/bank/accounts'),
    refetchInterval: 5000,
  })
}

export function useSimulatorBankFiles(participantId: string | null) {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'bank', 'files', participantId] as const,
    queryFn: () =>
      simulator<Items<SimBankFile>>(
        `/bank/files?limit=30${participantId === null ? '' : `&participantId=${encodeURIComponent(participantId)}`}`,
      ),
    refetchInterval: 5000,
  })
}

export function useSimulatorBankFaults() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'bank', 'faults'] as const,
    queryFn: () => simulator<Items<SimBankFault>>('/bank/faults'),
  })
}

const DELIVERY_PAGE_SIZE = 50
const RECEIVED_LIMIT = 50

/** The organization's webhooks. */
export function useWebhooks(organizationId: string) {
  return useQuery({
    queryKey: queryKeys.webhookList(organizationId),
    queryFn: () => api<Items<Webhook>>('/webhooks', { organizationId }),
  })
}

/** The event types a webhook may take; they change only with the ledger's version. */
export function useWebhookEventTypes(organizationId: string) {
  return useQuery({
    queryKey: queryKeys.webhookEventTypes(organizationId),
    queryFn: () => api<Items<WebhookEventType>>('/webhooks/event-types', { organizationId }),
    staleTime: Infinity,
  })
}

/** One webhook, asked again every 10 seconds: failed deliveries move its count of failures in a row, and may disable it. */
export function useWebhook(organizationId: string, webhookId: string) {
  return useQuery({
    queryKey: queryKeys.webhook(organizationId, webhookId),
    queryFn: () => api<Webhook>(`/webhooks/${encodeURIComponent(webhookId)}`, { organizationId }),
    refetchInterval: 10_000,
  })
}

/** A webhook's deliveries newest first, one page at a time; asked again every 5 seconds while one of them is pending. */
export function useWebhookDeliveries(organizationId: string, webhookId: string, status: WebhookDeliveryStatus | '') {
  return useInfiniteQuery({
    queryKey: [...queryKeys.webhookDeliveries(organizationId, webhookId), 'list', status] as const,
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({ limit: String(DELIVERY_PAGE_SIZE) })
      if (status !== '') params.set('status', status)
      if (pageParam !== null) params.set('cursor', pageParam)
      return api<Page<WebhookDelivery>>(`/webhooks/${encodeURIComponent(webhookId)}/deliveries?${params.toString()}`, {
        organizationId,
      })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
    refetchInterval: (query) =>
      (query.state.data?.pages ?? []).some((page) => page.items.some((delivery) => delivery.status === 'pending'))
        ? 5000
        : false,
  })
}

/** One delivery with its attempts and its event; asked again every 5 seconds while it is pending. */
export function useWebhookDelivery(organizationId: string, webhookId: string, deliveryId: string) {
  return useQuery({
    queryKey: queryKeys.webhookDelivery(organizationId, webhookId, deliveryId),
    queryFn: () =>
      api<WebhookDeliveryDetail>(
        `/webhooks/${encodeURIComponent(webhookId)}/deliveries/${encodeURIComponent(deliveryId)}`,
        {
          organizationId,
        },
      ),
    refetchInterval: (query) => (query.state.data?.delivery.status === 'pending' ? 5000 : false),
  })
}

/** The simulator's webhook test receivers, asked again every few seconds: their counts and faults move with each delivery. */
export function useSimulatorWebhookReceivers() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'webhook-receivers'] as const,
    queryFn: () => simulator<Items<SimWebhookReceiver>>('/webhook-receivers'),
    refetchInterval: 3000,
  })
}

/** What the test receivers took, newest first, of one receiver or of all of them (an empty name); asked again every 3 seconds. */
export function useSimulatorWebhookReceived(receiver: string) {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'webhook-receivers', 'received', receiver] as const,
    queryFn: () => {
      const params = new URLSearchParams({ limit: String(RECEIVED_LIMIT) })
      if (receiver !== '') params.set('receiver', receiver)
      return simulator<Items<SimWebhookReceived>>(`/webhook-receivers/received?${params.toString()}`)
    },
    refetchInterval: 3000,
  })
}

const RECONCILIATION_PAGE_SIZE = 50

/** Filters of the list of differences, kept in the address. */
export interface DifferenceFilters {
  type: DifferenceType | ''
  status: DifferenceStatus | ''
  fileId: string
}

/** The proof of balance, asked again every few seconds: the worker reconciles on its own. */
export function useReconciliationProof(organizationId: string) {
  return useQuery({
    queryKey: [...queryKeys.reconciliation(organizationId), 'proof'] as const,
    queryFn: () => api<ReconciliationProof>('/reconciliation/proof', { organizationId }),
    refetchInterval: 5000,
  })
}

/** The settlement files, newest first, one page at a time. */
export function useSettlementFiles(organizationId: string, status: SettlementFileStatus | '') {
  return useInfiniteQuery({
    queryKey: [...queryKeys.reconciliation(organizationId), 'files', status] as const,
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({ limit: String(RECONCILIATION_PAGE_SIZE) })
      if (status !== '') params.set('status', status)
      if (pageParam !== null) params.set('cursor', pageParam)
      return api<Page<SettlementFile>>(`/reconciliation/settlement-files?${params.toString()}`, { organizationId })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
    refetchInterval: 5000,
  })
}

/** One file; asked again while it waits to be reconciled. */
export function useSettlementFile(organizationId: string, fileId: string) {
  return useQuery({
    queryKey: [...queryKeys.reconciliation(organizationId), 'file', fileId] as const,
    queryFn: () =>
      api<SettlementFileDetail>(`/reconciliation/settlement-files/${encodeURIComponent(fileId)}`, { organizationId }),
    refetchInterval: (query) =>
      query.state.data !== undefined && ['waiting_previous', 'validated'].includes(query.state.data.file.status)
        ? 3000
        : false,
  })
}

/** The differences, newest first, one page at a time. */
export function useDifferences(organizationId: string, filters: DifferenceFilters) {
  return useInfiniteQuery({
    queryKey: [...queryKeys.reconciliation(organizationId), 'differences', filters] as const,
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({ limit: String(RECONCILIATION_PAGE_SIZE) })
      if (filters.type !== '') params.set('type', filters.type)
      if (filters.status !== '') params.set('status', filters.status)
      if (filters.fileId !== '') params.set('fileId', filters.fileId)
      if (pageParam !== null) params.set('cursor', pageParam)
      return api<Page<ReconciliationDifference>>(`/reconciliation/differences?${params.toString()}`, { organizationId })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
    refetchInterval: 10_000,
  })
}

/** One difference with both sides, the entry it would record and its history. */
export function useDifference(organizationId: string, differenceId: string) {
  return useQuery({
    queryKey: [...queryKeys.reconciliation(organizationId), 'difference', differenceId] as const,
    queryFn: () =>
      api<DifferenceDetail>(`/reconciliation/differences/${encodeURIComponent(differenceId)}`, { organizationId }),
    refetchInterval: (query) => (query.state.data?.difference.status === 'open' ? 5000 : false),
  })
}

/** One proposed adjustment: what an adjusting entry's origin names. */
export function useAdjustment(organizationId: string, adjustmentId: string) {
  return useQuery({
    queryKey: [...queryKeys.reconciliation(organizationId), 'adjustment', adjustmentId] as const,
    queryFn: () =>
      api<Adjustment>(`/reconciliation/adjustments/${encodeURIComponent(adjustmentId)}`, { organizationId }),
  })
}

/** The simulated rail's settlement day, asked again every few seconds while the Simulator section is open. */
export function useSimulatorSettlement() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'settlement'] as const,
    queryFn: () => simulator<SimSettlement>('/settlement'),
    refetchInterval: 5000,
  })
}

export function useSimulatorStatements(participantId: string) {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'settlement', 'files', participantId] as const,
    queryFn: () =>
      simulator<Items<SimStatement>>(`/settlement/files?limit=30&participantId=${encodeURIComponent(participantId)}`),
    refetchInterval: 5000,
  })
}

export function useSimulatorStatementDifferences(participantId: string) {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'settlement', 'differences', participantId] as const,
    queryFn: () =>
      simulator<Items<SimStatementDifference>>(
        `/settlement/differences?limit=100&participantId=${encodeURIComponent(participantId)}`,
      ),
    refetchInterval: 5000,
  })
}

export function useSimulatorStatementRequests() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'settlement', 'requests'] as const,
    queryFn: () => simulator<Items<SimStatementRequest>>('/settlement/requests'),
    refetchInterval: 5000,
  })
}

export function useSimulatorSettlementPositions(participantId: string) {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'settlement', 'positions', participantId] as const,
    queryFn: () =>
      simulator<Items<SimSettlementPosition>>(
        `/settlement/positions?participantId=${encodeURIComponent(participantId)}`,
      ),
    refetchInterval: 5000,
  })
}

export function useSimulatorMailboxFaults() {
  return useQuery({
    queryKey: [...queryKeys.simulator, 'settlement', 'faults'] as const,
    queryFn: () => simulator<Items<SimMailboxFault>>('/settlement/faults'),
  })
}

/** The organization's API tokens, for those who may see them (owners and admins). */
export function useTokens(organizationId: string, enabled = true) {
  return useQuery({
    queryKey: [...queryKeys.tokens(organizationId), 'list'] as const,
    queryFn: () => api<Items<ApiToken>>('/organization/tokens', { organizationId }),
    enabled,
  })
}

/** The organization's security trail, newest first, one page at a time, for owners and admins. */
export function useSecurityEvents(organizationId: string, enabled = true) {
  return useInfiniteQuery({
    queryKey: queryKeys.securityEvents(organizationId),
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({ limit: '50' })
      if (pageParam !== null) params.set('cursor', pageParam)
      return api<Page<SecurityEvent>>(`/organization/security-events?${params.toString()}`, { organizationId })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
    enabled,
  })
}

export function useTokenScopes(organizationId: string, enabled = true) {
  return useQuery({
    queryKey: [...queryKeys.tokens(organizationId), 'scopes'] as const,
    queryFn: () => api<TokenScopes>('/organization/tokens/scopes', { organizationId }),
    enabled,
    staleTime: 300_000,
  })
}

/** A report's period: days of the reader's calendar (YYYY-MM-DD), "to" inclusive; an empty "to" runs until now. */
export interface ReportPeriod {
  from: string
  to: string
}

function reportParams(period: ReportPeriod): URLSearchParams {
  const params = new URLSearchParams()
  params.set('from', startOfDay(period.from))
  if (period.to !== '') params.set('to', startOfDay(period.to, 1))
  return params
}

/** The query string of a report, for its CSV download as well. */
export function reportQuery(period: ReportPeriod, extra: Record<string, string>): string {
  const params = reportParams(period)
  for (const [name, value] of Object.entries(extra)) {
    params.set(name, value)
  }
  return params.toString()
}

const STATEMENT_PAGE_SIZE = 100

/** The statement of an account or a wallet, oldest movement first, one page at a time. */
export function useStatement(
  organizationId: string,
  subject: { accountId?: string; walletId?: string },
  period: ReportPeriod,
  enabled = true,
) {
  return useInfiniteQuery({
    queryKey: [...queryKeys.reports(organizationId), 'statement', subject, period] as const,
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const extra: Record<string, string> = { limit: String(STATEMENT_PAGE_SIZE) }
      if (subject.accountId !== undefined) extra.accountId = subject.accountId
      if (subject.walletId !== undefined) extra.walletId = subject.walletId
      if (pageParam !== null) extra.cursor = pageParam
      return api<Statement>(`/reports/statement?${reportQuery(period, extra)}`, { organizationId })
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor,
    enabled: enabled && period.from !== '',
  })
}

export function useTrialBalance(organizationId: string, currency: string, period: ReportPeriod, enabled = true) {
  return useQuery({
    queryKey: [...queryKeys.reports(organizationId), 'trial-balance', currency, period] as const,
    queryFn: () => api<TrialBalance>(`/reports/trial-balance?${reportQuery(period, { currency })}`, { organizationId }),
    enabled: enabled && period.from !== '',
  })
}

export function useMerchantSettlement(organizationId: string, walletId: string, period: ReportPeriod, enabled = true) {
  return useQuery({
    queryKey: [...queryKeys.reports(organizationId), 'merchant-settlement', walletId, period] as const,
    queryFn: () =>
      api<MerchantSettlement>(`/reports/merchant-settlement?${reportQuery(period, { walletId })}`, {
        organizationId,
      }),
    enabled: enabled && period.from !== '',
  })
}

/** The organization's seals, newest first, one page at a time. */
export function useSeals(organizationId: string) {
  return useInfiniteQuery({
    queryKey: [...queryKeys.seals(organizationId), 'list'] as const,
    initialPageParam: null as number | null,
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({ limit: '50' })
      if (pageParam !== null) params.set('before', String(pageParam))
      return api<SealPage>(`/seals?${params.toString()}`, { organizationId })
    },
    getNextPageParam: (lastPage) => lastPage.nextBefore,
    refetchInterval: 15_000,
  })
}

/** What waits for a seal, and the head of the chain: asked again every 10 seconds, as the worker seals on its own. */
export function useSealStatus(organizationId: string) {
  return useQuery({
    queryKey: [...queryKeys.seals(organizationId), 'status'] as const,
    queryFn: () => api<SealStatus>('/seals/status', { organizationId }),
    refetchInterval: 10_000,
  })
}
