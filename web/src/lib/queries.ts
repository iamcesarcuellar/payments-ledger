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
  Page,
  Wallet,
} from './types'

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
