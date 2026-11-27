import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
import { api } from './api'
import type {
  Account,
  AccountStatus,
  Currency,
  Entry,
  EntryKind,
  EntrySummary,
  Hold,
  HolderKind,
  HoldStatus,
  Items,
  Me,
  Member,
  MerchantPricing,
  Page,
  Payment,
  PaymentStatus,
  Pricing,
  SimFault,
  SimKey,
  SimParticipant,
  SimPosition,
  SimReturn,
  SimTransfer,
  Wallet,
  WalletKey,
  WithholdingCertificate,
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
  members: (organizationId: string) => ['organization', organizationId, 'members'] as const,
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
  holdList: (organizationId: string, filters: HoldFilters) => ['organization', organizationId, 'holds', 'list', filters] as const,
  hold: (organizationId: string, holdId: string) => ['organization', organizationId, 'holds', holdId] as const,
  payments: (organizationId: string) => ['organization', organizationId, 'payments'] as const,
  paymentList: (organizationId: string, filters: PaymentFilters) =>
    ['organization', organizationId, 'payments', 'list', filters] as const,
  payment: (organizationId: string, paymentId: string) => ['organization', organizationId, 'payments', paymentId] as const,
  walletKeys: (organizationId: string, walletId: string) => ['organization', organizationId, 'wallets', walletId, 'keys'] as const,
  /** The organization's pricing; merchants' pricing lives under it, since what a merchant pays may follow it. */
  pricing: (organizationId: string) => ['organization', organizationId, 'pricing'] as const,
  merchantPricing: (organizationId: string, walletId: string) =>
    ['organization', organizationId, 'pricing', 'wallets', walletId] as const,
  /** Under the wallet: giving the holder's document changes what its summary answers. */
  withholdingCertificate: (organizationId: string, walletId: string, year: number) =>
    ['organization', organizationId, 'wallets', walletId, 'withholding-certificates', year] as const,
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

/** One account of the chart (wallet accounts included), with its balance. */
export function useAccount(organizationId: string, accountId: string) {
  return useQuery({
    queryKey: [...queryKeys.accounts(organizationId), accountId] as const,
    queryFn: () => api<Account>(`/accounts/${encodeURIComponent(accountId)}`, { organizationId }),
    enabled: accountId !== '',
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
      return payment !== undefined && (payment.status === 'accepted' || payment.latestReturn?.status === 'pending') ? 3000 : false
    },
  })
}

export function useWalletKeys(organizationId: string, walletId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.walletKeys(organizationId, walletId),
    queryFn: () => api<Items<WalletKey>>(`/wallets/${encodeURIComponent(walletId)}/keys`, { organizationId }),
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

/** What was withheld from a merchant's payments in a year, with the data a certificate of withholding carries. */
export function useWithholdingCertificate(organizationId: string, walletId: string, year: number, enabled = true) {
  return useQuery({
    queryKey: queryKeys.withholdingCertificate(organizationId, walletId, year),
    queryFn: () =>
      api<WithholdingCertificate>(`/wallets/${encodeURIComponent(walletId)}/withholding-certificates/${year}`, { organizationId }),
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
