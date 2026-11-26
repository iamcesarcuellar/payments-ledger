import { useQuery } from '@tanstack/react-query'
import { api } from './api'
import type { Items, Me, Member } from './types'

export const queryKeys = {
  me: ['me'] as const,
  members: (organizationId: string) => ['organization', organizationId, 'members'] as const,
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
