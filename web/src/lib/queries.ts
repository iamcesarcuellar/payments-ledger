import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
import { api } from './api'
import type { Account, AccountStatus, Currency, HolderKind, Items, Me, Member, Page, Wallet } from './types'

export interface WalletFilters {
  q: string
  holderKind: HolderKind | ''
  currency: string
  status: AccountStatus | ''
}

const WALLET_PAGE_SIZE = 50

export const queryKeys = {
  me: ['me'] as const,
  members: (organizationId: string) => ['organization', organizationId, 'members'] as const,
  currencies: (organizationId: string) => ['organization', organizationId, 'currencies'] as const,
  accounts: (organizationId: string) => ['organization', organizationId, 'accounts'] as const,
  wallets: (organizationId: string) => ['organization', organizationId, 'wallets'] as const,
  walletList: (organizationId: string, filters: WalletFilters) =>
    ['organization', organizationId, 'wallets', 'list', filters] as const,
  wallet: (organizationId: string, walletId: string) => ['organization', organizationId, 'wallets', walletId] as const,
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
